#!/usr/bin/env python3
"""Make the small bundled samples (pages 1-3 + all surahs/juz + their search rows)
from the full DBs in out/, for the apps' offline fallback.

    /usr/bin/python3 scripts/make_samples.py      # -> out/*_sample.db
"""
import shutil
import sqlite3
import sys
from pathlib import Path

OUT = Path(__file__).resolve().parent.parent / "out"


def trim(full: str, sample: str, sql: str) -> None:
    target = OUT / sample
    shutil.copyfile(OUT / full, target)
    con = sqlite3.connect(target)
    con.executescript(sql + """
        DELETE FROM search_ayahs WHERE page > 3;
        DELETE FROM search_fts WHERE rowid NOT IN (SELECT id FROM search_ayahs);
        INSERT INTO search_fts(search_fts) VALUES ('optimize');
    """)
    con.commit()
    con.execute("VACUUM")
    con.close()
    print(f"{sample}: {target.stat().st_size // 1024} KB", file=sys.stderr)


# Both are KFGQPC layouts (build_warsh_layout.py --riwayah hafs|warsh), with page fonts and line glyphs.
for riwayah in ("hafs", "warsh"):
    trim(f"{riwayah}_layout.db", f"{riwayah}_layout_sample.db", "DELETE FROM words WHERE page > 3; DELETE FROM pages WHERE page > 3;"
         " DELETE FROM line_glyphs WHERE page > 3; DELETE FROM page_fonts WHERE page > 3;")
