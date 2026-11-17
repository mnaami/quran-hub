# devpack (DEV / PROTOTYPE ONLY)

Hafs (QPC V2) layout data and per-page fonts from the Quran.com API and
static.qurancdn.com, built by `quran-hub-data`. Quran Foundation's terms do not
allow shipping prepackaged databases or fonts without a signed licence.
**Remove before any release.**

Committed: `hafs_layout_sample.db` (pages 1-3 + all surahs and juz),
`fonts/p1.ttf`-`p3.ttf`, `fonts/sura_names.ttf` (surah-name calligraphy),
`warsh_text_sample.db` (KFGQPC Warsh v10, pages 1-3 + all surahs and juz,
HarfBuzz-shaped) and `fonts/warsh.10.ttf`. KFGQPC publishes no licence for the
Warsh text or font; see quran-hub-data/docs/warsh-sources.md. For all 604 pages run `scripts/install_devpack.sh`
(adds the git-ignored `hafs_layout.db`, `fonts/p4.ttf`-`p604.ttf` and `warsh_text.db`).
