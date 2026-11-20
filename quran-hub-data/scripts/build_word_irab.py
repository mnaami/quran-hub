#!/usr/bin/env python3
"""Word-by-word i'rab from the Quranic Treebank, as a tafsir database the apps
show like any other book (one paragraph per word).

Source: Quranpedia's syntax dump (https://quranpedia.net/dumps/syntax.json.gz),
which redistributes The Quranic Treebank by NoorBayan (MIT licence), built on the
Quranic Arabic Corpus of Dr. Kais Dukes. Credit both on Settings > Sources.

Usage:
    /usr/bin/python3 scripts/build_word_irab.py [--dumps <dir>] [--out <dir>]

Output: out/tafsir-words.db, same schema as build_tafsir.py. Each word reads:
    ﴿ٱلْكِتَٰبُ﴾ اسم، بدل، والمبدل منه «ذَٰلِكَ»
and a word made of several parts lists each part:
    ﴿فِيهِ﴾ فِي: حرف جر (جار ومجرور)، متعلق؛ هِ: ضمير، مجرور، والجار «فِيهِ»
"""
from __future__ import annotations

import argparse
import gzip
import json
import sqlite3
import sys
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
URL = "https://quranpedia.net/dumps/syntax.json.gz"

# What the governing word is called for each relation.
HEAD_NAME = {
    "مضاف إليه": "والمضاف", "صفة": "والموصوف", "بدل": "والمبدل منه", "معطوف": "والمعطوف عليه",
    "مجرور": "والجار", "توكيد": "والمؤكَّد", "خبر": "والمبتدأ", "حال": "وصاحب الحال",
    "تمييز": "والمميَّز", "مستثنى": "والمستثنى منه", "منادى": "وحرف النداء",
}
SKIP_POS = {"أل التعريف"}


def describe(word: dict, own: tuple[int, int, int], words: dict, tokens_of: dict) -> str:
    parts = []
    tokens = [t for t in word["tokens"] if t["pos"] not in SKIP_POS]
    for t in tokens:
        bits = [t["pos"]]
        if t.get("constituent") and t["constituent"].get("label"):
            bits[0] += f" ({t['constituent']['label']})"
        rel = t.get("rel_ar")
        if rel:
            if rel != t["pos"]:
                bits.append(rel)
            head = t.get("head")
            if head:
                key = (head["surah"], head["ayah"], head["word"])
                # a head inside the same word (the "بِ" of "بِسْمِ") is named by its part
                name = tokens_of.get(key + (head.get("token"),)) if key == own else words.get(key)
                if name:
                    bits.append(f"{HEAD_NAME.get(rel, 'والعامل')} «{name}»")
        line = "، ".join(bits)
        parts.append(f"{t['text']}: {line}" if len(tokens) > 1 else line)
    return f"﴿{word['text']}﴾ " + "؛ ".join(parts)


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--dumps", default=str(ROOT / "out" / "cache" / "quranpedia"))
    ap.add_argument("--out", default=str(ROOT / "out"))
    args = ap.parse_args()
    dumps, out = Path(args.dumps).expanduser(), Path(args.out).expanduser()
    dumps.mkdir(parents=True, exist_ok=True)
    src = dumps / "syntax.json.gz"
    if not src.exists():
        urllib.request.urlretrieve(URL, src)
    data = json.load(gzip.open(src))["data"]

    words: dict[tuple[int, int, int], str] = {}
    tokens_of: dict[tuple[int, int, int, int], str] = {}
    for row in data:
        for sentence in row["syntax"]["sentences"]:
            for w in sentence["words"]:
                words[(row["surah"], row["ayah"], w["number"])] = w["text"]
                for t in w["tokens"]:
                    tokens_of[(row["surah"], row["ayah"], w["number"], t["number"])] = t["text"]

    target = out / "tafsir-words.db"
    target.unlink(missing_ok=True)
    con = sqlite3.connect(target)
    con.executescript("""
        CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT);
        CREATE TABLE entries(id INTEGER PRIMARY KEY, surah INTEGER, first_ayah INTEGER, last_ayah INTEGER, text TEXT);
        CREATE TABLE ayahs(surah INTEGER, ayah INTEGER, entry_id INTEGER, PRIMARY KEY(surah, ayah)) WITHOUT ROWID;
    """)
    for i, row in enumerate(sorted(data, key=lambda r: (r["surah"], r["ayah"])), start=1):
        lines = [describe(w, (row["surah"], row["ayah"], w["number"]), words, tokens_of)
                 for s in row["syntax"]["sentences"] for w in s["words"]]
        con.execute("INSERT INTO entries VALUES (?,?,?,?,?)", (i, row["surah"], row["ayah"], row["ayah"], "\n".join(lines)))
        con.execute("INSERT INTO ayahs VALUES (?,?,?)", (row["surah"], row["ayah"], i))
    meta = dict(id="words", name="إعراب الكلمات", nameEn="Word-by-word i'rab",
                author="The Quranic Treebank (NoorBayan), on the Quranic Arabic Corpus by Kais Dukes",
                authorEn="The Quranic Treebank (NoorBayan), on the Quranic Arabic Corpus by Kais Dukes",
                source="https://github.com/NoorBayan/Quranic", licence="MIT")
    con.executemany("INSERT INTO meta VALUES (?,?)", meta.items())
    con.commit()
    con.execute("VACUUM")
    con.close()
    print(f"{target.name}: {len(data)} ayahs, {len(words)} words, {target.stat().st_size / 1e6:.1f} MB", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
