#!/usr/bin/env python3
"""Text pages of the Muhammadi mushaf: our KFGQPC Warsh words on the printed edition's 638 pages and lines.

PRIVATE TEST, not cleared for release. Never commit the font, the page images or the output.

    /opt/anaconda3/bin/python3 scripts/build_muhammadi_text.py --font <AALMAGHRIBI.otf> \
        [--warsh out/warsh_layout.db] [--images out/muhammadi/muhammadi_layout.db] [--out out/muhammadi]

In:   the words of warsh_layout.db (build_warsh_layout.py), the page and line of every ayah part in
      muhammadi_layout.db (build_muhammadi.py), and muhammadi_lines.json: the first word of every printed line.
      That file comes from the print, so it is kept out of the repo until its use is cleared.
Out:  <out>/muhammadi_text_layout.db, in the format of the other layout packs, and a copy of the font beside it.

The words are never changed: `text_uthmani` is the KFGQPC text. `glyph_code` is what is drawn, the same word in the
codes this font uses for the Moroccan signs (glyph_text). The font predates the Unicode signs, so it has them under
other codes, and draws some standard codes as another sign: its tanwin forms, for one, are swapped. Every rule below
was checked by eye against the printed pages.

Lines follow the print. A printed surah title takes two lines and its basmalah starts the first text line; here the
title is one row and the basmalah the next, in the reader's own style, so the page keeps its number of lines.
"""
from __future__ import annotations

import argparse
import json
import re
import shutil
import sqlite3
import subprocess
import sys
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LINES = Path(__file__).resolve().parent / "muhammadi_lines.json"
FONT = "AALMAGHRIBI.otf"
PAGES, PER_PAGE = 638, 15
BASMALAH = "بِسْمِ اِ۬للَّهِ اِ۬لرَّحْمَٰنِ اِ۬لرَّحِيمِ"
HIZB, HIZB_GLYPH, SAJDA_GLYPH = "\u06de", "\u061f", "\u00a6"
# Hizb signs our text has one ayah later than the print; the print is followed.
MOVED_HIZB = {(2, 226): (2, 225), (7, 200): (7, 199)}
# Surahs that open with a hizb sign in the print (before the basmalah). Our text has none there.
HIZB_AT_SURAH = (6, 14, 15, 16, 17, 18, 20, 21, 22, 23, 26, 28, 33, 34, 38, 40, 45, 46, 49, 51, 55, 56, 58, 60, 61, 62,
                 63, 65, 66, 67, 70, 72, 75, 76, 78, 79, 81, 82, 87, 90, 92, 94, 98, 106)

FATHA, DAMMA, KASRA, SHADDA, MADDA, SMALL_ALEF = "\u064e", "\u064f", "\u0650", "\u0651", "\u0653", "\u0670"
DOT_ABOVE, DOT_BELOW, DOT_MIDDLE = "\u06ec", "\u06ea", "\u06df"  # on an alef: how a wasl alef or eased hamza is read
ZWJ, ZWNJ, TATWEEL = "\u200d", "\u200c", "\u0640"
JOINS = "[بتثجحخسشصضطظعغفقكلمنهيئـ]"  # letters that join to the next one
MARKS = "\u064b-\u065f\u0670\u06d6-\u06ed"

# Together (idgham, ikhfa) and stacked (izhar) tanwin have each other's codes in this font.
TANWIN = str.maketrans({"\u0656": "\u064d", "\u064d": "\u0656", "\u0657": "\u064b", "\u064b": "\u0657",
                        "\u065e": "\u064c", "\u064c": "\u0658"})
