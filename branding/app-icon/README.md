# App icon

Open mushaf with القرآن الكريم inside the pages in Thuluth (one word per page, gold on green; dark: green on cream).

- The lettering is pieced together from letter outlines of the surah-name font `sura_names.ttf` (Quran.com) used in the index:
  القرآن = ال+ق from القدر, ـران from آل عمران, hand-drawn madda; الكريم = ال+ك from الكوثر, ـر from آل عمران, يم from مريم.
  Outlines are stored in `thuluth_words.json`, so no font ships with the app. Confirm the font's licence before release.
- `ios-icon-light.svg`, `ios-icon-dark.svg`: 1024 full-bleed sources for the iOS AppIcon.
- `android-icon-full.svg`: Play Store source; the book is smaller so it stays inside the adaptive-icon 66dp safe zone.
- `android-adaptive-foreground/background/monochrome.svg`: the adaptive-icon layers (monochrome = solid book with the lettering cut out).
- Regenerate: `python3 gen_lettering.py && python3 build_final.py` (needs svgpathtools, cairosvg, Pillow; the paths in build_final.py point at the project folder).
