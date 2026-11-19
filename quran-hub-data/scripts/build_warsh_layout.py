#!/usr/bin/env python3
"""Build the Warsh page layout DB and fonts from KFGQPC's official files.

Source: KFGQPC's "مصحف المدينة النبوية للنشر الحاسوبي" (Mushaf Publisher) 3.16,
published at https://qurancomplex.gov.sa/mushaf-computer-publishing
(file /files/downloads/Mushaf-Publisher-3.16.zip). KFGQPC gave written
permission on 2026-11-19 to use their published e-publications unmodified,
with credit (see ../docs/warsh-sources.md).

The download is a Windows installer. This script reads it without running it:
zip -> SetupProject.msi -> embedded CAB -> files. It takes
  * the QCF4 Warsh page fonts (QCF4_Warsh_01_W .. _50_W) and the surah-name
    font (QCF4_QBSML), copied byte for byte;
  * the word-by-word Warsh layout (tables Warsh_Word, Warsh_Page, Warsh_Sura of
    the Access database embedded in the app's data library), read with
    mdbtools and written to SQLite in the same shape as hafs_layout.db.
Glyph codes and word text are stored as published. Line numbers on the 48
pages that the source numbers 2-16 are shifted to 1-15, and one ayah number is
corrected (ERRATA below); nothing else is changed.

Needs: `brew install mdbtools` (mdb-export), the Python package `olefile`,
and bsdtar (built into macOS).

Then build_search.py adds the search index and make_samples.py the pages 1-3
sample bundled in the apps.

Usage:
    python3 scripts/build_warsh_layout.py --publisher ~/Downloads/Mushaf-Publisher-3.16.zip

Output:
    out/warsh_layout.db          pages, words, surahs, juz, rub, page_fonts, line_glyphs, meta
    out/fonts/QCF4_Warsh_NN_W.ttf, out/fonts/QCF4_QBSML.ttf
"""
from __future__ import annotations

import argparse
import csv
import hashlib
import html
import io
import re
import sqlite3
import struct
import subprocess
import sys
import tempfile
import zipfile
from collections import defaultdict
from pathlib import Path

PUBLISHER_SHA256 = "16e7dc5e91c6118f9fceb87244862afac2a616adc6472adac84e2836ac39e28a"
SOURCE = ("KFGQPC Mushaf Publisher 3.16 (qurancomplex.gov.sa/files/downloads/Mushaf-Publisher-3.16.zip), "
          "used with KFGQPC's permission")

# Word type codes (table Quran_Word_Type in the source).
WORD, BASMALAH, SURAH_NAME, AYAH_NUMBER, SAJDA = 1, 4, 5, 6, 8
CHAR_TYPE = {WORD: "word", AYAH_NUMBER: "end", SAJDA: "sajda"}

# Source row ID -> correct ayah. Row 40061 is the first word of 15:22 (it follows
# the 15:21 number marker and precedes 15:22 word 2) but is filed under 15:21.
ERRATA = {40061: (15, 22)}
# Warsh_Sura gives al-Mulk 30 ayat, but its layout (and the Madani count) has 31
# numbered ayat; the ayah count is taken from the layout.
SURA_COUNT_ERRATA = {67}

SCHEMA = """
CREATE TABLE pages (page INTEGER PRIMARY KEY);
CREATE TABLE words (
    page INTEGER NOT NULL,
    line INTEGER NOT NULL,
    position INTEGER NOT NULL,      -- order on its line, 1-based, right to left
    surah INTEGER NOT NULL,
    ayah INTEGER NOT NULL,
    word_index INTEGER NOT NULL,    -- 1-based order of the word in its ayah
    glyph_code TEXT NOT NULL,       -- QCF4 glyph, drawn with the page's font (page_fonts)
    char_type TEXT NOT NULL,        -- word | end (ayah-number marker) | sajda (sajda mark)
    text_uthmani TEXT,              -- KFGQPC Unicode text of the word
    PRIMARY KEY (page, line, position)
);
CREATE INDEX words_page ON words(page);
CREATE TABLE surahs (
    number INTEGER PRIMARY KEY,
    name_arabic TEXT NOT NULL,
    name_simple TEXT NOT NULL,
    translated_name_en TEXT NOT NULL,
    revelation_place TEXT NOT NULL,
    verses_count INTEGER NOT NULL,
    bismillah_pre INTEGER NOT NULL,
    start_page INTEGER
);
CREATE TABLE juz (
    number INTEGER PRIMARY KEY,
    start_page INTEGER NOT NULL,
    start_surah INTEGER NOT NULL,
    start_ayah INTEGER NOT NULL
);
CREATE TABLE rub (number INTEGER PRIMARY KEY, start_page INTEGER NOT NULL);
-- Font file for the words of each page.
CREATE TABLE page_fonts (page INTEGER PRIMARY KEY, font_file TEXT NOT NULL);
-- Surah-name and basmalah lines, each one glyph.
CREATE TABLE line_glyphs (
    page INTEGER NOT NULL,
    line INTEGER NOT NULL,
    kind TEXT NOT NULL,             -- surah | basmalah
    surah INTEGER NOT NULL,
    font_file TEXT NOT NULL,
    glyph_code TEXT NOT NULL,
    PRIMARY KEY (page, line)
);
CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);
"""


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def font_family(data: bytes) -> str | None:
    """Full font name (name ID 4, Windows English) of a TrueType file."""
    if data[:4] not in (b"\x00\x01\x00\x00", b"true"):
        return None
    tables = {}
    for i in range(struct.unpack(">H", data[4:6])[0]):
        tag, _, off, length = struct.unpack(">4sIII", data[12 + 16 * i:28 + 16 * i])
        tables[tag] = off
    off = tables[b"name"]
    _, count, storage = struct.unpack(">HHH", data[off:off + 6])
    for i in range(count):
        pid, _, lang, nid, length, o = struct.unpack(">6H", data[off + 6 + 12 * i:off + 18 + 12 * i])
        if pid == 3 and lang == 0x409 and nid == 4:
            start = off + storage + o
            return data[start:start + length].decode("utf-16-be").strip()
    return None


