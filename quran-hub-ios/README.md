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

## Structure

```
QuranHub/
  App/         App entry point and tab navigation
  Core/        Models (Riwayah, MushafMode, AyahRef) and AppSettings
  Features/
    Reader/    Full-screen mushaf reader (right-to-left paging) and page view
    Index/     Surah / juz index (placeholder)
    Settings/  Riwayah, display mode, theme
  Resources/   Assets and String Catalog (en, ar)
QuranHubTests/ Unit tests
```

## Status

Skeleton only: mushaf pages are placeholders until the resource packs
(page layout DB, fonts, images) exist.
