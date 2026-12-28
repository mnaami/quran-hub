#!/usr/bin/env python3
"""Write the apps' reciters.json from data/reciters.json (DEV ONLY audio, see docs/audio-sources.md).

    /usr/bin/python3 scripts/app_reciters.py

Keeps reciters whose files are numbered like our text for their riwayah, and adds:
    basmala_file  file played before ayah 1 of surahs 2-114 except 9, or null (none available)
    file_map      {"SSSAAA": "SSSAAA"} where our ayah lives in another file (Abdul Basit Warsh, surah 67),
                  or {"SSS": "name"} where a surah file has an odd name
    mode          "ayah" (one file per ayah, SSSAAA.mp3) or "surah" (one gapless file per surah, SSS.mp3,
                  played by seeking with data/timings/<id>.json from scripts/fetch_timings.py)
Copies the result into the iOS bundle and Android assets, and each surah-mode reciter's timings to
iOS Resources/Timings/timing_<id>.json and Android assets/timings/<id>.json.
"""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TARGETS = [ROOT.parent / "quran-hub-ios/QuranHub/Resources/reciters.json",
           ROOT.parent / "quran-hub-android/app/src/main/assets/reciters.json"]
TIMING_TARGETS = [ROOT.parent / "quran-hub-ios/QuranHub/Resources/Timings/timing_{id}.json",
                  ROOT.parent / "quran-hub-android/app/src/main/assets/timings/{id}.json"]


def main():
    src = json.loads((ROOT / "data/reciters.json").read_text(encoding="utf-8"))
    out = []
    for r in src["reciters"]:
        if r["numbering"] != r["riwayah"]:
            continue  # cut on Hafs boundaries; needs a Madani->Kufi map before it can follow our Warsh text
        entry = {k: r[k] for k in ("id", "name_en", "name_ar", "riwayah", "base_url", "bitrate_kbps")}
        entry["mode"] = r.get("mode", "ayah")
        # Surah files carry their own basmala before ayah 1's start time.
        # basmala_in_ayah1: the folder's SSS001 already starts with the basmala (Al-Banna).
        entry["basmala_file"] = ("001001.mp3" if r["riwayah"] == "hafs" and entry["mode"] == "ayah"
                                 and not r.get("basmala_in_ayah1") else None)
        if entry["mode"] == "surah":
            source = ROOT / r["timing"]["file"]
            if not source.exists():  # QUA timings aren't in git
                raise SystemExit(f"{source.relative_to(ROOT)} is missing: run scripts/fetch_qua_timings.py {r['id']}")
            timing = json.loads(source.read_text(encoding="utf-8"))
            compact = {"surahs": timing["surahs"], "untimed": sorted(int(s) for s in timing["untimed"])}
            if "points" in timing:
                compact["points"] = timing["points"]
            for pattern in TIMING_TARGETS:
                target = Path(str(pattern).format(id=r["id"]))
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_text(json.dumps(compact, separators=(",", ":")) + "\n", encoding="utf-8")
        if r["id"] == "abdulbasit_warsh":
            # Our 67:9 and 67:10 are both in 067009; our 67:N (N >= 11) is file 067(N-1).
            entry["file_map"] = {f"067{n:03d}": f"067{n - 1:03d}" for n in range(10, 32)}
        if "file_map" in r:
            entry["file_map"] = r["file_map"]
        out.append(entry)
    text = json.dumps({"schemaVersion": 1, "note": src["note"], "reciters": out}, ensure_ascii=False, indent=1) + "\n"
    for target in TARGETS:
        target.write_text(text, encoding="utf-8")
        print(target, len(out), "reciters")


if __name__ == "__main__":
    main()
