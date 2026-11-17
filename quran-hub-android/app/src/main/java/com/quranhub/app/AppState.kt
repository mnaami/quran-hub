package com.quranhub.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.quranhub.app.data.LayoutStore

enum class Tab { Read, Index, Bookmarks, Settings }

enum class ThemeChoice { System, Light, Sepia, Dark }

/** App-wide UI state, persisted in SharedPreferences. Mirrors iOS AppSettings + Router. */
class AppState(context: Context) {
    private val prefs = context.getSharedPreferences("quranhub", Context.MODE_PRIVATE)

    var tab by mutableStateOf(Tab.Read)

    var theme by mutableStateOf(
        runCatching { ThemeChoice.valueOf(prefs.getString(KEY_THEME, null) ?: "") }.getOrDefault(ThemeChoice.System),
    )
        private set

    /** Last page read (Hafs). */
    var lastPage by mutableIntStateOf(prefs.getInt(KEY_LAST_PAGE, 1).coerceIn(1, LayoutStore.PAGE_COUNT))
        private set

    /** A request from another tab to jump the reader; [requestId] makes repeats distinct. */
    var requestedPage by mutableIntStateOf(0)
        private set
    var requestId by mutableIntStateOf(0)
        private set

    fun updateTheme(choice: ThemeChoice) {
        theme = choice
        prefs.edit().putString(KEY_THEME, choice.name).apply()
    }

    fun pageShown(page: Int) {
        if (page == lastPage) return
        lastPage = page
        prefs.edit().putInt(KEY_LAST_PAGE, page).apply()
    }

    fun openPage(page: Int) {
        requestedPage = page.coerceIn(1, LayoutStore.PAGE_COUNT)
        requestId++
        tab = Tab.Read
    }

    private companion object {
        const val KEY_THEME = "settings.theme"
        const val KEY_LAST_PAGE = "reading.lastPage.hafs"
    }
}
