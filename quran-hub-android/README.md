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
adb shell am start -n com.quranhub.app/.MainActivity
```

Xiaomi / POCO phones also need **Developer options › Install via USB** turned
on, and the install confirmed on the phone.

## Mushaf data (dev only)

The committed samples have Hafs and Warsh pages 1-3 (plus all surahs and juz for the
index); other pages show a placeholder. For all 604 pages (about 205 MB, the
debug APK grows to about 170 MB):

```sh
cd ../quran-hub-data && /usr/bin/python3 scripts/build_hafs_layout.py --pages 1-604
cd ../quran-hub-android && scripts/install_devpack.sh
```

This data must not ship; see `app/src/main/assets/devpack/README.md`.

## Structure

```
app/src/main/java/com/quranhub/app/
  MainActivity.kt   tabs (NavigationBar)
  AppState.kt       tab, theme, last page, page requests (SharedPreferences)
  data/             MushafStore: LayoutStore (Hafs) and WarshStore; PageGeometry (layout,
                    hit testing, highlights); PageProgress; BookmarkStore; DevPack (assets, fonts)
  ui/reader/        ReaderScreen (HorizontalPager, chrome, ayah sheet), MushafPage (Canvas
                    drawing), PageProgressBar (styles A/B/C)
  ui/index/         surah / juz index + search
  ui/bookmarks/     bookmarks (swipe to delete, tap to open with flash)
  ui/settings/      riwayah, theme, page progress style, app language
app/src/test/       unit tests on the committed samples (SQLite JDBC): layout, geometry,
                    progress, bookmarks, Warsh
```
