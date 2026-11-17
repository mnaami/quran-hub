#!/usr/bin/env python3
"""Fetch the imla'i (everyday) spelling of every Hafs word, for search.

DEV/PROTOTYPE ONLY (Quran.com data) - see ../README.md.

    /usr/bin/python3 scripts/fetch_imlaei.py     # -> out/hafs_imlaei.json

Output: {"surah:ayah": ["word1", ...]} in word order (char_type 'word' only),
aligned with the words table. Raw responses are cached in out/cache/imlaei/.
"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_hafs_layout import API, cached_json  # noqa: E402

ROOT = Path(__file__).resolve().parent.parent
URL = API + "/verses/by_page/{page}?words=true&word_fields=text_imlaei&per_page=all"


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default=str(ROOT / "out"))
    ap.add_argument("--delay", type=float, default=0.2)
    args = ap.parse_args()
    out = Path(args.out)
    cache = out / "cache" / "imlaei"
    cache.mkdir(parents=True, exist_ok=True)
    by_verse: dict[str, dict[int, str]] = {}
    for page in range(1, 605):
        for verse in cached_json(URL.format(page=page), cache / f"{page}.json", args.delay)["verses"]:
            # A verse split across pages comes back on both; key words by position.
            words = by_verse.setdefault(verse["verse_key"], {})
            for w in verse["words"]:
                if w["char_type_name"] == "word":
                    words[w["position"]] = w["text_imlaei"]
        if page % 50 == 0:
            print(f"page {page}", file=sys.stderr)
    result = {k: [v[i] for i in sorted(v)] for k, v in by_verse.items()}
    (out / "hafs_imlaei.json").write_text(json.dumps(result, ensure_ascii=False, separators=(",", ":")))
    print(f"{len(result)} ayat", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
