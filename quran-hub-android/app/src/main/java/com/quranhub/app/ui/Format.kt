package com.quranhub.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import java.text.NumberFormat

/** The number in the UI language's digits (Arabic-Indic in Arabic). */
@Composable
@ReadOnlyComposable
fun Int.localized(): String = NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(this)