def extract(publisher: Path, work: Path) -> tuple[dict[str, bytes], Path]:
    """Fonts by full name, and the path of the carved Access database."""
    try:
        import olefile
    except ImportError:
        raise SystemExit("needs the olefile package: python3 -m pip install olefile")
    blob = publisher.read_bytes()
    if sha256(blob) != PUBLISHER_SHA256:
        raise SystemExit(f"{publisher}: SHA-256 differs from the one KFGQPC publishes")
    with zipfile.ZipFile(io.BytesIO(blob)) as z:
        msi = z.read(next(n for n in z.namelist() if n.endswith(".msi")))
    ole = olefile.OleFileIO(msi)
    cab = ole.openstream(max(ole.listdir(), key=ole.get_size)).read()
    if cab[:4] != b"MSCF":
        raise SystemExit("installer layout changed: no embedded CAB")
    (work / "data.cab").write_bytes(cab)
    files = work / "files"
    files.mkdir()
    subprocess.run(["bsdtar", "-xf", str(work / "data.cab"), "-C", str(files)], check=True)

    fonts, database = {}, None
    for f in files.iterdir():
        data = f.read_bytes()
        name = font_family(data)
        if name:
            fonts[name] = data
            continue
        at = data.find(b"Standard Jet DB")
        if at > 4 and data[:2] == b"MZ":
            start = at - 4
            length = struct.unpack("<I", data[start - 4:start])[0]
            database = work / "mushaf.mdb"
            database.write_bytes(data[start:start + length])
    if database is None:
        raise SystemExit("installer layout changed: no layout database found")
    return fonts, database


def table(mdb: Path, name: str) -> list[dict[str, str]]:
    out = subprocess.run(["mdb-export", str(mdb), name], capture_output=True, text=True, check=True).stdout
    return list(csv.DictReader(io.StringIO(out)))


