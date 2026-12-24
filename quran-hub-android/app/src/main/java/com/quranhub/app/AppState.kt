package com.quranhub.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.quranhub.app.data.AyahRef
import com.quranhub.app.data.DigitStyle
import com.quranhub.app.data.Mushaf
import com.quranhub.app.data.Riwayah

enum class Tab { Read, Index, Bookmarks, Settings }

/** App appearance: drives the chrome, sheets and lists. */
enum class ThemeChoice { System, Light, Dark }

/** Colours of the mushaf page. Automatic: Sepia in light mode, Night in dark mode. */
enum class PageTheme { Automatic, White, Sepia, Night, Black;
    fun resolved(dark: Boolean) = if (this == Automatic) (if (dark) Night else Sepia) else this
}

/** How the reader chrome shows and scrubs the page position. */
enum class ProgressStyle { Books, MushafMap, Filmstrip }

/** A request to jump the reader to a page, optionally flashing an ayah. */
data class PageRequest(val page: Int, val highlight: AyahRef?, val id: Int)

/** App-wide UI state, persisted in SharedPreferences. Mirrors iOS AppSettings + Router. */
class AppState(context: Context) {
    private val prefs = context.getSharedPreferences("quranhub", Context.MODE_PRIVATE)

    var tab by mutableStateOf(Tab.Read)
    /** A Settings topic to open next (e.g. "recite" from the reader). */
    var settingsTopic by mutableStateOf<String?>(null)

    /** The search screen is shown (from the index or the reader chrome). */
    var showsSearch by mutableStateOf(false)

    /** Reader chrome (top bar, page progress, tab bar) visible. */
    var readerChrome by mutableStateOf(false)

