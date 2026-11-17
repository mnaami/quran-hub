package com.quranhub.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import com.quranhub.app.data.Digits

/** The number in the digits chosen in Settings › Numbers (via the app-wide locale). */
@Composable
@ReadOnlyComposable
fun Int.localized(): String = Digits.format(this, LocalConfiguration.current.locales[0])
