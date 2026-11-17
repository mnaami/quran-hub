# quran-hub-data

> **DEV / PROTOTYPE ONLY. Do not ship anything this produces.**
>
> The layout data and fonts come from Quran Foundation (Quran.com API and
> `static.qurancdn.com`). Their terms do not allow shipping prepackaged
> databases or fonts in an app without a signed license. The Quran text must
> not be modified in any way. Production resource packs need written
> permission from Quran Foundation (or another licensed source).

## Hafs page layout (QPC V2)

```bash
python3 scripts/build_hafs_layout.py               # pages 1-3 (default)
python3 scripts/build_hafs_layout.py --pages 1-604 # all pages
python3 -m unittest discover -s tests              # sanity checks
```

No third-party dependencies (Python 3.9+ standard library only).

Sources:

- Words: `https://api.quran.com/api/v4/verses/by_page/{page}?words=true&word_fields=code_v2,page_number,line_number,text_uthmani&per_page=all`
- Surah names: `https://api.quran.com/api/v4/chapters`
- Fonts: `https://static.qurancdn.com/fonts/quran/hafs/v2/ttf/p{page}.ttf`

Output (`out/`, git-ignored):

- `hafs_layout.db`
  - `pages(page)`
  - `words(page, line, position, surah, ayah, word_index, glyph_code, char_type, text_uthmani)`:
    `position` is the order on the line, `word_index` the word's position in its ayah,
    `glyph_code` is QPC V2 `code_v2` and must be drawn with font `p{page}`,
    `char_type` is `word` or `end` (ayah-number marker).
  - `surahs(surah, name_arabic, name_simple, bismillah_pre)`: used to draw surah headers.
- `fonts/p{page}.ttf`

Lines that have no words (surah headers and basmalah lines) are not in `words`.
The reader fills them in from where the next surah starts.

Note: with the python.org build of Python on macOS, HTTPS fails with
`CERTIFICATE_VERIFY_FAILED` until you run its "Install Certificates.command".
The system `/usr/bin/python3` works out of the box.
