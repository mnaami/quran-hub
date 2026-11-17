#!/usr/bin/env python3
"""Add a Quran search index to the layout DBs (idempotent).

    /usr/bin/python3 scripts/build_search.py              # out/hafs_layout.db and out/warsh_text.db

Tables added to each DB:
    search_ayahs(id INTEGER PRIMARY KEY, surah, ayah, page, text, alt)
        text  display text, Uthmani, no ayah number
        alt   one entry per space-separated token of `text`: the search_key() of
              that word's everyday (imla'i) spelling when it differs from the
              Uthmani one ("_" otherwise; "+" joins words, e.g. يَـٰٓأَيُّهَا -> ي+يه).
              The apps use it to highlight words matched by either spelling.
    search_fts   FTS4(norm), rowid = search_ayahs.id
        norm  search_key() of the text, then every alt key, so a query in either
              spelling matches (see arabic_normalize.py)

Imla'i spellings, in order of preference:
    Hafs   per-word text_imlaei from Quran.com (out/hafs_imlaei.json, fetch_imlaei.py)
    Warsh  the Uthmani->imla'i key pairs learnt from Hafs (same rasm, nearly always)
    both   data/spelling_variants.json, a small hand table that fills gaps

FTS4 (not FTS5) because Android's system SQLite has no FTS5. The apps query
`search_fts MATCH` with per-term prefix and clitic alternatives.
"""
from __future__ import annotations

import argparse
import json
import sqlite3
import sys
from collections import Counter, defaultdict
from difflib import SequenceMatcher
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from arabic_normalize import search_key  # noqa: E402

ROOT = Path(__file__).resolve().parent.parent
CLITICS = ["", "و", "ف", "ب", "ل", "ك", "وب", "ول", "وك", "فب", "فل", "فك"]
NONE = "_"

SCHEMA = """
DROP TABLE IF EXISTS search_fts;
DROP TABLE IF EXISTS search_ayahs;
CREATE TABLE search_ayahs (id INTEGER PRIMARY KEY, surah INTEGER NOT NULL, ayah INTEGER NOT NULL,
                           page INTEGER NOT NULL, text TEXT NOT NULL, alt TEXT NOT NULL);
CREATE VIRTUAL TABLE search_fts USING fts4(norm, tokenize=simple);
"""


class Variants:
    """Everyday-spelling keys for Uthmani word keys."""

    def __init__(self, learnt: dict[str, str] | None = None):
        table = json.loads((ROOT / "data" / "spelling_variants.json").read_text(encoding="utf-8"))["variants"]
        self.learnt = learnt or {}
        # Longest first, so يبني wins over a shorter key that prefixes it.
        self.table = sorted(((search_key(v["uthmani"]), search_key(v["imlaei"])) for v in table),
                            key=lambda kv: -len(kv[0]))

    def alt(self, key: str) -> str | None:
        if key in self.learnt:
            return self.learnt[key]
        for uth, iml in self.table:
            for c in CLITICS:
                if not key.startswith(c + uth):
                    continue
                suffix = key[len(c + uth):]
                # Short suffixes (ـهم ...) only for single words: يقوم must not match يقومون.
                if suffix == "" or (len(suffix) <= 2 and " " not in iml):
                    return c + iml + suffix
        return None


def word_alt(uthmani: str, imlaei: str | None, variants: Variants) -> str | None:
    key = search_key(uthmani)
    alt = search_key(imlaei) if imlaei else None
    if not alt or alt == key:
        alt = variants.alt(key)
    return alt if alt and alt != key else None


def tokens_and_alts(words: list[tuple[str, str | None]], variants: Variants) -> tuple[str, str]:
    """Display text and the aligned alt column for (uthmani, imlaei) words."""
    tokens, alts = [], []
    for uthmani, imlaei in words:
        parts = [p for p in uthmani.split(" ") if p]
        if not parts:
            continue
        alt = word_alt(uthmani, imlaei, variants)
        tokens.extend(parts)
        alts.append(alt.replace(" ", "+") if alt else NONE)
        alts.extend([NONE] * (len(parts) - 1))  # pause marks written as separate tokens
    return " ".join(tokens), " ".join(alts)


