# quran-hub-ios

iOS app for Quran Hub: a free, offline-first mushaf reader for Hafs and Warsh.

- UI: SwiftUI (UIKit / Core Text where needed for mushaf rendering), iOS 17+
- Shared logic: Kotlin Multiplatform core (later, consumed as an XCFramework)
- Languages: Arabic and English (String Catalog in `QuranHub/Resources/Localizable.xcstrings`)
- Audio: deferred to v1

Design doc: https://claude.ai/artifact/8ZfTwUDTRvqBf7qHPubGsZ

## Getting started

The Xcode project is generated from `project.yml` with [XcodeGen](https://github.com/yonaskolb/XcodeGen), so the `.xcodeproj` is not committed.

```sh
brew install xcodegen
cd quran-hub-ios
xcodegen generate
open QuranHub.xcodeproj
```

Then pick an iPhone simulator and run (Cmd+R). Run tests with Cmd+U.

### Mushaf data (dev only)

Out of the box the app has a small committed sample (Hafs pages 1-3, plus the
surah and juz index). Other pages show a placeholder. To get all 604 pages,
build and install the full dev pack (about 205 MB: 200 MB of fonts plus a
5.6 MB database; git-ignored):

```sh
cd ../quran-hub-data
/usr/bin/python3 scripts/build_hafs_layout.py --pages 1-604
scripts/install_devpack.sh
cd ../quran-hub-ios && xcodegen generate
```

This data is for development only and must not ship; see `QuranHub/Resources/DevPack/README.md`.

## Structure

```
QuranHub/
  App/         App entry point, tab navigation, Router (shared navigation state)
  Core/        Models, AppSettings, LayoutStore (SQLite page layout), PageFontLoader
  Features/
    Reader/    Full-screen mushaf reader (right-to-left paging) and page view
    Index/     Surah / juz index with search (Hafs)
    Settings/  Riwayah, display mode, theme
  Resources/   Assets, String Catalog (en, ar), DevPack (dev-only layout data and fonts)
QuranHubTests/ Unit tests
```

## Status

Hafs text mode renders pages from the dev pack (QPC V2 per-page fonts).
Image mode and Warsh are still placeholders. The dev pack is not licensed
for release.
