# quran-hub-android

Android app for Quran Hub: Kotlin, Jetpack Compose, Material 3, at parity with
iOS: a right-to-left mushaf pager over 604 pages in Hafs and Warsh text mode,
long-press ayah actions (copy, share, bookmark), bookmarks, surah/juz index,
three page progress styles (Books, Mushaf map, Filmstrip), Arabic and English.

Warsh words are pre-shaped by HarfBuzz in the data pipeline and drawn by glyph
id with the unmodified KFGQPC font (`Canvas.drawGlyphs`, API 31+); older
Android versions lay out the text with the system shaper.

- minSdk 26, targetSdk / compileSdk 37 (needs the "Android SDK Platform 37.2"
  package: `sdkmanager "platforms;android-37.2"`)
- AGP 9.5.1, Kotlin 2.4.21, Compose BOM 2026.09.00 (`gradle/libs.versions.toml`)
- Gradle wrapper 9.7.1; the daemon runs on JDK 21 (`gradle/gradle-daemon-jvm.properties`)

## Build, test, run

```sh
cd quran-hub-android
./gradlew assembleDebug testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.verathic.quranhub.app/com.quranhub.app.MainActivity
```

Xiaomi / POCO phones also need **Developer options › Install via USB** turned
on, and the install confirmed on the phone.

## Mushaf data (dev only)

The APK bundles only the pages 1-3 samples (about 21 MB in total). The rest
is downloaded as **resource packs** (Settings › Downloads, and a prompt on
first launch) with WorkManager: at most 3 at a time, resumable (HTTP Range,
guarded by the ETag), verified with SHA-256, unpacked into `files/packs`.

For development, build the packs and run the local server
(`quran-hub-server/README.md`), then forward the port to the device:

```sh
cd ../quran-hub-data && /usr/bin/python3 scripts/build_packs.py
cd ../quran-hub-server && /usr/bin/python3 dev_server.py     # 127.0.0.1:8080
adb reverse tcp:8080 tcp:8080                                 # phone or emulator
```

The debug default manifest URL is `http://127.0.0.1:8080/manifest.json`
(editable in Settings › Downloads). This data must not ship; see
`app/src/main/assets/devpack/README.md`.

## Structure

```
app/src/main/java/com/quranhub/app/
  MainActivity.kt   tabs (NavigationBar)
  AppState.kt       tab, theme, last page, page requests (SharedPreferences)
  data/packs/       PackManager (WorkManager), PackDownloadWorker (resume), PackStorage (sha256, unzip)
  data/             MushafStore: LayoutStore (Hafs) and WarshStore; PageGeometry (layout,
                    hit testing, highlights); PageProgress; BookmarkStore; DevPack (assets, fonts)
  ui/reader/        ReaderScreen (HorizontalPager, chrome, ayah sheet), MushafPage (Canvas
                    drawing), PageProgressBar (styles A/B/C)
  ui/index/         surah / juz index + search
  ui/bookmarks/     bookmarks (swipe to delete, tap to open with flash)
  ui/downloads/     Settings › Downloads, first-launch sheet, missing-page view
  ui/settings/      riwayah, theme, numbers, page progress style, app language
app/src/test/       unit tests on the committed samples (SQLite JDBC): layout, geometry,
                    progress, bookmarks, Warsh
```

## Manifest URL for release

The pack manifest URL is set in one place: the `quranHubManifestUrl` Gradle property
(`./gradlew assembleRelease -PquranHubManifestUrl=https://cdn.example.com/manifest.json`).
The default is the local dev server. **A release build needs an HTTPS/CDN host**: phones on
the road can't reach localhost, and cleartext is only allowed for 127.0.0.1 and localhost.