def load_imlaei(src: Path) -> dict[str, list[str]]:
    for path in (src / "hafs_imlaei.json", ROOT / "out" / "hafs_imlaei.json"):
        if path.exists():
            return json.loads(path.read_text(encoding="utf-8"))
    print("warning: no hafs_imlaei.json (run fetch_imlaei.py); using the hand table only", file=sys.stderr)
    return {}


def aligned(uthmani: list[str], imlaei: list[str]) -> bool:
    """False when the two word lists are shifted (a few ayat split words differently)."""
    for uth, iml in zip(uthmani, imlaei):
        ku, ki = search_key(uth), search_key(iml).replace(" ", "")
        if ku != ki and SequenceMatcher(None, ku, ki).ratio() < 0.5:
            return False
    return True


def hafs_words(con: sqlite3.Connection, imlaei: dict[str, list[str]]):
    """[(surah, ayah, page, [(uthmani, imlaei)])] in mushaf order."""
    by_ayah: dict[tuple[int, int], list] = defaultdict(list)
    pages: dict[tuple[int, int], int] = {}
    for s, a, p, text in con.execute("""SELECT surah, ayah, page, text_uthmani FROM words
                                        WHERE char_type = 'word' ORDER BY surah, ayah, word_index"""):
        by_ayah[(s, a)].append(text)
        pages[(s, a)] = min(p, pages.get((s, a), p))
    out = []
    for (s, a), uth in sorted(by_ayah.items()):
        iml = imlaei.get(f"{s}:{a}")
        if iml is None or len(iml) != len(uth) or not aligned(uth, iml):
            iml = [None] * len(uth)
        out.append((s, a, pages[(s, a)], list(zip(uth, iml))))
    return out


def learn_pairs(rows) -> dict[str, str]:
    """Uthmani key -> imla'i key, where Hafs consistently spells the word differently."""
    seen: dict[str, Counter] = defaultdict(Counter)
    for _, _, _, words in rows:
        for uth, iml in words:
            if iml:
                seen[search_key(uth)][search_key(iml)] += 1
    learnt = {}
    for key, counts in seen.items():
        alt, n = counts.most_common(1)[0]
        if alt != key and alt and n >= 0.8 * sum(counts.values()):
            learnt[key] = alt
    return learnt


def hafs_rows(con: sqlite3.Connection, src: Path):
    rows = hafs_words(con, load_imlaei(src))
    variants = Variants()
    return [(s, a, p, *tokens_and_alts(words, variants)) for s, a, p, words in rows]


def warsh_rows(con: sqlite3.Connection, src: Path):
    learnt = {}
    hafs_db = src / "hafs_layout.db"
    if hafs_db.exists():
        hcon = sqlite3.connect(hafs_db)
        learnt = learn_pairs(hafs_words(hcon, load_imlaei(src)))
        hcon.close()
    variants = Variants(learnt)
    out = []
    for s, a, p, text in con.execute("SELECT surah, ayah, page, text FROM ayahs ORDER BY surah, ayah"):
        words = text.split(" ")
        # Drop the trailing ayah number (joined by a no-break space).
        words[-1] = words[-1].split(" ")[0].rstrip("٠١٢٣٤٥٦٧٨٩")
        out.append((s, a, p, *tokens_and_alts([(w, None) for w in words if w], variants)))
    return out


def add_search(db: Path, rows_of) -> int:
    con = sqlite3.connect(db)
    rows = rows_of(con, db.parent)
    con.executescript(SCHEMA)
    con.executemany("INSERT INTO search_ayahs VALUES (?,?,?,?,?,?)",
                    [(i + 1, s, a, p, t, alt) for i, (s, a, p, t, alt) in enumerate(rows)])
    con.executemany("INSERT INTO search_fts(rowid, norm) VALUES (?,?)",
                    [(i + 1, " ".join([search_key(t)] + [k for k in alt.replace("+", " ").split(" ") if k != NONE]))
                     for i, (_, _, _, t, alt) in enumerate(rows)])
    con.execute("INSERT INTO search_fts(search_fts) VALUES ('optimize')")
    con.commit()
    con.execute("VACUUM")
    con.close()
    return len(rows)


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--src", default=str(ROOT / "out"))
    args = ap.parse_args()
    src = Path(args.src).expanduser()
    for name, rows_of in (("hafs_layout.db", hafs_rows), ("warsh_text.db", warsh_rows)):
        if (src / name).exists():
            print(f"{name}: {add_search(src / name, rows_of)} ayat indexed", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