# The five words whose eased hamza (tashil) keeps its fatha next to the dot.
TASHIL = {"ا" + FATHA + DOT_MIDDLE + rest for rest in ("نزِلَ", "لْقِيَ", "شْهِدُواْ", "ذَا", "لَٰهٞ")}
# In order: earlier rules take the longer sequences.
SIGNS = [
    # A wasl alef: vowel and dot are one shape with the alef.
    ("ا" + FATHA + DOT_ABOVE, "\u06f0"), ("ا" + KASRA + DOT_ABOVE, "\u06f1"), ("ا" + DAMMA + DOT_ABOVE, "\u06f4"),
    ("ا" + FATHA + DOT_BELOW, "\u06f2"), ("ا" + KASRA + DOT_BELOW, "\u06f3"), ("ا" + DAMMA + DOT_BELOW, "\u06f5"),
    ("ا" + FATHA + DOT_MIDDLE, "\u06f8"), ("ا" + KASRA + DOT_MIDDLE, "\u06f9"), ("ا" + DAMMA + DOT_MIDDLE, "\u06f6"),
    # An eased hamza: a plain dot.
    ("ا" + DOT_MIDDLE + FATHA, "\u00b0ا"), ("ا" + DOT_MIDDLE + DAMMA, "\u08f0"), ("ا" + DOT_MIDDLE, "\u06f7"),
    (DOT_MIDDLE, "\u00b0"), ("ا" + DOT_ABOVE + SMALL_ALEF, "ا" + DOT_ABOVE + "\u061b"),
    # A vowel with the small meem (iqlab).
    (FATHA + "\u06e2", "\u065a"), (KASRA + "\u06e2", "\u0659"), (DAMMA + "\u06e2", "\u065b"),
    # Small waw, yeh and noon.
    ("\u06e5" + MADDA, "\ufe7d"), ("\u06e5", "\ufe7c"),
    ("\u06e6" + MADDA, "\u00bf"), ("\u06e6" + FATHA, "\ufe7a"), ("\u06e6", ZWNJ + "\u0681"),
    (TATWEEL + "\u06e7", ZWJ + "\ufbe7" + ZWJ), ("\u06e7", ZWJ + "\ufbe7" + ZWJ), ("\u06e8", "ن"),
    # The stop sign, the imala dot, the final yeh; a direction mark that draws nothing.
    ("\u06d6", "\u0610"), (DOT_BELOW, "\u06ed"), ("\u06d2", "\u0649"), ("\u200f", ""),
]


