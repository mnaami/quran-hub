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

The app bundles only a small offline sample (Hafs and Warsh pages 1-3, plus the
surah and juz index). Everything else comes as **downloadable resource packs**
(Settings › Downloads, and a prompt on first launch). For development, build
the packs and run the local server (see `quran-hub-server/README.md`):

```sh
cd ../quran-hub-data && /usr/bin/python3 scripts/build_packs.py
cd ../quran-hub-server && /usr/bin/python3 dev_server.py     # http://127.0.0.1:8080
```

The simulator reaches it at `http://localhost:8080/manifest.json` (the debug
default; change it in Settings › Downloads). Downloads use a background
URLSession, resume after interruption, are verified with SHA-256 and unpacked
into Application Support. This data is for development only and must not ship;
see `QuranHub/Resources/DevPack/README.md`.

## Structure

```
QuranHub/
  App/         App entry point, tab navigation, Router (shared navigation state)
  Core/        Models, AppSettings, LayoutStore (SQLite, Hafs and Warsh), PageFontLoader
    Packs/     PackManager (downloads), PackStorage (install, sha256), ZipArchive
  Features/
    Reader/    Full-screen mushaf reader (right-to-left paging) and page view
    Index/     Surah / juz index with search (Hafs)
    Settings/  Riwayah, display mode, theme, numbers, progress style
    Downloads/ Settings › Downloads and the first-launch prompt
  Resources/   Assets, String Catalog (en, ar), DevPack (dev-only layout data and fonts)
QuranHubTests/ Unit tests
```

## Status

Hafs text mode renders pages from the dev pack (QPC V2 per-page fonts).
Image mode and Warsh are still placeholders. The dev pack is not licensed
for release.

## Manifest URL for release

The pack manifest URL is set in one place: the `QURANHUB_MANIFEST_URL` build setting in
`project.yml` (read through the `QHManifestURL` Info.plist key). The default is the local dev
server. **A release build needs an HTTPS/CDN host**: phones on the road can't reach localhost,
and App Transport Security only allows plain http on the local network.
