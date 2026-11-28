package com.quranhub.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import com.quranhub.app.data.Digits
import com.quranhub.app.data.SurahInfo

/** The number in the digits chosen in Settings › Numbers (via the app-wide locale). */
@Composable
@ReadOnlyComposable
fun Int.localized(): String = Digits.format(this, LocalConfiguration.current.locales[0])

/** True when the app UI is in Arabic. */
@Composable
@ReadOnlyComposable
fun isArabicUi(): Boolean = LocalConfiguration.current.locales[0].language == "ar"

/** The surah's name in the UI language: Arabic in the Arabic UI, the transliteration otherwise. */
@Composable
@ReadOnlyComposable
fun SurahInfo.displayName(): String = if (isArabicUi()) nameArabic else nameSimple

/**
 * A download size in one unit everywhere: MB (one decimal under 10 MB, "0.9 MB"), GB from 1000 MB.
 * Android's short formatter mixed "895 kB" with "0.92 MB" in the same list.
 */
fun fileSize(context: android.content.Context, bytes: Long): String {
    val locale = context.resources.configuration.locales[0]
    val mb = bytes / 1_000_000.0
    val number = java.text.NumberFormat.getNumberInstance(locale)
    return when {
        mb >= 1000 -> number.apply { maximumFractionDigits = 1 }.format(mb / 1000) + " " + gbLabel(locale)
        mb >= 10 -> number.apply { maximumFractionDigits = 0 }.format(mb) + " " + mbLabel(locale)
        else -> number.apply { minimumFractionDigits = 1; maximumFractionDigits = 1 }.format(maxOf(mb, 0.1)) + " " + mbLabel(locale)
    }
}

private fun mbLabel(locale: java.util.Locale) = if (locale.language == "ar") "م.ب" else "MB"
private fun gbLabel(locale: java.util.Locale) = if (locale.language == "ar") "غ.ب" else "GB"