def glyph_text(word: str) -> str:
    """The codes that make the font draw `word` as the print has it."""
    if word == HIZB:
        return HIZB_GLYPH
    if word in TASHIL:
        word = "ا" + FATHA + "\u00b0" + word[3:]
    t = word.translate(TANWIN)
    t = re.sub(f"مَ{DOT_ABOVE}ن[{SHADDA}{FATHA}]+ا", "\ufbeb", t)  # تَأْمَنَّا with its ishmam dot, one shape

    def lam(m: re.Match) -> str:
        """Lam and its small alef are one shape; with yeh-hamza (أُوْلَٰٓئِكَ) that shape has the alef and madda too."""
        joined = re.search(f"{JOINS}[{MARKS}]*$", t[:m.start()])
        if m.group(0).endswith("ئ" + KASRA):
            return (ZWJ + "\ufbed" if joined else "\ufbec") + ZWJ
        return (ZWJ + "\ufb7d" if joined else "\ufb7c") + ZWJ + m.group(1)

    t = re.sub(f"ل({SHADDA}?{FATHA}){SMALL_ALEF}(?:{MADDA}ئ{KASRA})?(?!{MADDA})", lam, t)
    t = re.sub(f"^ا{SMALL_ALEF}", "\u06ef", t)
    # Lam and hamza-alef with madda (لَأٓيَٰتٖ): the hamza stands before the lam-alef.
    t = re.sub(f"ل({SHADDA}?[{FATHA}{KASRA}])أ{MADDA}", lambda m: "ء" + FATHA + "ل" + m.group(1) + "ا", t)
    # Hamza-alef with damma has its hamza on the stem, unless it is part of a lam-alef.
    t = re.sub(f"(ل[\u064b-\u0652]*)?أ{DAMMA}", lambda m: m.group(0) if m.group(1) else "\u0671" + DAMMA, t)
    # Hamza above a yeh: the font's yeh-hamza has it below, so a yeh with the vowel-and-hamza signs.
    t = t.replace("\u064a\u0654", "\u0626").replace("\u064a\u0652\u0654", "\u064a\u0652" + TATWEEL + "\u0654")
    above = {FATHA: "\u0615", DAMMA: "\u0616", "\u0652": "\u0614"}
    t = re.sub(f"\u0626([{FATHA}{DAMMA}\u0652])", lambda m: "\u064a" + above[m.group(1)], t)
    # Lam-alef: in this hand the lam is the left stroke, so the two letters' marks change places.
    t = re.sub(f"ل([\u064b-\u0652]*)([اأإ])([\u0657\u064b-{MADDA}\u065a\u065e\u0658]*)",
               lambda m: "ل" + m.group(3) + m.group(2) + m.group(1), t)
    for code, drawn in SIGNS:
        t = t.replace(code, drawn)
    # A small alef after a fatha or imala dot stands beside its letter, not on top: on a short stroke after a joining letter, as a
    # spacing sign after the others (with a madda those keep it on top: the spacing sign has no place for the madda).
    t = re.sub(f"([دذرزو]{SHADDA}?{FATHA}){SMALL_ALEF}(?!{MADDA})", "\\1\u061b", t)
    t = re.sub(f"([بتثجحخسشصضطظعغفقكلمنهيئ]{SHADDA}?[{FATHA}\u06ed]){SMALL_ALEF}(?={MADDA}?.)", f"\\1{TATWEEL}{SMALL_ALEF}", t)
    # A joiner between a shape and its marks would leave the marks unattached, across the letter.
    return re.sub(f"{ZWJ}([\u0610-\u061a{MARKS}\ufe70]+)", lambda m: m.group(1) + ZWJ, t)


SCHEMA = """
CREATE TABLE pages (page INTEGER PRIMARY KEY);
CREATE TABLE words (
    page INTEGER NOT NULL,
    line INTEGER NOT NULL,
    position INTEGER NOT NULL,      -- order on its line, 1-based, right to left
    surah INTEGER NOT NULL,
    ayah INTEGER NOT NULL,
    word_index INTEGER NOT NULL,    -- 1-based order of the word in its ayah
    glyph_code TEXT NOT NULL,       -- the word in the font's codes (glyph_text)
    char_type TEXT NOT NULL,        -- word | end (ayah-number marker) | sajda | rub (a hizb sign our text lacks)
    text_uthmani TEXT,              -- KFGQPC Unicode text of the word
    PRIMARY KEY (page, line, position)
);
CREATE INDEX words_page ON words(page);
CREATE TABLE page_fonts (page INTEGER PRIMARY KEY, font_file TEXT NOT NULL);
CREATE TABLE line_glyphs (
    page INTEGER NOT NULL,
    line INTEGER NOT NULL,
    kind TEXT NOT NULL,             -- surah (no glyph: the reader's own calligraphy) | basmalah
    surah INTEGER NOT NULL,
    font_file TEXT NOT NULL,
    glyph_code TEXT NOT NULL,
    PRIMARY KEY (page, line)
);
CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);
"""


def ayah_words(warsh: sqlite3.Connection) -> dict[tuple[int, int], list[tuple[int, str, str]]]:
    """(word_index, char_type, text) of every ayah in order, its hizb signs where the print has them."""
    out: dict[tuple[int, int], list] = defaultdict(list)
    for surah, ayah, index, kind, text in warsh.execute(
            "SELECT surah, ayah, word_index, char_type, text_uthmani FROM words ORDER BY page, line, position"):
        out[surah, ayah].append((index, kind, text))
    for late, early in MOVED_HIZB.items():
        if out[late][0][2] != HIZB:
            raise SystemExit(f"{late}: expected a hizb sign first")
        out[late] = [(index - 1, kind, text) for index, kind, text in out[late][1:]]
        out[early].insert(0, (1, "rub", HIZB))
    for surah in HIZB_AT_SURAH:
        out[surah, 1].insert(0, (1, "rub", HIZB))
    return dict(out)


