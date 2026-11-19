# devpack (DEV / PROTOTYPE ONLY)

Hafs (QPC V2) layout data and per-page fonts from the Quran.com API and
static.qurancdn.com, built by `quran-hub-data`. Quran Foundation's terms do not
allow shipping prepackaged databases or fonts without a signed licence.
**Remove before any release.**

Committed: `hafs_layout_sample.db` (pages 1-3 + all surahs and juz),
`fonts/p1.ttf`-`p3.ttf`, `fonts/sura_names.ttf` (surah-name calligraphy),
`warsh_layout_sample.db` (KFGQPC's official Warsh word layout, pages 1-3 + all
surahs, juz and quarter marks), `fonts/QCF4_Warsh_01_W.ttf` and
`fonts/QCF4_QBSML.ttf`, unmodified, from KFGQPC's Mushaf Publisher 3.16 and used
with KFGQPC's permission; see quran-hub-data/docs/warsh-sources.md. For all 604
pages run `scripts/install_devpack.sh` (adds the git-ignored `hafs_layout.db`,
`fonts/p4.ttf`-`p604.ttf`, `warsh_layout.db` and the other QCF4 Warsh fonts).
