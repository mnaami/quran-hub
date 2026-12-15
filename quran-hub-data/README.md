# quran-hub-data

> **DEV / PROTOTYPE ONLY. Do not ship anything this produces.**
>
> The layout data and fonts come from Quran Foundation (Quran.com API and
> `static.qurancdn.com`). Their terms do not allow shipping prepackaged
> databases or fonts in an app without a signed license. The Quran text must
> not be modified in any way. Production resource packs need written
> permission from Quran Foundation (or another licensed source).

## Hafs page layout (QPC V2, dev comparison only)

```bash
/usr/bin/python3 scripts/build_hafs_layout.py               # pages 1-3 (default)
/usr/bin/python3 scripts/build_hafs_layout.py --pages 1-604 # all pages
/usr/bin/python3 -m unittest discover -s tests              # sanity checks
scripts/install_devpack.sh                                  # copy into the iOS app
```

No third-party dependencies (Python 3.9+ standard library only).

The script waits `--delay` seconds (default 0.3) after each request and retries
failures with backoff. API responses are cached in `out/cache/` and fonts are
kept in `out/fonts/`, so re-running after an interruption resumes where it
stopped and only rebuilds the DB (a few seconds).

Sources:

- Words: `https://api.quran.com/api/v4/verses/by_page/{page}?words=true&word_fields=code_v2,page_number,line_number,text_uthmani&per_page=all`
- Surahs: `https://api.quran.com/api/v4/chapters`
- Fonts: `https://static.qurancdn.com/fonts/quran/hafs/v2/ttf/p{page}.ttf`
- Surah-name font: `https://static.qurancdn.com/fonts/quran/surah-names/v2/sura_names.ttf`
  (write the surah number as `%03d`, e.g. `002`; a ligature draws "سورة البقرة").
  No QPC V2 basmalah or surah-header-frame font is published on the CDN (Quran.com
  draws its basmalah from an SVG), so the app draws the basmalah with the al-Fatiha
  1:1 glyphs from `p1.ttf` and draws the header frame itself.

Output (`out/`, git-ignored):

- `hafs_layout.db`
  - `pages(page)`
  - `words(page, line, position, surah, ayah, word_index, glyph_code, char_type, text_uthmani)`:
    `position` is the order on the line, `word_index` the word's position in its ayah,
    `glyph_code` is QPC V2 `code_v2` and must be drawn with font `p{page}`,
    `char_type` is `word` or `end` (ayah-number marker).
    An ayah that runs over two pages has each word only on the page it is printed on.
  - `surahs(number, name_arabic, name_simple, translated_name_en, revelation_place,
    verses_count, bismillah_pre, start_page)`; `start_page` is NULL if that page was not built.
  - `juz(number, start_page, start_surah, start_ayah)`; only juz whose start could be
    confirmed from the pages built.
  - `rub(number, start_page, start_surah, start_ayah)`: the 240 quarter-hizb starts
    (hizb = (number - 1) / 4 + 1), same rule.
- `fonts/p{page}.ttf`, `fonts/sura_names.ttf`
- `cache/` raw API responses

Lines that have no words (surah headers and basmalah lines) are not in `words`.
The reader fills them in from where the next surah starts.

## Hafs and Warsh layouts (KFGQPC official files) — what ships

Both riwayat are built from KFGQPC's Mushaf Publisher 3.16, which holds the
word-by-word layout of each (tables Hafs_Word / Warsh_Word) and their QCF4 page
fonts. Hafs: 604 pages, 6236 ayat, fonts QCF4_Hafs_01_W..47_W; juz and quarter
starts match the QPC build exactly. KFGQPC's permission covers both (Hafs
confirmed by Mohammed 2026-12-15). The QPC Hafs build below stays for comparison
only and must not be published.

```bash
python3 scripts/build_warsh_layout.py --publisher ~/Downloads/Mushaf-Publisher-3.16.zip --riwayah hafs
python3 scripts/build_warsh_layout.py --publisher ~/Downloads/Mushaf-Publisher-3.16.zip --riwayah warsh
```

## Warsh layout (KFGQPC official files)

Download KFGQPC's Mushaf Publisher 3.16 from
https://qurancomplex.gov.sa/mushaf-computer-publishing (Mushaf-Publisher-3.16.zip), then:

```bash
brew install mdbtools && python3 -m pip install olefile
python3 scripts/build_warsh_layout.py --publisher ~/Downloads/Mushaf-Publisher-3.16.zip
/usr/bin/python3 scripts/build_search.py && /usr/bin/python3 scripts/make_samples.py
```

`out/warsh_layout.db` has the same tables as `hafs_layout.db` (glyphs are
QCF4 codes) plus `page_fonts(page, font_file)` and `line_glyphs(page, line,
kind, surah, font_file, glyph_code)` for surah names and basmalahs; fonts go to
`out/fonts/QCF4_*.ttf`, unmodified. 6214 ayat (Madani count), 604 pages.
Used with KFGQPC's permission (2026-11-19), with the credit shown in the apps;
see `docs/warsh-sources.md`.

## Resource packs (what the apps download)

```bash
/usr/bin/python3 scripts/build_packs.py          # -> ../quran-hub-server/public (manifest.json + packs/*.zip)
/usr/bin/python3 -m unittest tests.test_packs
```

Packs: `core`, `hafs-layout`, `hafs-fonts-01`…`30` (one per juz),
`warsh-layout` and `warsh-fonts-02`…`50` (one per QCF4 font), about 202 MB zipped. See `../quran-hub-server/README.md`.

## Installing into the iOS app (old bundled flow)

`scripts/install_devpack.sh` copies `out/hafs_layout.db` and `out/fonts/*.ttf` into
`quran-hub-ios/QuranHub/Resources/DevPack/`. Run `xcodegen generate` in
`quran-hub-ios` afterwards so Xcode picks up the fonts. The full pack is
git-ignored: only a small sample is committed (`hafs_layout_sample.db` with
pages 1-3 plus the full surah and juz tables, fonts p1-p3 and `sura_names.ttf`), and the app
shows its placeholder for any page that has no data. To rebuild the sample from
a full build:

```bash
cp out/hafs_layout.db /tmp/sample.db
sqlite3 /tmp/sample.db "DELETE FROM words WHERE page > 3; DELETE FROM pages WHERE page > 3; VACUUM;"
cp /tmp/sample.db ../quran-hub-ios/QuranHub/Resources/DevPack/hafs_layout_sample.db
```

Note: with the python.org build of Python on macOS, HTTPS fails with
`CERTIFICATE_VERIFY_FAILED` until you run its "Install Certificates.command".
The system `/usr/bin/python3` works out of the box.