def page_rows(lines: dict[int, list[tuple[int, int]]], titles: dict[int, list[int]]) -> dict[int, list]:
    """Per page its rows: ("text", printed line), ("surah", n), ("basmalah", n) or None for a blank one.

    `lines`: page -> (printed line, first surah on it) in order; `titles`: page -> surah titles by printed line.
    """
    out = {}
    for page, content in lines.items():
        items = [(line, ("text", line)) for line, _ in content] + [(line, ("surah", s)) for line, s in titles.get(page, [])]
        rows: list = []
        for _, item in sorted(items, key=lambda i: i[0]):
            if item[0] == "text":
                rows.append(item)
            else:  # at-Tawbah has no basmalah
                rows += [None, item] if item[1] == 9 else [item, ("basmalah", item[1])]
        out[page] = rows
    return out


def build(warsh: sqlite3.Connection, images: sqlite3.Connection, starts: dict[str, list], db: Path) -> dict:
    ayahs = ayah_words(warsh)
    order = [(s, a, *w) for (s, a), words in sorted(ayahs.items()) for w in words]
    # Printed line of every word: a line runs from its first word to the next line's.
    first = {tuple(ref): (int(page), i) for page, refs in starts.items() for i, ref in enumerate(refs)}
    if len(first) != sum(map(len, starts.values())):
        raise SystemExit("a word starts two lines")
    printed: dict[int, list[int]] = defaultdict(list)
    for page, line in images.execute("SELECT DISTINCT page, line FROM segments ORDER BY page, line"):
        printed[page].append(line)
    for page, refs in starts.items():
        if len(refs) != len(printed[int(page)]):
            raise SystemExit(f"page {page}: {len(refs)} lines, the print has {len(printed[int(page)])}")
    placed: dict[tuple[int, int], list] = defaultdict(list)
    at, last = None, None
    for word in order:
        s, a, index, kind, _ = word
        if kind == "end":  # many lines start with the number of the ayah that ended the line before
            at = first.pop((s, a, index + 1), at)
        if kind != "end" and (s, a, index) != last:
            at = first.pop((s, a, index), at)
        last = (s, a, index)
        placed[at[0], printed[at[0]][at[1]]].append(word)
    if first:
        raise SystemExit(f"line starts that are no word: {list(first)[:5]}")

    # Titles stand on the printed lines without text, before the line where their surah starts.
    opening = {words[i][0]: key for key, words in placed.items() for i in range(len(words))
               if words[i][1] == 1 and words[i][2] == 1}
    titles: dict[int, list] = defaultdict(list)
    for surah, (page, line) in opening.items():
        if page > 2 and line == printed[page][0] and line == 0:  # the title is at the foot of the page before
            titles[page - 1].append((PER_PAGE, surah))
        else:
            titles[page].append((line - 0.5, surah))
    rows = page_rows({p: [(line, 0) for line in lines] for p, lines in printed.items()}, titles)

    db.unlink(missing_ok=True)
    con = sqlite3.connect(db)
    con.executescript(SCHEMA)
    for page, content in sorted(rows.items()):
        if page > 2 and len(content) > PER_PAGE:
            raise SystemExit(f"page {page} has {len(content)} rows")
        con.execute("INSERT INTO pages VALUES (?)", (page,))
        con.execute("INSERT INTO page_fonts VALUES (?,?)", (page, FONT))
        for row, item in enumerate(content, start=1):
            if item is None:
                continue
            if item[0] == "text":
                for position, (s, a, index, kind, text) in enumerate(placed[page, item[1]], start=1):
                    glyph = f"\ufd3f{a}\ufd3e" if kind == "end" else SAJDA_GLYPH if kind == "sajda" else glyph_text(text)
                    con.execute("INSERT INTO words VALUES (?,?,?,?,?,?,?,?,?)",
                                (page, row, position, s, a, index, glyph, kind, text))
            else:
                basmalah = " ".join(map(glyph_text, BASMALAH.split())) if item[0] == "basmalah" else ""
                con.execute("INSERT INTO line_glyphs VALUES (?,?,?,?,?,?)",
                            (page, row, item[0], item[1], FONT if basmalah else "", basmalah))
    import build_search
    con.executescript(build_search.SCHEMA)
    for table in ("surahs", "juz", "rub"):  # same pages as the image edition
        con.execute(images.execute("SELECT sql FROM sqlite_master WHERE name = ?", (table,)).fetchone()[0])
    for table in ("surahs", "juz", "rub", "search_ayahs"):
        found = images.execute(f"SELECT * FROM {table}").fetchall()
        con.executemany(f"INSERT INTO {table} VALUES ({','.join('?' * len(found[0]))})", found)
    con.executemany("INSERT INTO search_fts(rowid, norm) VALUES (?,?)",
                    images.execute("SELECT docid, c0norm FROM search_fts_content"))
    con.executemany("INSERT INTO meta VALUES (?,?)", [
        ("riwayah", "warsh"), ("edition", "muhammadi"),
        ("source", "Text: KFGQPC Warsh. Font and page layout: Mohammed VI Foundation for the Publication of the Holy Quran.")])
    con.commit()
    con.execute("VACUUM")
    counts = dict(con.execute("SELECT char_type, COUNT(*) FROM words GROUP BY 1"))
    con.close()
    return counts


