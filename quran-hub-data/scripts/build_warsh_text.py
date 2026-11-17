#!/usr/bin/env python3
"""Build a DEV/PROTOTYPE Warsh text DB from the KFGQPC Warsh Uthmanic data (v10).

DEV/PROTOTYPE ONLY - see ../README.md and ../docs/warsh-sources.md. KFGQPC
publishes no licence for this data or font; do not ship the output.

Usage:
    /usr/bin/python3 scripts/build_warsh_text.py

Output:
    out/warsh_text.db           SQLite: surahs, ayahs, juz, shaped, meta
    out/fonts/warsh.10.ttf      KFGQPC Warsh Uthmanic font (Unicode, standard shaping)
    out/cache/warsh/            downloaded source files (reused on re-runs)

Shaping: CoreText (iOS/macOS) does not apply this font's GPOS mark positioning,
so harakat collapse into the letters. With HarfBuzz installed (`brew install
harfbuzz`, provides `hb-shape`) each word is shaped once here and the glyph IDs
and offsets are stored in `shaped`; the app draws those glyphs with the
original font. The text and the font are not modified.

The text is stored exactly as published. Ayah numbering is the Madani count
used by Warsh (6214 ayat), not the Kufan count used by Hafs (6236).
"""
from __future__ import annotations

import argparse
import json
import re
import shutil
import sqlite3
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request
from pathlib import Path

# GitHub mirror of the data KFGQPC published for developers (v10, 2021-08-05),
# served through jsDelivr. The KFGQPC developer page itself is offline (404).
MIRROR = "https://cdn.jsdelivr.net/gh/thetruetruth/quran-data-kfgqpc@main/warsh"
DATA_URL = MIRROR + "/data/warshData_v10.json"
FONT_URL = MIRROR + "/font/warsh.10.ttf"
# Revelation place is not in the Warsh data; surah order is the same as Hafs.
CHAPTERS_URL = "https://api.quran.com/api/v4/chapters"
USER_AGENT = "quran-hub-dev-pipeline/0.1"

SCHEMA = """
CREATE TABLE surahs (
    number INTEGER PRIMARY KEY,
    name_arabic TEXT NOT NULL,       -- as published by KFGQPC (for the Warsh font)
    name_en TEXT NOT NULL,           -- KFGQPC transliteration, e.g. Al-Fātiḥah
    revelation_place TEXT,           -- makkah | madinah
    verses_count INTEGER NOT NULL,   -- Madani count
    start_page INTEGER NOT NULL
);
CREATE TABLE ayahs (
    surah INTEGER NOT NULL,
    ayah INTEGER NOT NULL,
    page INTEGER NOT NULL,           -- page where the ayah starts
    page_end INTEGER NOT NULL,       -- differs from page for ayat that run over a page break
    line_start INTEGER NOT NULL,     -- 1-15 on `page`
    line_end INTEGER NOT NULL,       -- 1-15 on `page_end`
    juz INTEGER NOT NULL,
    text TEXT NOT NULL,              -- Warsh Uthmani text incl. the ayah-number digits
    PRIMARY KEY (surah, ayah)
);
CREATE INDEX ayahs_page ON ayahs(page);
-- HarfBuzz shaping of each word (words = ayah text split on U+0020), in font units:
-- "gid:dx:dy:ax,..." in visual left-to-right order.
CREATE TABLE shaped (
    surah INTEGER NOT NULL,
    ayah INTEGER NOT NULL,
    word_index INTEGER NOT NULL,
    glyphs TEXT NOT NULL,
    PRIMARY KEY (surah, ayah, word_index)
);
CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);
CREATE TABLE juz (
    number INTEGER PRIMARY KEY,
    start_page INTEGER NOT NULL,
    start_surah INTEGER NOT NULL,
    start_ayah INTEGER NOT NULL
);
"""


def fetch(url: str, retries: int = 4) -> bytes:
    for attempt in range(retries):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
            with urllib.request.urlopen(req, timeout=60) as resp:
                return resp.read()
        except urllib.error.HTTPError as e:
            if e.code == 404 or attempt == retries - 1:
                raise
        except urllib.error.URLError:
            if attempt == retries - 1:
                raise
        time.sleep(2 ** attempt)
    raise RuntimeError("unreachable")


def cached(url: str, path: Path) -> bytes:
    if path.exists():
        return path.read_bytes()
    body = fetch(url)
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_suffix(path.suffix + ".tmp")
    tmp.write_bytes(body)
    tmp.replace(path)
    return body


