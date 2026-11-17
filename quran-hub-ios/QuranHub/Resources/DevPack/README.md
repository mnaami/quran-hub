# DevPack (DEV / PROTOTYPE ONLY)

Hafs (QPC V2) page layout data and per-page fonts built by
`quran-hub-data/scripts/build_hafs_layout.py` from the Quran.com API and
`static.qurancdn.com`.

They are here only to prototype text mode. Quran Foundation's terms do not
allow shipping prepackaged databases or fonts without a signed license, and
the Quran text must not be modified. **Remove this folder before any release**
and replace it with a licensed resource pack obtained with written permission.

## What is committed

- `hafs_layout_sample.db`: pages 1-3, plus the full surah and juz tables (so the index works).
- `fonts/p1.ttf` - `fonts/p3.ttf`
- `fonts/sura_names.ttf` (surah-name calligraphy, 578 KB, from
  `https://static.qurancdn.com/fonts/quran/surah-names/v2/sura_names.ttf`)

- `warsh_text_sample.db` (74 KB): KFGQPC Warsh text (v10) for pages 1-3 plus
  all surahs and juz, with HarfBuzz-shaped glyphs; and `fonts/warsh.10.ttf`
  (250 KB). KFGQPC publishes **no licence** for these; see
  `quran-hub-data/docs/warsh-sources.md`. Warsh line breaks inside an ayah are
  approximated.

## Full pack (all 604 pages, not committed)

```bash
cd ../quran-hub-data
/usr/bin/python3 scripts/build_hafs_layout.py --pages 1-604
/usr/bin/python3 scripts/build_warsh_text.py --sample 1-3   # needs hb-shape (brew install harfbuzz)
scripts/install_devpack.sh
cd ../quran-hub-ios && xcodegen generate
```

This adds `hafs_layout.db`, `fonts/p4.ttf`-`p604.ttf` and, after
`build_warsh_text.py --sample 1-3`, the full `warsh_text.db` (11.6 MB) here (git-ignored).
The app uses `hafs_layout.db` when present, else the sample. Pages with no
data or no font show the placeholder.
