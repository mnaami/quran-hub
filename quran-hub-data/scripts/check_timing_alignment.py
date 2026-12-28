#!/usr/bin/env python3
"""Check that ayah timings follow our ayah boundaries, not only our ayah count.

    /usr/bin/python3 scripts/check_timing_alignment.py --hafs <hafs_layout.db> --warsh <warsh_text.db> [--fix]

A matching count is not proof: al-Fatiha has 7 ayat in both counts but is split differently.
For every timed surah with 8+ ayat we correlate each ayah's duration with its letter count,
in our text for the reciter's riwayah and, where the other riwayah has the same count, in
that text too. A surah is flagged when the other text fits clearly better (+0.15). A low own-text
correlation alone is not a flag: short rhymed ayat (surahs 88, 96) score low for every reciter: the timings were then cut on the other count's boundaries.
With --fix, flagged surahs move from "surahs" to "untimed" in data/timings/<id>.json.
"""
import argparse
import json
import sqlite3
import unicodedata
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


# Checked by hand where the correlation can't tell (al-Fatiha: 7 ayat either way).
KNOWN = {
    "saayed_warsh": {"1": "Kufi split: ayah 5 is the longest of 2-6 (iyyaka na'budu = Hafs 1:5); our Warsh text has it at 1:4"},
}


def letters(text):
    return sum(1 for ch in text if unicodedata.category(ch) == "Lo")


def lengths_hafs(db):
    rows = sqlite3.connect(db).execute(
        "select surah, ayah, text_uthmani from words where char_type='word' order by surah, ayah")
    out = {}
    for surah, ayah, text in rows:
        out.setdefault(surah, {}).setdefault(ayah, 0)
        out[surah][ayah] += letters(text or "")
    return {s: [a[k] for k in sorted(a)] for s, a in out.items()}


def lengths_warsh(db):
    out = {}
    for surah, ayah, text in sqlite3.connect(db).execute("select surah, ayah, text from ayahs order by surah, ayah"):
        out.setdefault(surah, []).append(letters(text))
    return out


def pearson(xs, ys):
    n = len(xs)
    mx, my = sum(xs) / n, sum(ys) / n
    cov = sum((x - mx) * (y - my) for x, y in zip(xs, ys))
    vx = sum((x - mx) ** 2 for x in xs) ** 0.5
    vy = sum((y - my) ** 2 for y in ys) ** 0.5
    return cov / (vx * vy) if vx and vy else 0.0


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--hafs", required=True)
    parser.add_argument("--warsh", required=True)
    parser.add_argument("--fix", action="store_true")
    args = parser.parse_args()
    texts = {"hafs": lengths_hafs(args.hafs), "warsh": lengths_warsh(args.warsh)}
    for path in sorted((ROOT / "data/timings").glob("*.json")):
        data = json.loads(path.read_text(encoding="utf-8"))
        own, other = data["riwayah"], "warsh" if data["riwayah"] == "hafs" else "hafs"
        flagged, scores = {}, []
        for surah, timings in data["surahs"].items():
            s = int(surah)
            if len(timings) < 8:  # too few ayat (and too even in length) for the correlation to mean much
                continue
            durations = [end - start for start, end in timings]
            r_own = pearson(durations, texts[own][s])
            r_other = pearson(durations, texts[other][s]) if len(texts[other][s]) == len(timings) else None
            scores.append(r_own)
            if r_other is not None and r_other > r_own + 0.15:
                flagged[surah] = f"cut on other boundaries? duration~letters r={r_own:.2f} ({own} text)" + (
                    f" vs {r_other:.2f} ({other} text)" if r_other is not None else "")
        for surah, why in KNOWN.get(path.stem, {}).items():
            if surah in data["surahs"]:
                flagged[surah] = why
        median = sorted(scores)[len(scores) // 2] if scores else 0
        print(f"{path.stem}: {len(scores)} surahs checked, median r={median:.2f}, {len(flagged)} flagged")
        for surah, why in flagged.items():
            print(f"    surah {surah}: {why}")
        if args.fix and flagged:
            for surah, why in flagged.items():
                data["surahs"].pop(surah)
                data["untimed"][surah] = why
            data["untimed"] = dict(sorted(data["untimed"].items(), key=lambda kv: int(kv[0])))
            write(path, data)


def write(path, data):
    surahs = data["surahs"]
    lines = ['{"read": %d, "riwayah": "%s",' % (data["read"], data["riwayah"]),
             ' "untimed": ' + json.dumps(data["untimed"], ensure_ascii=False) + ",",
             ' "intro": ' + json.dumps(data["intro"], separators=(",", ":")) + ","]
    if "points" in data:
        lines.append(' "points": ' + json.dumps(data["points"], separators=(",", ":")) + ",")
    lines.append(' "surahs": {')
    lines += [f'  "{s}": {json.dumps(t, separators=(",", ":"))}' + ("," if i < len(surahs) - 1 else "")
              for i, (s, t) in enumerate(surahs.items())]
    path.write_text("\n".join(lines) + "\n }}\n", encoding="utf-8")


if __name__ == "__main__":
    main()