def page_range(value: object) -> tuple[int, int]:
    """'12' -> (12, 12); '12-13' (ayah over a page break) -> (12, 13)."""
    parts = [int(p) for p in re.split(r"\s*[-–]\s*", str(value).strip()) if p]
    return parts[0], parts[-1]


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--out", default=str(Path(__file__).resolve().parent.parent / "out"))
    ap.add_argument("--no-shape", action="store_true", help="skip HarfBuzz shaping")
    ap.add_argument("--sample", help="also write a copy with only these pages' ayahs, e.g. 1-3")
    args = ap.parse_args()
    out = Path(args.out)
    cache = out / "cache"

    rows = json.loads(cached(DATA_URL, cache / "warsh" / "warshData_v10.json"))
    font = out / "fonts" / "warsh.10.ttf"
    font.parent.mkdir(parents=True, exist_ok=True)
    font.write_bytes(cached(FONT_URL, cache / "warsh" / "warsh.10.ttf"))
    try:
        chapters = json.loads(cached(CHAPTERS_URL, cache / "chapters.json"))["chapters"]
        places = {c["id"]: c["revelation_place"] for c in chapters}
    except (urllib.error.URLError, KeyError):
        places = {}

    db_path = out / "warsh_text.db"
    tmp = db_path.with_suffix(".db.tmp")
    tmp.unlink(missing_ok=True)
    con = sqlite3.connect(tmp)
    con.executescript(SCHEMA)

    surahs: dict[int, dict] = {}
    juz_start: dict[int, tuple[int, int, int]] = {}
    ayahs = []
    for r in sorted(rows, key=lambda r: r["id"]):
        surah, ayah = int(r["sura_no"]), int(r["aya_no"])
        start, end = page_range(r["page"])
        ayahs.append((surah, ayah, start, end, int(r["line_start"]), int(r["line_end"]),
                      int(r["jozz"]), r["aya_text"].strip()))
        info = surahs.setdefault(surah, {"name_ar": r["sura_name_ar"].strip(),
                                         "name_en": r["sura_name_en"].strip(),
                                         "count": 0, "start": start})
        info["count"] += 1
        juz_start.setdefault(int(r["jozz"]), (start, surah, ayah))

    con.executemany("INSERT INTO ayahs VALUES (?,?,?,?,?,?,?,?)", ayahs)
    con.executemany("INSERT INTO surahs VALUES (?,?,?,?,?,?)", [
        (n, s["name_ar"], s["name_en"], places.get(n), s["count"], s["start"])
        for n, s in sorted(surahs.items())])
    con.executemany("INSERT INTO juz VALUES (?,?,?,?)",
                    [(n, *start) for n, start in sorted(juz_start.items())])
    if not args.no_shape:
        shape_words(con, ayahs, font)
    con.commit()
    con.execute("VACUUM")
    con.close()
    tmp.replace(db_path)
    print(f"wrote {db_path}: {len(surahs)} surahs, {len(ayahs)} ayat", file=sys.stderr)
    if args.sample:
        first, last = (int(x) for x in args.sample.split("-"))
        sample = out / "warsh_text_sample.db"
        sample.write_bytes(db_path.read_bytes())
        con = sqlite3.connect(sample)
        con.execute("DELETE FROM ayahs WHERE page_end < ? OR page > ?", (first, last))
        con.execute("DELETE FROM shaped WHERE NOT EXISTS (SELECT 1 FROM ayahs a "
                    "WHERE a.surah = shaped.surah AND a.ayah = shaped.ayah)")
        con.commit()
        con.execute("VACUUM")
        con.close()
        print(f"wrote {sample} (pages {first}-{last})", file=sys.stderr)
    return 0


def words_of(text: str) -> list[str]:
    """Same split as the app: on U+0020 only (the ayah number stays on its word)."""
    return [w for w in text.split(" ") if w]


def shape_words(con: sqlite3.Connection, ayahs: list[tuple], font: Path) -> None:
    hb = shutil.which("hb-shape")
    if not hb:
        print("hb-shape not found: skipping shaping (brew install harfbuzz)", file=sys.stderr)
        return
    keys, lines = [], []
    for surah, ayah, *_, text in ayahs:
        for index, word in enumerate(words_of(text), start=1):
            keys.append((surah, ayah, index))
            lines.append(word)
    with tempfile.NamedTemporaryFile("w", encoding="utf-8", suffix=".txt", delete=False) as f:
        f.write("\n".join(lines) + "\n")
        path = f.name
    result = subprocess.run([hb, f"--text-file={path}", "--output-format=json", "--no-glyph-names", str(font)],
                            capture_output=True, text=True, check=True)
    Path(path).unlink()
    shaped = [json.loads(line) for line in result.stdout.splitlines() if line.strip()]
    if len(shaped) != len(keys):
        raise SystemExit(f"hb-shape returned {len(shaped)} results for {len(keys)} words")
    con.executemany("INSERT INTO shaped VALUES (?,?,?,?)", [
        (*key, ",".join(f"{g['g']}:{g['dx']}:{g['dy']}:{g['ax']}" for g in glyphs))
        for key, glyphs in zip(keys, shaped)])
    upem = re.search(r"Units-Per-EM:\s*(\d+)",
                     subprocess.run(["hb-info", str(font)], capture_output=True, text=True).stdout)
    con.execute("INSERT INTO meta VALUES ('units_per_em', ?)", (upem.group(1) if upem else "2048",))
    con.execute("INSERT INTO meta VALUES ('shaper', ?)",
                (subprocess.run([hb, "--version"], capture_output=True, text=True).stdout.splitlines()[0],))
    print(f"shaped {len(keys)} words", file=sys.stderr)


if __name__ == "__main__":
    sys.exit(main())
