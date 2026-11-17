# How the "Wahy" app renders Warsh and Hafs (study, 2026-11-17)

Research only. Nothing from Wahy (data, fonts, images, code) is copied into
this repository. The APK was pulled from the owner's phone to
`~/Data/apps/quran-hub-research/wahy/` (outside the repo) and inspected:
file listing, SQLite schema and row counts, font `name` tables, and strings
(host names and API paths) in the compiled app. Extracted files were deleted
afterwards.

## The app

- Package `com.logicdev.quran_reader` ("Wahy", wahy.net), version 1.4.9
  (versionCode 160), from Google Play. minSdk 24, targetSdk 36.
- Flutter app (Dart AOT in `libapp.so`), ~90 MB base APK + 28 MB native split.

## How the mushaf is rendered: glyph fonts + a word-level layout DB

Both Hafs and Warsh use the **same approach we use for Hafs**: KFGQPC per-page
QCF glyph fonts, each word drawn from a glyph code, placed by a layout table.

Bundled database `assets/flutter_assets/assets/mainDataFile.zip` →
`databases/The_Holy_Quran.db` (14 MB). Relevant tables:

| Table | What it is |
| --- | --- |
| `TB_Mushaf` | 4 mushafs: (1) Madinah 1422H Hafs, (2) Madinah 1439H Hafs, (3) Madinah 1405H Hafs, (4) **Madinah 1428H Warsh**, with KFGQPC's descriptions |
| `TB_Glyph(mushaf_id, glyph_code, glyph_type_id, glyph_type_meta, word_id, sura_number, ayah_number, page_number, line_number, order)` | **word-level page layout**: every glyph's page, line and order |
| `TB_WarshUthmaniText(SuraID, AyahID, Uthmani)` | Warsh Unicode text (empty in the bundle; downloaded) |
| `TB_Warsh_Hafs_Map(word_id_first, word_id_last, sura_number, ayah_number, hafs_ayah_first, hafs_ayah_last)` | maps each Warsh ayah to the Hafs ayah range it covers (empty in the bundle; downloaded) |

Bundled `TB_Glyph` rows cover **only mushaf 2 (Hafs 1439H)**: 83,895 glyphs,
pages 1-604, 15 lines. Glyph types: 1 = word (77,433), 2 = ayah end (6,236),
6 = surah header (114), 8 = basmalah (112).

**Warsh is font-based and line-exact, not images and not flowing text.** The
compiled code references a mushaf constant `MUSHAF_QFC_WARSH`, per-page fonts
named `QCF4_Warsh_<page>` and a basmalah font `QCF4_Warsh_QBSML.woff`. The Warsh
glyph rows, text and fonts are not in the APK: they are fetched on demand from
Wahy's own server (`/wahyapp/api/downloadMushafData/`, host wahy.net / an IP
address). Hafs page fonts (`QCF4_tajweed_001`…`604`, colour COLR fonts) and
basmalah fonts (`QCF2BSML`, `QCF4_FOR_1422_BSML`, `QCF4_BSML`) are bundled.

Images in the APK for Warsh are only decorative: `page_frame_warsh.png`,
`ayah_frame_warsh.png`, `surah_frame_warsh.webp`.

## Licences and credits

- Bundled QCF4 fonts' `name` table: copyright **"King Fahad Complex, All
  rights reserved."**, designer "King Fahad Complex", version 1.000 (June 2025).
- The in-app credits list: Qurancomplex.gov.sa (King Fahd Complex), Quran.com,
  QuranWBW.com, QuranEnc.com, Quran-tafsir.net, mobdii.com, quran-android,
  mokhtasr.net, Tanzil.com.
- No licence file for the Quran data or fonts was found in the APK (only the
  usual open-source package licences of the Flutter libraries).

## What we learn

1. **An exact Warsh layout exists**: KFGQPC has a QCF4 Warsh glyph font set
   (per page) with word-level page/line/order data for the Madinah Warsh 1428H
   mushaf (604 pages, 15 lines). This is what makes Wahy's Warsh pages match
   print, and it is exactly what our approximate line breaker is missing.
2. It is **not public**: it is not on static.qurancdn.com, QUL or the KFGQPC
   developer page (offline); Wahy serves it from its own server.
3. Wahy's schema is the same shape as ours (`words(page, line, position, …,
   glyph_code)`), so if we obtain the KFGQPC Warsh QCF4 data our renderer can
   use it with no structural change (per-page fonts like Hafs, no HarfBuzz
   step, exact lines).
4. `TB_Warsh_Hafs_Map` is a good idea to copy *conceptually*: a Warsh→Hafs
   ayah-range map lets Warsh readers use Hafs-numbered translations, tafsir and
   audio timings. We can build our own from the public ayah texts.

## What we may reuse vs what needs permission

- **May reuse:** the ideas (data model, Warsh→Hafs mapping, decorative frames
  drawn by us). Nothing from the APK itself.
- **Must not reuse:** Wahy's database, fonts, images or downloaded data. They
  are KFGQPC's "all rights reserved" material redistributed by Wahy, plus
  Wahy's own work.
- **Needs permission (KFGQPC):** the QCF4 Warsh per-page fonts and word-level
  layout (and QCF4 Hafs if we want the 1439H/colour tajweed fonts). Ask
  KFGQPC (info@qurancomplex.gov.sa) for the "QCF4 Warsh" data under a licence
  for a free app. Optionally ask Wahy's developer (wahy.net) how they obtained
  it.
