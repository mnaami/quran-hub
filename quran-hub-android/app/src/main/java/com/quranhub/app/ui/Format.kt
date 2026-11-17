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
