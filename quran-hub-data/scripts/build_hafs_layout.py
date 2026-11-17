#!/usr/bin/env python3
"""Build a DEV/PROTOTYPE Hafs (Madinah, QPC V2) page layout DB and fetch per-page fonts.

DEV/PROTOTYPE ONLY - see ../README.md. Do not ship the output.

Usage:
    python3 scripts/build_hafs_layout.py                # pages 1-3
    python3 scripts/build_hafs_layout.py --pages 1-604  # whole mushaf
    python3 scripts/build_hafs_layout.py --pages 1,50,604 --out out

Output:
    out/hafs_layout.db   SQLite: pages, words, surahs, juz
    out/fonts/p{N}.ttf   QPC V2 per-page fonts
    out/fonts/sura_names.ttf  surah-name calligraphy font
    out/cache/           raw API responses; re-runs reuse them, so an
                         interrupted run resumes where it stopped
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
# Surah-name calligraphy used by Quran.com: "%03d" of the surah number renders
# the full "surah <name>" title through a ligature.
SURAH_NAMES_FONT_URL = "https://static.qurancdn.com/fonts/quran/surah-names/v2/sura_names.ttf"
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
CREATE TABLE surahs (
    number INTEGER PRIMARY KEY,
    name_arabic TEXT NOT NULL,
    name_simple TEXT NOT NULL,          -- English transliteration, e.g. Al-Fatihah
    translated_name_en TEXT NOT NULL,   -- e.g. The Opener
    revelation_place TEXT NOT NULL,     -- makkah | madinah
    verses_count INTEGER NOT NULL,
    bismillah_pre INTEGER NOT NULL,
    start_page INTEGER                  -- NULL when the start page was not built
);
CREATE TABLE juz (
    number INTEGER PRIMARY KEY,
    start_page INTEGER NOT NULL,
    start_surah INTEGER NOT NULL,
    start_ayah INTEGER NOT NULL
);
-- Rub' al-hizb (quarter hizb), 240 in all: hizb = (number - 1) / 4 + 1.
CREATE TABLE rub (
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


def cached_json(url: str, path: Path, delay: float) -> dict:
    """Fetch url once; later runs read the cached copy."""
    if path.exists():
        return json.loads(path.read_text(encoding="utf-8"))
    body = fetch(url)
    data = json.loads(body)  # validate before caching
    tmp = path.with_suffix(".tmp")
    tmp.write_bytes(body)
    tmp.replace(path)
    time.sleep(delay)
    return data


def collect_verses(responses: list[dict]) -> list[dict]:
    """All distinct verses from the by_page responses, in mushaf order.

    The API is not consistent at page boundaries: an ayah printed entirely on
    page N is sometimes returned only for page N+1, and an ayah that runs over
    two pages can come back for both. So verses are merged across responses
    and each word is later placed by its own page_number.
    """
    verses: dict[int, dict] = {}
    for data in responses:
        for verse in data["verses"]:
            verses.setdefault(verse["id"], verse)
    return [verses[k] for k in sorted(verses)]


def word_rows(verses: list[dict], pages: set[int]) -> list[tuple]:
    rows = []
    line_pos: dict[tuple[int, int], int] = {}
    for verse in verses:
        surah, ayah = (int(x) for x in verse["verse_key"].split(":"))
        for w in sorted(verse["words"], key=lambda w: w["position"]):
            page, line = w["page_number"], w["line_number"]
            if page not in pages:
                continue
            key = (page, line)
            line_pos[key] = line_pos.get(key, 0) + 1
            rows.append((page, line, line_pos[key], surah, ayah, w["position"],
                         w["code_v2"], w["char_type_name"], w.get("text_uthmani")))
    return rows


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--pages", default="1-3", help="e.g. 1-3, 1-604, 1,2,50")
    ap.add_argument("--out", default=str(Path(__file__).resolve().parent.parent / "out"))
    ap.add_argument("--no-fonts", action="store_true")
    ap.add_argument("--delay", type=float, default=0.3,
                    help="seconds to wait after each network request (default 0.3)")
    args = ap.parse_args()

    pages = parse_pages(args.pages)
    out = Path(args.out)
    cache = out / "cache" / "pages"
    for d in (out / "fonts", cache):
        d.mkdir(parents=True, exist_ok=True)
    db_path = out / "hafs_layout.db"
    tmp = db_path.with_suffix(".db.tmp")
    tmp.unlink(missing_ok=True)

    con = sqlite3.connect(tmp)
    con.executescript(SCHEMA)
    chapters = cached_json(CHAPTERS_URL, out / "cache" / "chapters.json", args.delay)["chapters"]

    # Neighbouring pages are fetched too (not stored) so ayat that the API
    # files under the next/previous page are not lost on partial builds.
    fetch_pages = sorted({q for p in pages for q in (p - 1, p, p + 1) if 1 <= q <= 604})
    responses = []
    for page in fetch_pages:
        responses.append(cached_json(PAGE_URL.format(page=page), cache / f"{page}.json", args.delay))
        if page in pages and not args.no_fonts:
            font = out / "fonts" / f"p{page}.ttf"
            if not font.exists():
                tmp_font = font.with_suffix(".tmp")
                tmp_font.write_bytes(fetch(FONT_URL.format(page=page)))
                tmp_font.replace(font)
                time.sleep(args.delay)
        print(f"fetched page {page}", file=sys.stderr)

    if not args.no_fonts:
        names_font = out / "fonts" / "sura_names.ttf"
        if not names_font.exists():
            names_font.write_bytes(fetch(SURAH_NAMES_FONT_URL))

    verses = collect_verses(responses)
    page_set = set(pages)
    rows = word_rows(verses, page_set)
    con.executemany("INSERT INTO pages VALUES (?)", [(p,) for p in pages])
    con.executemany("INSERT INTO words VALUES (?,?,?,?,?,?,?,?,?)", rows)
    print(f"{len(rows)} words on {len(pages)} pages", file=sys.stderr)

    juz_start: dict[int, tuple[int, int, int]] = {}
    rub_start: dict[int, tuple[int, int, int]] = {}
    for verse in verses:
        surah, ayah = (int(x) for x in verse["verse_key"].split(":"))
        first_page = min(w["page_number"] for w in verse["words"])
        juz_start.setdefault(verse["juz_number"], (first_page, surah, ayah))
        rub_start.setdefault(verse["rub_el_hizb_number"], (first_page, surah, ayah))

    start_pages = dict(con.execute(
        "SELECT surah, MIN(page) FROM words WHERE ayah = 1 AND word_index = 1 GROUP BY surah"))
    con.executemany("INSERT INTO surahs VALUES (?,?,?,?,?,?,?,?)", [
        (c["id"], c["name_arabic"], c["name_simple"], c["translated_name"]["name"],
         c["revelation_place"], c["verses_count"], int(c["bismillah_pre"]), start_pages.get(c["id"]))
        for c in chapters])
    # A juz is recorded only when the page before its start was fetched too,
    # so its first verse is known for sure.
    fetched = set(fetch_pages)
    con.executemany("INSERT INTO juz VALUES (?,?,?,?)", [
        (n, *start) for n, start in sorted(juz_start.items())
        if n == 1 or start[0] - 1 in fetched])
    con.executemany("INSERT INTO rub VALUES (?,?,?,?)", [
        (n, *start) for n, start in sorted(rub_start.items())
        if n == 1 or start[0] - 1 in fetched])
    con.commit()
    con.execute("VACUUM")
    con.close()
    tmp.replace(db_path)
    print(f"wrote {db_path}", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
