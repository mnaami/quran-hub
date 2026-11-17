package com.quranhub.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.quranhub.app.ThemeChoice

private val Green = Color(0xFF1F6E54)
private val GreenLight = Color(0xFF7FCBAE)

/** Background of the mushaf page, per theme. */
val LocalPaperColor = staticCompositionLocalOf { Color(0xFFFFFEFA) }

@Composable
fun QuranHubTheme(choice: ThemeChoice, content: @Composable () -> Unit) {
    val dark = when (choice) {
        ThemeChoice.System -> isSystemInDarkTheme()
        ThemeChoice.Dark -> true
        ThemeChoice.Light, ThemeChoice.Sepia -> false
    }
    val paper = when {
        dark -> Color.Black
        choice == ThemeChoice.Sepia -> Color(0xFFFAF2E0)
        else -> Color(0xFFFFFEFA)
    }
    val scheme = if (dark) {
        darkColorScheme(primary = GreenLight, background = Color.Black, surface = Color(0xFF121212))
    } else {
        lightColorScheme(primary = Green, background = paper, surface = paper)
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalPaperColor provides paper) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