def missing_glyphs(db: Path, font: Path) -> list[str]:
    """The drawn texts for which the font has an empty box (needs HarfBuzz's hb-shape)."""
    con = sqlite3.connect(db)
    texts = [t for t, in con.execute("SELECT DISTINCT glyph_code FROM words UNION SELECT glyph_code FROM line_glyphs") if t]
    con.close()
    shaped = subprocess.run(["hb-shape", "--direction=rtl", "--script=arab", "--no-glyph-names", "--no-positions",
                             "--no-clusters", f"--font-file={font}"], input="\n".join(texts), capture_output=True, text=True, check=True)
    lines = shaped.stdout.splitlines()
    if len(lines) != len(texts):
        raise SystemExit("hb-shape did not answer for every word")
    return [t for t, line in zip(texts, lines) if "0" in line.strip("[]").split("|")]


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--font", type=Path, required=True)
    ap.add_argument("--warsh", type=Path, default=ROOT / "out" / "warsh_layout.db")
    ap.add_argument("--images", type=Path, default=ROOT / "out" / "muhammadi" / "muhammadi_layout.db")
    ap.add_argument("--out", type=Path, default=ROOT / "out" / "muhammadi")
    args = ap.parse_args()
    sys.path.insert(0, str(Path(__file__).resolve().parent))
    db = args.out / "muhammadi_text_layout.db"
    open_ro = lambda f: sqlite3.connect(f"file:{f}?mode=ro", uri=True)
    if not LINES.exists():
        raise SystemExit(f"{LINES.name} is missing: it is not in the repo (see the top of this script)")
    counts = build(open_ro(args.warsh), open_ro(args.images), json.loads(LINES.read_text())["pages"], db)
    bad = missing_glyphs(db, args.font)
    if bad:
        raise SystemExit(f"{len(bad)} words have a sign the font lacks: {bad[:10]}")
    if args.font.resolve() != (args.out / FONT).resolve():
        shutil.copyfile(args.font, args.out / FONT)
    print(f"{db}: {counts}, {db.stat().st_size / 1e6:.1f} MB", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