def build(fonts: dict[str, bytes], mdb: Path, out: Path, hafs_db: Path | None) -> Path:
    words = sorted(table(mdb, "Warsh_Word"), key=lambda r: int(r["ID"]))
    pages_meta = {int(r["page_no"]): r for r in table(mdb, "Warsh_Page")}
    suras = {int(r["ID"]): r for r in table(mdb, "Warsh_Sura")}

    fonts_dir = out / "fonts"
    fonts_dir.mkdir(parents=True, exist_ok=True)
    used = sorted({r["FontName"] for r in words})
    for name in used:
        if name not in fonts:
            raise SystemExit(f"font {name} not in the installer")
        (fonts_dir / f"{name}.ttf").write_bytes(fonts[name])

    # Line numbers: most pages use 1-15 (pages 1-2: 1-8); 48 pages use 2-16.
    by_page: dict[int, list[dict]] = defaultdict(list)
    for r in words:
        by_page[int(r["PageNo"])].append(r)
    if sorted(by_page) != list(range(1, 605)):
        raise SystemExit("expected pages 1-604")
    shift = {p: min(int(r["LineNo"]) for r in rows) - 1 for p, rows in by_page.items()}

    english = {}
    if hafs_db and hafs_db.exists():
        english = {n: (s, t) for n, s, t in sqlite3.connect(hafs_db).execute(
            "SELECT number, name_simple, translated_name_en FROM surahs")}

    db_path = out / "warsh_layout.db"
    tmp = db_path.with_suffix(".db.tmp")
    tmp.unlink(missing_ok=True)
    con = sqlite3.connect(tmp)
    con.executescript(SCHEMA)

    word_rows, glyph_rows, page_fonts = [], [], {}
    index_in_ayah: dict[tuple[int, int], int] = defaultdict(int)
    has_basmalah = set()
    for page in range(1, 605):
        positions: dict[int, int] = defaultdict(int)
        for r in by_page[page]:
            line = int(r["LineNo"]) - shift[page]
            kind, code = int(r["Type"]), int(r["FontCode"])
            surah, ayah = ERRATA.get(int(r["ID"]), (int(r["Sura"]), int(r["Verse"])))
            if kind in (BASMALAH, SURAH_NAME):
                glyph_rows.append((page, line, "basmalah" if kind == BASMALAH else "surah", surah,
                                   f"{r['FontName']}.ttf", chr(code)))
                if kind == BASMALAH:
                    has_basmalah.add(surah)
                continue
            if kind not in CHAR_TYPE:
                raise SystemExit(f"unexpected word type {kind} (row {r['ID']})")
            positions[line] += 1
            if kind == WORD:
                index_in_ayah[(surah, ayah)] += 1
            word_rows.append((page, line, positions[line], surah, ayah, index_in_ayah[(surah, ayah)],
                              chr(code), CHAR_TYPE[kind], html.unescape(r["FontUniCode"]).strip()))
            page_fonts.setdefault(page, set()).add(f"{r['FontName']}.ttf")
    for page, names in page_fonts.items():
        if len(names) != 1:
            raise SystemExit(f"page {page} uses several fonts: {names}")

    con.executemany("INSERT INTO pages VALUES (?)", [(p,) for p in range(1, 605)])
    con.executemany("INSERT INTO words VALUES (?,?,?,?,?,?,?,?,?)", word_rows)
    con.executemany("INSERT INTO line_glyphs VALUES (?,?,?,?,?,?)", glyph_rows)
    con.executemany("INSERT INTO page_fonts VALUES (?,?)", [(p, n.pop()) for p, n in sorted(page_fonts.items())])

    counts = defaultdict(int)
    for (surah, ayah) in {(w[3], w[4]) for w in word_rows}:
        counts[surah] += 1
    surah_rows = []
    for n in range(1, 115):
        s = suras[n]
        if int(s["VerseCount"]) != counts[n] and n not in SURA_COUNT_ERRATA:
            raise SystemExit(f"surah {n}: {counts[n]} ayat in the layout, {s['VerseCount']} in Warsh_Sura")
        simple, translated = english.get(n, ("", ""))
        place = "madinah" if "مدن" in s["Place"] else "makkah"
        surah_rows.append((n, s["Name"], simple, translated, place, counts[n],
                           int(n in has_basmalah and n != 1), int(s["PageNo"])))
    con.executemany("INSERT INTO surahs VALUES (?,?,?,?,?,?,?,?)", surah_rows)

    # Quarter marks: Warsh_Page.Hezb_Info names the hizb quarter that starts on a page.
    first_ayah = {}
    for page, line, _, surah, ayah, idx, *_ in word_rows:
        if idx == 1 and page not in first_ayah:
            first_ayah[page] = (surah, ayah)
    rub = {}
    for page, meta in sorted(pages_meta.items()):
        m = re.fullmatch(r"\s*(?:(1/4|1/2|3/4)\s+)?ا?لحزب\s+(\d+)\s*", meta.get("Hezb_Info") or "")
        if m:
            quarter = {"": 0, "1/4": 1, "1/2": 2, "3/4": 3}[m.group(1) or ""]
            rub.setdefault((int(m.group(2)) - 1) * 4 + quarter + 1, page)
    con.executemany("INSERT INTO rub VALUES (?,?)", sorted(rub.items()))
    juz_rows = []
    for j in range(1, 31):
        page = rub.get((j - 1) * 8 + 1) or min(p for p, m in pages_meta.items() if int(m["Part"]) == j)
        juz_rows.append((j, page, *first_ayah.get(page, (0, 0))))
    con.executemany("INSERT INTO juz VALUES (?,?,?,?)", juz_rows)
    con.executemany("INSERT INTO meta VALUES (?,?)", [("source", SOURCE), ("source_sha256", PUBLISHER_SHA256)])
    con.commit()
    con.execute("VACUUM")
    con.close()
    tmp.replace(db_path)
    print(f"wrote {db_path}: {len(word_rows)} words, {len(glyph_rows)} header/basmalah lines, "
          f"{sum(counts.values())} ayat, {len(rub)} quarter marks; {len(used)} fonts in {fonts_dir}",
          file=sys.stderr)
    return db_path


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--publisher", required=True, help="Mushaf-Publisher-3.16.zip from qurancomplex.gov.sa")
    ap.add_argument("--out", default=str(Path(__file__).resolve().parent.parent / "out"))
    ap.add_argument("--hafs", help="hafs_layout.db for English surah names (default: <out>/hafs_layout.db)")
    args = ap.parse_args()
    out = Path(args.out).expanduser()
    out.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as work:
        fonts, mdb = extract(Path(args.publisher).expanduser(), Path(work))
        build(fonts, mdb, out, Path(args.hafs).expanduser() if args.hafs else out / "hafs_layout.db")
    return 0


if __name__ == "__main__":
    sys.exit(main())
