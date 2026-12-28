#!/usr/bin/env python3
"""Download mp3quran.net ayah timings for surah-file reciters and check them against our text.

    /usr/bin/python3 scripts/fetch_timings.py              # every reciter in data/reciters.json with "timing"
    /usr/bin/python3 scripts/fetch_timings.py yassin_warsh # one reciter

DEV ONLY (see docs/audio-sources.md: no licence yet).

Source: https://mp3quran.net/api/v3/ayat_timing?surah=S&read=R returns
[{ayah, start_time, end_time, page, polygon, x, y}] with times in ms into the surah file
(<server>/SSS.mp3). We keep ayah, start_time and end_time only.

Writes data/timings/<reciter id>.json:
    {"read": R, "riwayah": "warsh", "surahs": {"1": [[start, end], ...], ...},
     "intro": {"2": [start, end], ...},      # ayah 0 entry (basmala / opening), when present
     "untimed": {"26": "227 timed ayat, our text has 226"}}
A surah whose timed ayah count differs from our text (Hafs 6236 / Warsh 6214, Madani count)
goes to "untimed" instead of "surahs": the app still plays the surah file but does not
seek to ayat or highlight them there, rather than highlight the wrong ayah.
Raw responses are cached in out/timing-cache/<read>/SSS.json.
"""
import json
import sys
import time
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
API = "https://mp3quran.net/api/v3/ayat_timing?surah={surah}&read={read}"

# Ayat per surah in our texts (hafs_layout.db / warsh_text.db `surahs.verses_count`).
COUNTS = {
    "hafs": [7, 286, 200, 176, 120, 165, 206, 75, 129, 109, 123, 111, 43, 52, 99, 128, 111, 110, 98, 135, 112, 78, 118,
             64, 77, 227, 93, 88, 69, 60, 34, 30, 73, 54, 45, 83, 182, 88, 75, 85, 54, 53, 89, 59, 37, 35, 38, 29, 18, 45,
             60, 49, 62, 55, 78, 96, 29, 22, 24, 13, 14, 11, 11, 18, 12, 12, 30, 52, 52, 44, 28, 28, 20, 56, 40, 31, 50,
             40, 46, 42, 29, 19, 36, 25, 22, 17, 19, 26, 30, 20, 15, 21, 11, 8, 8, 19, 5, 8, 8, 11, 11, 8, 3, 9, 5, 4, 7,
             3, 6, 3, 5, 4, 5, 6],
    "warsh": [7, 285, 200, 175, 122, 167, 206, 76, 130, 109, 121, 111, 44, 54, 99, 128, 110, 105, 99, 134, 111, 76, 119,
              62, 77, 226, 95, 88, 69, 59, 33, 30, 73, 54, 46, 82, 182, 86, 72, 84, 53, 50, 89, 56, 36, 34, 39, 29, 18,
              45, 60, 47, 61, 55, 77, 99, 28, 21, 24, 13, 14, 11, 11, 18, 12, 12, 31, 52, 52, 44, 30, 28, 18, 55, 39, 31,
              50, 40, 45, 42, 29, 19, 36, 25, 22, 17, 19, 26, 32, 20, 15, 21, 11, 8, 8, 20, 5, 8, 9, 11, 10, 8, 3, 9, 5,
              5, 6, 3, 6, 3, 5, 4, 5, 6],
}
assert sum(COUNTS["hafs"]) == 6236 and sum(COUNTS["warsh"]) == 6214


def fetch(read, surah, cache):
    path = cache / f"{surah:03d}.json"
    if path.exists():
        return json.loads(path.read_text())
    url = API.format(surah=surah, read=read)
    for attempt in range(4):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "quran-hub-dev/1.0"})
            with urllib.request.urlopen(req, timeout=30) as resp:
                data = json.loads(resp.read())
            path.write_text(json.dumps(data))
            time.sleep(0.2)
            return data
        except Exception as error:  # network hiccup: back off and retry
            if attempt == 3:
                raise RuntimeError(f"{url}: {error}")
            time.sleep(2 ** attempt)


def check(rows, expected):
    """(timings, intro, problem): timings [[start, end], ...] for ayat 1..expected, or a problem string."""
    intro = None
    ayat = {}
    for row in rows:
        n = int(row["ayah"])
        if n == 0:
            intro = [int(row["start_time"]), int(row["end_time"])]
            continue
        if n in ayat:
            return None, intro, f"ayah {n} timed twice"
        ayat[n] = [int(row["start_time"]), int(row["end_time"])]
    if len(ayat) != expected or sorted(ayat) != list(range(1, expected + 1)):
        return None, intro, f"{len(ayat)} timed ayat, our text has {expected}"
    timings = [ayat[n] for n in range(1, expected + 1)]
    for i, (start, end) in enumerate(timings):
        if end <= start:
            return None, intro, f"ayah {i + 1} ends before it starts ({start}-{end})"
        if i and start < timings[i - 1][0]:
            return None, intro, f"ayah {i + 1} starts before ayah {i}"
    return timings, intro, None


def run(reciter):
    read, riwayah = reciter["timing"]["read"], reciter["riwayah"]
    cache = ROOT / "out/timing-cache" / str(read)
    cache.mkdir(parents=True, exist_ok=True)
    surahs, intro, untimed = {}, {}, {}
    for surah in range(1, 115):
        rows = fetch(read, surah, cache)
        timings, opening, problem = check(rows, COUNTS[riwayah][surah - 1])
        if opening:
            intro[str(surah)] = opening
        if problem:
            untimed[str(surah)] = problem
        else:
            surahs[str(surah)] = timings
    out = {"read": read, "riwayah": riwayah, "surahs": surahs, "intro": intro, "untimed": untimed}
    target = ROOT / "data/timings" / f"{reciter['id']}.json"
    target.parent.mkdir(parents=True, exist_ok=True)
    # One surah per line keeps diffs readable and the file compact.
    lines = ['{"read": %d, "riwayah": "%s",' % (read, riwayah), ' "untimed": ' + json.dumps(untimed, ensure_ascii=False) + ",",
             ' "intro": ' + json.dumps(intro, separators=(",", ":")) + ",", ' "surahs": {']
    lines += [f'  "{s}": {json.dumps(t, separators=(",", ":"))}' + ("," if i < len(surahs) - 1 else "")
              for i, (s, t) in enumerate(surahs.items())]
    target.write_text("\n".join(lines) + "\n }}\n", encoding="utf-8")
    print(f"{reciter['id']} (read {read}, {riwayah}): {len(surahs)} surahs timed, "
          f"{len(intro)} with an ayah-0 entry, {len(untimed)} untimed -> {target.relative_to(ROOT)}")
    for surah, problem in untimed.items():
        print(f"    surah {surah}: {problem}")
    return untimed


def main():
    reciters = json.loads((ROOT / "data/reciters.json").read_text(encoding="utf-8"))["reciters"]
    wanted = set(sys.argv[1:])
    for reciter in reciters:
        if "read" in reciter.get("timing", {}) and (not wanted or reciter["id"] in wanted):
            run(reciter)


if __name__ == "__main__":
    main()
