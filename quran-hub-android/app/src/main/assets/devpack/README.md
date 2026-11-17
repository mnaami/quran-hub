# devpack (DEV / PROTOTYPE ONLY)

Hafs (QPC V2) layout data and per-page fonts from the Quran.com API and
static.qurancdn.com, built by `quran-hub-data`. Quran Foundation's terms do not
allow shipping prepackaged databases or fonts without a signed licence.
**Remove before any release.**

Committed: `hafs_layout_sample.db` (pages 1-3 + all surahs and juz) and
`fonts/p1.ttf`-`p3.ttf`. For all 604 pages run `scripts/install_devpack.sh`
(adds the git-ignored `hafs_layout.db` and `fonts/p4.ttf`-`p604.ttf`).
