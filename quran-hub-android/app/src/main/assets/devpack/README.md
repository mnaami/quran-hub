# devpack (bundled sample, pages 1-3)

Both riwayat come from KFGQPC's Mushaf Publisher 3.16 (official files, unmodified,
used with KFGQPC's permission; credit مجمع الملك فهد لطباعة المصحف الشريف بالمدينة المنورة),
built by `quran-hub-data/scripts/build_warsh_layout.py --riwayah hafs|warsh` and
`make_samples.py`; see quran-hub-data/docs/warsh-sources.md.

Committed: `hafs_layout_sample.db` and `warsh_layout_sample.db` (pages 1-3 + all
surahs, juz and quarter marks), `fonts/QCF4_Hafs_01_W.ttf` and
`fonts/QCF4_Warsh_01_W.ttf` (pages 1-14/15 and every basmalah), `fonts/QCF4_QBSML.ttf`
(surah names) and `fonts/sura_names.ttf` (Quran.com surah-name calligraphy for the
index and top bar: not cleared for release yet). Other pages come from the downloadable
packs. `scripts/install_devpack.sh` copies the full git-ignored DBs and fonts here for
offline development; never build a store release with them installed.
