#!/usr/bin/env python3
"""Ayah timings from Quranic Universal Audio (QUA) for surah-file reciters mp3quran.net doesn't time.

    /usr/bin/python3 scripts/fetch_qua_timings.py [id ...] [--audio DIR]

For every reciter in data/reciters.json whose timing has "qua" ({"release", "slug"}), downloads the
QUA GitHub release file and the reciter's 114 surah files (cached in out/qua-cache/, or in
DIR/SSS.mp3), and writes data/timings/<id>.json as fetch_timings.py does, plus
    "points": {"2": [[byte, ms], ...]}   # where to open the file to hear each ayah
These files are VBR MP3s: the players' own seeking (100-entry Xing table) is up to 36 s off in
al-Baqarah, so the apps open the file at an ayah's byte instead. Each point is an MP3 frame a
little before the ayah's start (PREROLL frames, for the bit reservoir).

The output is NOT committed (.gitignore): the QUA Dataset License 1.0 allows use in a free app that
credits QUD Technologies, but not publishing the data, raw or converted. See docs/audio-sources.md.
"""
import argparse
import gzip
import json
import urllib.request
import zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from fetch_timings import COUNTS, ROOT, check

RELEASE = "https://github.com/QUD-Technologies/quranic-universal-audio/releases/download/{release}/{slug}.zip"
CACHE = ROOT / "out/qua-cache"
PREROLL = 2

BITRATES = {1: [0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320],
            2: [0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160]}
RATES = {3: [44100, 48000, 32000], 2: [22050, 24000, 16000], 0: [11025, 12000, 8000]}


def download(url, path):
    if not path.exists():
        path.parent.mkdir(parents=True, exist_ok=True)
        request = urllib.request.Request(url, headers={"User-Agent": "quran-hub-dev/1.0"})
        part = path.with_suffix(".part")
        with urllib.request.urlopen(request, timeout=300) as response:
            part.write_bytes(response.read())
        part.rename(path)
    return path


def frame_index(data):
    """(byte of each audio frame, ms per frame) of a Layer III file; the Xing/Info frame is not audio."""
    pos = 0
    if data[:3] == b"ID3":
        pos = 10 + (data[6] << 21 | data[7] << 14 | data[8] << 7 | data[9])
    offsets, first, frame_ms = [], True, None
    while pos + 4 <= len(data):
        h = data[pos:pos + 4]
        version, layer = h[1] >> 3 & 3, h[1] >> 1 & 3
        bitrate, rate = h[2] >> 4, h[2] >> 2 & 3
        if h[0] != 0xFF or h[1] & 0xE0 != 0xE0 or version == 1 or layer != 1 or bitrate in (0, 15) or rate == 3:
            if data[pos:pos + 3] == b"TAG" or len(data) - pos < 4096:
                break  # trailing tag
            raise ValueError(f"no MP3 frame at byte {pos}")
        mpeg1 = version == 3
        hz = RATES[version][rate]
        size = (144 if mpeg1 else 72) * BITRATES[1 if mpeg1 else 2][bitrate] * 1000 // hz + (h[2] >> 1 & 1)
        frame_ms = (1152 if mpeg1 else 576) * 1000 / hz
        if not (first and (b"Xing" in data[pos:pos + 64] or b"Info" in data[pos:pos + 64])):
            offsets.append(pos)
        first = False
        pos += size
    return offsets, frame_ms


def ayah_rows(verses, surah, expected):
    """fetch_timings-style rows. Repeats of an ayah are merged; a skipped ayah with a gap that fits it is filled."""
    spans = {}
    for ref, start, end, _canonical, gap in verses:
        s, a = (int(x) for x in ref.split(":"))
        if s == surah:
            old = spans.get(a)
            spans[a] = [min(old[0], start), max(old[1], end), gap] if old else [start, end, gap]
    for a in range(2, expected):
        if a not in spans and a - 1 in spans and a + 1 in spans and spans[a - 1][2] >= 2000:
            spans[a] = [spans[a - 1][1], spans[a + 1][0], 0]
            print(f"    {surah}:{a} not timed: uses the {spans[a][1] - spans[a][0]} ms gap between its neighbours")
    return [{"ayah": a, "start_time": s, "end_time": e} for a, (s, e, _) in sorted(spans.items())]


def lines(table):
    return ",\n".join(f'  "{k}": {json.dumps(v, separators=(",", ":"))}' for k, v in table.items())


def run(reciter, audio_dir):
    qua, counts = reciter["timing"]["qua"], COUNTS[reciter["riwayah"]]
    archive = download(RELEASE.format(**qua), CACHE / f"{qua['slug']}-{qua['release']}.zip")
    with zipfile.ZipFile(archive) as z:
        verses = json.loads(gzip.decompress(z.read("verse_timestamps.json.gz")))["rows"]
    names = reciter.get("file_map", {})
    folder = Path(audio_dir) if audio_dir else CACHE / reciter["id"]
    with ThreadPoolExecutor(4) as pool:
        files = list(pool.map(lambda s: download(f"{reciter['base_url']}{names.get(f'{s:03d}', f'{s:03d}')}.mp3", folder / f"{s:03d}.mp3"),
                              range(1, 115)))
    surahs, untimed, points = {}, {}, {}
    for surah, path in enumerate(files, 1):
        timings, _, problem = check(ayah_rows(verses, surah, counts[surah - 1]), counts[surah - 1])
        if not problem:
            offsets, frame_ms = frame_index(path.read_bytes())
            if timings[-1][1] > len(offsets) * frame_ms + 1000:
                problem = "timings run past the end of the audio"
        if problem:
            untimed[str(surah)] = problem
            print(f"    surah {surah}: {problem}")
            continue
        surahs[str(surah)] = timings
        frames = [max(0, int(start / frame_ms) - PREROLL) for start, _ in timings]
        points[str(surah)] = [[offsets[f], round(f * frame_ms)] for f in frames]
    target = ROOT / "data/timings" / f"{reciter['id']}.json"
    target.write_text(f'{{"read": 0, "riwayah": "{reciter["riwayah"]}",\n "untimed": {json.dumps(untimed)},\n'
                      f' "intro": {{}},\n "points": {{\n{lines(points)}\n }},\n'
                      f' "surahs": {{\n{lines(surahs)}\n }}}}\n', encoding="utf-8")
    print(f"{reciter['id']}: {len(surahs)} surahs timed, {len(untimed)} untimed -> {target.relative_to(ROOT)}")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("ids", nargs="*")
    parser.add_argument("--audio", help="folder that already has SSS.mp3")
    args = parser.parse_args()
    for reciter in json.loads((ROOT / "data/reciters.json").read_text(encoding="utf-8"))["reciters"]:
        if "qua" in reciter.get("timing", {}) and (not args.ids or reciter["id"] in args.ids):
            run(reciter, args.audio)


if __name__ == "__main__":
    main()
