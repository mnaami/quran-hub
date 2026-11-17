# Warsh sources (research, 2026-11-17)

Goal: text, font, page layout and page images for the **Warsh ʿan Nāfiʿ**
mushaf, and what we may do with each. Nothing below has a licence that allows
shipping it in an app. Treat everything as **dev / prototype only** until we
have written permission.

## Summary

| Need | Best source found | Status |
| --- | --- | --- |
| Warsh text, Madani count | KFGQPC Warsh Uthmanic data v10 (via GitHub mirror) | Works. 114 surahs, **6214 ayat**, 604 pages. No published licence. |
| Warsh font | KFGQPC Warsh Uthmanic font v10 (`warsh.10.ttf`) | Works with standard Unicode shaping (CoreText). No published licence. |
| Page layout | Same KFGQPC data: page + start/end **line per ayah** | Partial. Line breaks *inside* an ayah are not given. No word-level layout found anywhere. |
| Page images + ayah boxes | Not found | Only inside KFGQPC's own Warsh app. |

**Decision / permission needed:** written permission from KFGQPC
(info@qurancomplex.gov.sa, +966 14 861 5600) to use the Warsh font and text
in the app, ideally with their word-level page layout (or page images with
ayah coordinates). Without that, Warsh can only stay a dev prototype.

## (a) Warsh Unicode text

### KFGQPC Warsh Uthmanic data v10 (recommended)

- Mirror: https://github.com/thetruetruth/quran-data-kfgqpc (folder `warsh/`),
  served at https://cdn.jsdelivr.net/gh/thetruetruth/quran-data-kfgqpc@main/warsh/
- Original publisher: King Fahd Glorious Qur'an Printing Complex (KFGQPC).
  The mirror README cites https://qurancomplex.gov.sa/en/techquran/dev/ as the
  source; that page now returns **404**, and https://fonts.qurancomplex.gov.sa/
  redirects to the KFGQPC home page where every font / developer item is marked
  "قريباً" (coming soon).
- Version 0.10, dated 2021-08-05 (mirror `warsh/README.md`).
- Formats: CSV, HTML, JSON, SQL, XLSX, XML. We use `warshData_v10.json`.
- Columns: `id, jozz, page, sura_no, sura_name_en, sura_name_ar, aya_no,
  line_start, line_end, aya_text`. `page` is "N" or "N-M" when an ayah runs over
  a page break (4 ayat).
- Counts (checked by `tests/test_warsh_text.py`): **114 surahs, 6214 ayat**,
  pages 1-604, lines 1-15. The text uses KFGQPC's Warsh orthography (Maghribi
  dots: ف with a dot below, ق with one dot above; ۬ / ۪ marks for imāla etc.).
- Licence: **none published**. The mirror repo has no licence file. The KFGQPC
  site footer only says "جميع الحقوق محفوظة" (all rights reserved).

### fawazahmed0/quran-api `ara-quranwarsh`

- https://cdn.jsdelivr.net/gh/fawazahmed0/quran-api@1/editions/ara-quranwarsh.json
- Source given as qurancomplex.gov.sa, "Version 8".
- Not usable as-is: its notes say the verse numbering **"has been changed to
  Uthmanic version"**, i.e. re-numbered to the Hafs/Kufan count, and some
  tanween characters were replaced (U+0656→U+08F2, U+0657→U+08F0, U+065E→U+08F1).
  A Warsh reader needs the original Madani numbering.
- Licence: the repo is public domain (Unlicense) for the API, but that cannot
  grant rights over KFGQPC's text.

### Others checked

- alquran.cloud `/v1/edition?type=quran`: Hafs editions only (simple, uthmani,
  tajweed, etc.). **No Warsh.**
- Tanzil: Hafs only. **No Warsh.**

## (b) KFGQPC Warsh Uthmanic font

- `warsh/font/warsh.10.ttf` (250 KB) and `.woff2` in the same mirror.
- PostScript name: `KFGQPCWARSHUthmanicScript-Regul`, 1351 glyphs, standard
  Arabic Unicode cmap (U+0600-U+06FF, U+08F0-U+08F2, presentation forms).
- Rendering: shapes correctly with the system engine (CoreText on macOS/iOS):
  letter joining, harakat, Maghribi letter forms and the ayah-end ornament
  around the Arabic-Indic number all render. Not proof-read word by word
  against the printed mushaf.
- Licence: **none published** for this font. A 2009 KFGQPC font EULA exists
  (https://openhub.net/licenses/KFGQPC) that allows free use and
  redistribution but forbids modification. It is not confirmed to cover the
  Warsh font.

## (c) Warsh page layout

- KFGQPC data above gives, per ayah, its **page and start/end line**
  (15 lines per page, 604 pages, matching the KFGQPC Madinah Warsh mushaf).
  It does not say where a multi-line ayah breaks between lines, so exact line
  content can only be **approximated** (we balance words across the ayah's
  lines by measured width).
- QUL (https://qul.tarteel.ai/mushaf_layouts): 31 layouts listed, **all Hafs**.
  No Warsh layout.
- Quran.com / Quran Foundation API: Hafs only.
- No GitHub repository with word-level Warsh page layout was found.

## (d) Warsh page images with ayah coordinates

- **None found** publicly. KFGQPC's own app "Quran Warsh by KFGQPC"
  (App Store id1603047183, Google Play `sa.QuranComplex.QuranWarsh`) contains
  them, but they are not published for developers.

## What we built

- `scripts/build_warsh_text.py` → `out/warsh_text.db` (`surahs`, `ayahs`,
  `juz`) + `out/fonts/warsh.10.ttf`, from the KFGQPC v10 JSON, text unchanged.
- The iOS app renders Warsh pages from this with **approximate** line breaks.
  Surah headers use the Quran.com surah-name font and the basmalah uses the
  Hafs (QPC V2) basmalah glyphs, because the Warsh data has no basmalah text.