    // Before page themes, "Sepia" was an app theme: keep it as a light app with sepia pages.
    private val oldSepia = prefs.getString(KEY_THEME, null) == "Sepia"
    var theme by mutableStateOf(if (oldSepia) ThemeChoice.Light else enumPref(KEY_THEME, ThemeChoice.System))
        private set
    /** The mushaf being read (Settings › Mushaf). */
    var mushaf by mutableStateOf(enumPref(KEY_MUSHAF, Mushaf.Hafs))
        private set
    val riwayah: Riwayah get() = mushaf.riwayah
    var progressStyle by mutableStateOf(enumPref(KEY_PROGRESS, ProgressStyle.Books))
        private set
    var digitStyle by mutableStateOf(enumPref(KEY_DIGITS, DigitStyle.Automatic))
        private set
    /** Debug/screenshot only: show the scrub preview as if dragging to this page. */
    var debugScrubPreview by mutableStateOf<Int?>(null)
    /** Keep the app in portrait (default off). */
    var lockPortrait by mutableStateOf(prefs.getBoolean(KEY_LOCK_PORTRAIT, false))
        private set
    fun updateLockPortrait(value: Boolean) {
        lockPortrait = value
        prefs.edit().putBoolean(KEY_LOCK_PORTRAIT, value).apply()
    }
    /** Keep the screen on while the reader is shown (default on). */
    var keepScreenOn by mutableStateOf(prefs.getBoolean(KEY_KEEP_SCREEN_ON, true))
        private set
    fun updateKeepScreenOn(value: Boolean) {
        keepScreenOn = value
        prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, value).apply()
    }
    /** Turning the page while reciting restarts from the new page (default on). */
    var audioFollowsSwipes by mutableStateOf(prefs.getBoolean(KEY_FOLLOW_SWIPES, true))
        private set
    fun updateAudioFollowsSwipes(value: Boolean) {
        audioFollowsSwipes = value
        prefs.edit().putBoolean(KEY_FOLLOW_SWIPES, value).apply()
    }

    /** Pages turn up and down (swipe up for the next page) instead of sideways. */
    var verticalPages by mutableStateOf(prefs.getBoolean(KEY_VERTICAL_PAGES, false))
        private set
    fun updateVerticalPages(value: Boolean) {
        verticalPages = value
        prefs.edit().putBoolean(KEY_VERTICAL_PAGES, value).apply()
    }
    /** Auto-scroll reading speed, mushaf lines a minute. */
    var autoScrollSpeed by mutableIntStateOf(
        prefs.getInt(KEY_AUTO_SCROLL_SPEED, com.quranhub.app.ui.reader.AutoScroll.DEFAULT_SPEED)
            .coerceIn(com.quranhub.app.ui.reader.AutoScroll.MIN_SPEED, com.quranhub.app.ui.reader.AutoScroll.MAX_SPEED)
    )
        private set
    fun updateAutoScrollSpeed(value: Int) {
        autoScrollSpeed = value
        prefs.edit().putInt(KEY_AUTO_SCROLL_SPEED, value).apply()
    }
    /** The reader is in auto-scroll mode (not remembered across launches). */
    var autoScrolling by mutableStateOf(false)

    /** The first-launch download prompt was shown (answered or postponed). */
    var didShowWelcome: Boolean
        get() = prefs.getBoolean(KEY_WELCOME, false)
        set(value) = prefs.edit().putBoolean(KEY_WELCOME, value).apply()

    var pageRequest by mutableStateOf<PageRequest?>(null)
        private set
    private var nextRequestId by mutableIntStateOf(0)

    fun lastPage(mushaf: Mushaf): Int =
        prefs.getInt("$KEY_LAST_PAGE.${mushaf.name}", 1).coerceIn(1, mushaf.pageCount)

    fun pageShown(mushaf: Mushaf, page: Int) {
        prefs.edit().putInt("$KEY_LAST_PAGE.${mushaf.name}", page).apply()
    }

    fun updateTheme(choice: ThemeChoice) { theme = choice; save(KEY_THEME, choice.name) }
    var pageTheme by mutableStateOf(
        prefs.getString(KEY_PAGE_THEME, null)?.let { n -> PageTheme.entries.firstOrNull { it.name == n } }
            ?: if (oldSepia) PageTheme.Sepia else PageTheme.Automatic
    )
        private set
    fun updatePageTheme(choice: PageTheme) { pageTheme = choice; save(KEY_PAGE_THEME, choice.name) }
    fun updateMushaf(choice: Mushaf) {
        // The text and image forms of one mushaf have the same pages: stay where the reader is.
        if (choice != mushaf && choice.isMuhammadi && mushaf.isMuhammadi) pageShown(choice, lastPage(mushaf))
        mushaf = choice
        save(KEY_MUSHAF, choice.name)
    }
    fun updateProgressStyle(choice: ProgressStyle) { progressStyle = choice; save(KEY_PROGRESS, choice.name) }
    /** Settings › Appearance › Surah headers. */
    var surahBand by mutableStateOf(enumPref(KEY_SURAH_BAND, com.quranhub.app.ui.reader.SurahBandStyle.Stars))
        private set
    fun updateSurahBand(choice: com.quranhub.app.ui.reader.SurahBandStyle) { surahBand = choice; save(KEY_SURAH_BAND, choice.name) }
    /** Settings › Reading › Ayah long-press: Card (default), Study or Lift. */
    var ayahSheetStyle by mutableStateOf(enumPref(KEY_AYAH_SHEET, com.quranhub.app.ui.reader.AyahSheetStyle.Card))
        private set
    fun updateAyahSheetStyle(choice: com.quranhub.app.ui.reader.AyahSheetStyle) { ayahSheetStyle = choice; save(KEY_AYAH_SHEET, choice.name) }
    fun updateDigitStyle(choice: DigitStyle) { digitStyle = choice; save(KEY_DIGITS, choice.name) }

    /** Switch to the reader and show [page], optionally flashing [highlight]. */
    fun openPage(page: Int, highlight: AyahRef? = null, mushaf: Mushaf = this.mushaf) {
        if (mushaf != this.mushaf) updateMushaf(mushaf)
        nextRequestId++
        pageRequest = PageRequest(page.coerceIn(1, mushaf.pageCount), highlight, nextRequestId)
        tab = Tab.Read
    }

    private fun save(key: String, value: String) = prefs.edit().putString(key, value).apply()

    private inline fun <reified E : Enum<E>> enumPref(key: String, default: E): E =
        runCatching { enumValueOf<E>(prefs.getString(key, null) ?: "") }.getOrDefault(default)

    private companion object {
        const val KEY_THEME = "settings.theme"
        const val KEY_PAGE_THEME = "settings.pageTheme"
        /** Named before editions; holds a [Mushaf] name. */
        const val KEY_MUSHAF = "settings.riwayah"
        const val KEY_PROGRESS = "settings.progressStyle"
        const val KEY_FOLLOW_SWIPES = "audio.followsSwipes"
        const val KEY_KEEP_SCREEN_ON = "reading.keepScreenOn"
        const val KEY_LOCK_PORTRAIT = "reading.lockPortrait"
        const val KEY_DIGITS = "settings.digitStyle"
        const val KEY_WELCOME = "packs.didShowWelcome"
        const val KEY_LAST_PAGE = "reading.lastPage"
        const val KEY_AUTO_SCROLL_SPEED = "reading.autoScrollSpeed"
        const val KEY_VERTICAL_PAGES = "reading.verticalPages"
        const val KEY_SURAH_BAND = "settings.surahBand"
        const val KEY_AYAH_SHEET = "reading.ayahSheet"
    }
}
