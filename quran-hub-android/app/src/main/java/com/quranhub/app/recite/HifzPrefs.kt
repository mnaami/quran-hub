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

/** How sure the checker must be before a mistake counts (Test me and Recite and check). */
enum class Strictness {
    /** A mistake is confirmed as soon as the checker is sure of it. */
    Strict,
    /** The checker also waits for the next word, so a word corrected at once or misheard is not counted. */
    Relaxed,
}

/** Settings › Hifz: Test me preferences, and the explainer shown before the first Test me. */
class HifzPrefs private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("hifz", Context.MODE_PRIVATE)

    var revealStyle by mutableStateOf(runCatching { RevealStyle.valueOf(prefs.getString("reveal", "") ?: "") }.getOrDefault(RevealStyle.Bars))
        private set
    var strictness by mutableStateOf(runCatching { Strictness.valueOf(prefs.getString("strictness", "") ?: "") }.getOrDefault(Strictness.Strict))
        private set
    /** The practice sheet's last choice: Test me (true) or Recite and check. */
    var lastTestMe by mutableStateOf(prefs.getBoolean("lastTestMe", true))
        private set
    var explained: Boolean
        get() = prefs.getBoolean("explained", false)
        set(value) = prefs.edit { putBoolean("explained", value) }

    fun chooseRevealStyle(style: RevealStyle) { revealStyle = style; prefs.edit { putString("reveal", style.name) } }
    fun chooseStrictness(value: Strictness) { strictness = value; prefs.edit { putString("strictness", value.name) } }
    fun rememberMode(testMe: Boolean) { lastTestMe = testMe; prefs.edit { putBoolean("lastTestMe", testMe) } }

    companion object {
        @Volatile private var instance: HifzPrefs? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: HifzPrefs(context.applicationContext).also { instance = it }
        }
    }
}
