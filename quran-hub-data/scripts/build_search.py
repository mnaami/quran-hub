#!/usr/bin/env python3
"""Add a Quran search index to the layout DBs (idempotent).

    /usr/bin/python3 scripts/build_search.py              # out/hafs_layout.db and out/warsh_text.db

Tables added to each DB:
    search_ayahs(id INTEGER PRIMARY KEY, surah, ayah, page, text)   display text, Uthmani, no ayah number
    search_fts   FTS4(norm), rowid = search_ayahs.id                search_key() of the text (see arabic_normalize.py)

FTS4 (not FTS5) because Android's system SQLite has no FTS5. The apps query
`search_fts MATCH` with per-term prefix and clitic alternatives.
"""
from __future__ import annotations

import argparse
import sqlite3
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from arabic_normalize import search_key  # noqa: E402

ROOT = Path(__file__).resolve().parent.parent

SCHEMA = """
DROP TABLE IF EXISTS search_fts;
DROP TABLE IF EXISTS search_ayahs;
CREATE TABLE search_ayahs (id INTEGER PRIMARY KEY, surah INTEGER NOT NULL, ayah INTEGER NOT NULL,
                           page INTEGER NOT NULL, text TEXT NOT NULL);
CREATE VIRTUAL TABLE search_fts USING fts4(norm, tokenize=simple);
"""


def hafs_rows(con: sqlite3.Connection):
    rows = con.execute("""
        SELECT surah, ayah, MIN(page), GROUP_CONCAT(text_uthmani, ' ')
        FROM (SELECT surah, ayah, page, text_uthmani FROM words
              WHERE char_type = 'word' ORDER BY surah, ayah, word_index)
        GROUP BY surah, ayah ORDER BY surah, ayah""").fetchall()
    return [(s, a, p, t) for s, a, p, t in rows]


def warsh_rows(con: sqlite3.Connection):
    out = []
    for s, a, p, text in con.execute("SELECT surah, ayah, page, text FROM ayahs ORDER BY surah, ayah"):
        words = text.split(" ")
        # Drop the trailing ayah number (joined by a no-break space).
        words[-1] = words[-1].split(" ")[0].rstrip("٠١٢٣٤٥٦٧٨٩")
        out.append((s, a, p, " ".join(w for w in words if w)))
    return out


def add_search(db: Path, rows_of) -> int:
    con = sqlite3.connect(db)
    con.executescript(SCHEMA)
    rows = rows_of(con)
    con.executemany("INSERT INTO search_ayahs VALUES (?,?,?,?,?)",
                    [(i + 1, s, a, p, t) for i, (s, a, p, t) in enumerate(rows)])
    con.executemany("INSERT INTO search_fts(rowid, norm) VALUES (?,?)",
                    [(i + 1, search_key(t)) for i, (_, _, _, t) in enumerate(rows)])
    con.execute("INSERT INTO search_fts(search_fts) VALUES ('optimize')")
    con.commit()
    con.execute("VACUUM")
    con.close()
    return len(rows)


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--src", default=str(ROOT / "out"))
    args = ap.parse_args()
    src = Path(args.src)
    for name, rows_of in (("hafs_layout.db", hafs_rows), ("warsh_text.db", warsh_rows)):
        if (src / name).exists():
            print(f"{name}: {add_search(src / name, rows_of)} ayat indexed", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
