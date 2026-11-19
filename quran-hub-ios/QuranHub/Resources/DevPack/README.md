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

- `warsh_layout_sample.db` (72 KB): KFGQPC's official Warsh word layout for
  pages 1-3 plus all surahs, juz and quarter marks; `fonts/QCF4_Warsh_01_W.ttf`
  (pages 1-14 and every basmalah) and `fonts/QCF4_QBSML.ttf` (surah names),
  unmodified. From KFGQPC's Mushaf Publisher 3.16 on qurancomplex.gov.sa, used
  with KFGQPC's permission (credit shown in the app); see
  `quran-hub-data/docs/warsh-sources.md`.

## Full pack (all 604 pages, not committed)

```bash
cd ../quran-hub-data
/usr/bin/python3 scripts/build_hafs_layout.py --pages 1-604
python3 scripts/build_warsh_layout.py --publisher Mushaf-Publisher-3.16.zip --sample 1-3  # needs mdbtools, olefile
scripts/install_devpack.sh
cd ../quran-hub-ios && xcodegen generate
```

This adds `hafs_layout.db`, `fonts/p4.ttf`-`p604.ttf` and, after
`build_warsh_layout.py`, the full `warsh_layout.db` and QCF4 Warsh fonts here (git-ignored).
The app uses `hafs_layout.db` when present, else the sample. Pages with no
data or no font show the placeholder.
