package com.quranhub.app.recite

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/** How hidden words look in Test me. */
enum class RevealStyle {
    /** A soft rounded bar the width of each word. */
    Bars,
    /** Nothing at all: only the ayah markers show where the words are. */
    Blank,
}

/** Settings › Hifz: Test me preferences, and the explainer shown before the first Test me. */
class HifzPrefs private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("hifz", Context.MODE_PRIVATE)

    var revealStyle by mutableStateOf(runCatching { RevealStyle.valueOf(prefs.getString("reveal", "") ?: "") }.getOrDefault(RevealStyle.Bars))
        private set
    /** The practice sheet's last choice: Test me (true) or Recite and check. */
    var lastTestMe by mutableStateOf(prefs.getBoolean("lastTestMe", true))
        private set
    var explained: Boolean
        get() = prefs.getBoolean("explained", false)
        set(value) = prefs.edit { putBoolean("explained", value) }

    fun chooseRevealStyle(style: RevealStyle) { revealStyle = style; prefs.edit { putString("reveal", style.name) } }
    fun rememberMode(testMe: Boolean) { lastTestMe = testMe; prefs.edit { putBoolean("lastTestMe", testMe) } }

    companion object {
        @Volatile private var instance: HifzPrefs? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: HifzPrefs(context.applicationContext).also { instance = it }
        }
    }
}
