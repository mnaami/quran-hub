# Quran Hub app icon

Open mushaf with القرآن الكريم in Naskh (Amiri Bold, SIL Open Font License; the text is converted to outlines, so no font ships with the app).

- `ios-icon-light.svg`, `ios-icon-dark.svg`: 1024×1024 full-bleed sources for the iOS AppIcon (light and dark appearance).
- `android-icon-full.svg`: Android/Play Store source. The book is smaller than on iOS so it stays inside the adaptive-icon 66dp safe zone.
- `android-adaptive-foreground.svg`, `android-adaptive-background.svg`: the two adaptive-icon layers. The monochrome (themed) layer is the foreground with every fill set to black.
- `gen_b2.py`, `arabic.py`: generator (HarfBuzz shaping to SVG paths). Needs `uharfbuzz` and `fonttools`, plus Amiri-Bold.ttf from Google Fonts.
