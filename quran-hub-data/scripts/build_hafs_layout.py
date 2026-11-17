#!/usr/bin/env python3
"""Build a DEV/PROTOTYPE Hafs (Madinah, QPC V2) page layout DB and fetch per-page fonts.

DEV/PROTOTYPE ONLY - see ../README.md. Do not ship the output.

Usage:
    python3 scripts/build_hafs_layout.py                # pages 1-3
    python3 scripts/build_hafs_layout.py --pages 1-604  # whole mushaf
    python3 scripts/build_hafs_layout.py --pages 1,50,604 --out out

Output:
    out/hafs_layout.db   SQLite: pages, words, surahs
    out/fonts/p{N}.ttf   QPC V2 per-page fonts
"""
from __future__ import annotations

import argparse
import json
import sqlite3
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

API = "https://api.quran.com/api/v4"
PAGE_URL = (API + "/verses/by_page/{page}?words=true"
            "&word_fields=code_v2,page_number,line_number,text_uthmani&per_page=all")
CHAPTERS_URL = API + "/chapters"
FONT_URL = "https://static.qurancdn.com/fonts/quran/hafs/v2/ttf/p{page}.ttf"
USER_AGENT = "quran-hub-dev-pipeline/0.1"

SCHEMA = """
CREATE TABLE pages (page INTEGER PRIMARY KEY);
CREATE TABLE words (
    page INTEGER NOT NULL,
    line INTEGER NOT NULL,
    position INTEGER NOT NULL,      -- order of the word on its line, 1-based, right to left
    surah INTEGER NOT NULL,
    ayah INTEGER NOT NULL,
    word_index INTEGER NOT NULL,    -- position of the word within its ayah (API "position")
    glyph_code TEXT NOT NULL,       -- QPC V2 code_v2, drawn with font p{page}
    char_type TEXT NOT NULL,        -- word | end (ayah-number glyph) | ...
    text_uthmani TEXT,
    PRIMARY KEY (page, line, position)
);
CREATE INDEX words_page ON words(page);
CREATE TABLE surahs (surah INTEGER PRIMARY KEY, name_arabic TEXT NOT NULL,
                     name_simple TEXT NOT NULL, bismillah_pre INTEGER NOT NULL);
"""


def fetch(url: str, retries: int = 4) -> bytes:
    for attempt in range(retries):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
            with urllib.request.urlopen(req, timeout=30) as resp:
                return resp.read()
        except urllib.error.HTTPError as e:
            if e.code == 404 or attempt == retries - 1:
                raise
        except urllib.error.URLError:
            if attempt == retries - 1:
                raise
        time.sleep(2 ** attempt)
    raise RuntimeError("unreachable")


def parse_pages(spec: str) -> list[int]:
    pages: set[int] = set()
    for part in spec.split(","):
        if "-" in part:
            a, b = part.split("-")
            pages.update(range(int(a), int(b) + 1))
        else:
            pages.add(int(part))
    bad = [p for p in pages if not 1 <= p <= 604]
    if bad:
        raise SystemExit(f"pages out of range 1-604: {bad}")
    return sorted(pages)


def page_rows(page: int) -> list[tuple]:
    data = json.loads(fetch(PAGE_URL.format(page=page)))
    rows = []
    line_pos: dict[int, int] = {}
    for verse in data["verses"]:
        surah, ayah = (int(x) for x in verse["verse_key"].split(":"))
        for w in verse["words"]:
            if w["page_number"] != page:
                raise ValueError(f"page {page}: word on page {w['page_number']}")
            line = w["line_number"]
            line_pos[line] = line_pos.get(line, 0) + 1
            rows.append((page, line, line_pos[line], surah, ayah, w["position"],
                         w["code_v2"], w["char_type_name"], w.get("text_uthmani")))
    return rows


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--pages", default="1-3", help="e.g. 1-3, 1-604, 1,2,50")
    ap.add_argument("--out", default=str(Path(__file__).resolve().parent.parent / "out"))
    ap.add_argument("--no-fonts", action="store_true")
    args = ap.parse_args()

    pages = parse_pages(args.pages)
    out = Path(args.out)
    (out / "fonts").mkdir(parents=True, exist_ok=True)
    db_path = out / "hafs_layout.db"
    tmp = db_path.with_suffix(".db.tmp")
    tmp.unlink(missing_ok=True)

    con = sqlite3.connect(tmp)
    con.executescript(SCHEMA)
    chapters = json.loads(fetch(CHAPTERS_URL))["chapters"]
    con.executemany("INSERT INTO surahs VALUES (?,?,?,?)",
                    [(c["id"], c["name_arabic"], c["name_simple"], int(c["bismillah_pre"])) for c in chapters])

    for page in pages:
        rows = page_rows(page)
        con.execute("INSERT INTO pages VALUES (?)", (page,))
        con.executemany("INSERT INTO words VALUES (?,?,?,?,?,?,?,?,?)", rows)
        print(f"page {page}: {len(rows)} words", file=sys.stderr)
        if not args.no_fonts:
            font = out / "fonts" / f"p{page}.ttf"
            if not font.exists():
                font.write_bytes(fetch(FONT_URL.format(page=page)))
    con.commit()
    con.execute("VACUUM")
    con.close()
    tmp.replace(db_path)
    print(f"wrote {db_path}", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
