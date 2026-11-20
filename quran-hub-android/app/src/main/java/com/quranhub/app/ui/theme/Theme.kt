package com.quranhub.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.quranhub.app.PageTheme
import com.quranhub.app.ThemeChoice

private val Green = Color(0xFF1F6E54)
private val GreenLight = Color(0xFF7FCBAE)

/** Resolved page colours: everything the mushaf draws takes its colour from here (same as iOS). */
data class PageStyle(
    val background: Color,
    /** Glyphs, basmalah, surah names. */
    val ink: Color,
    /** Page number, header frame lines. */
    val secondary: Color,
    /** Selected / playing / flashed ayah. */
    val highlight: Color,
    /** Surah header fill. */
    val ornament: Color,
    val isDark: Boolean,
) {
    /**
     * Extra outline drawn around the mushaf glyphs, as a fraction of the font size.
     * The QPC fonts are drawn thin; a light outline gives them the weight of a printed
     * mushaf. Dark pages use less, since light-on-dark text already looks heavier.
     */
    val glyphStroke: Float get() = if (isDark) DARK_GLYPH_STROKE else LIGHT_GLYPH_STROKE

    /** Surah header band: frame lines (green) and the small star rosettes (rose). */
    val headerFrame: Color get() = if (isDark) Color(0xFF6FBF9C) else Color(0xFF1E6B52)
    val headerRose: Color get() = if (isDark) Color(0xFFD9909E).copy(alpha = 0.75f) else Color(0xFFC46E80)

    /** Soft fill inside the ayah-number markers, so ayah ends stand out like a printed mushaf. */
    val markerFill: Color get() = highlight.copy(alpha = if (isDark) 0.30f else 0.32f)

    companion object {
        const val LIGHT_GLYPH_STROKE = 0.035f
        const val DARK_GLYPH_STROKE = 0.018f
        private val green = Color(0xFF217A5C)
        private val mint = Color(0xFF5CB894)
        private val gold = Color(0xFFBF943F)

        fun of(theme: PageTheme) = when (theme) {
            PageTheme.White, PageTheme.Automatic -> PageStyle(Color.White, Color(0xFF050505), Color(0xFF6B6B6B),
                green.copy(alpha = 0.18f), green.copy(alpha = 0.06f), false)
            PageTheme.Sepia -> PageStyle(Color(0xFFFFF8EB), Color(0xFF0A0705), Color(0xFF7A6650),
                gold.copy(alpha = 0.25f), gold.copy(alpha = 0.10f), false)
            PageTheme.Night -> PageStyle(Color(0xFF1F1F21), Color(0xFFE6E0D6), Color(0xFF999999),
                mint.copy(alpha = 0.28f), Color.White.copy(alpha = 0.05f), true)
            PageTheme.Black -> PageStyle(Color.Black, Color(0xFFBDB8AD), Color(0xFF7A7A7A),
                mint.copy(alpha = 0.26f), Color.White.copy(alpha = 0.04f), true)
        }
    }
}

/** Background of the mushaf page, per theme. */
val LocalPaperColor = staticCompositionLocalOf { Color(0xFFFFFEFA) }
val LocalPageStyle = staticCompositionLocalOf { PageStyle.of(PageTheme.White) }
/** Settings › Appearance › Surah headers. */
val LocalSurahBand = staticCompositionLocalOf { com.quranhub.app.ui.reader.SurahBandStyle.Stars }

/**
 * App appearance for the chrome; in the reader ([inReader]) a fixed page theme sets the
 * light or dark look, so the bars and status bar stay readable on Night and Black pages.
 */
@Composable
fun QuranHubTheme(
    choice: ThemeChoice, pageTheme: PageTheme, inReader: Boolean,
    surahBand: com.quranhub.app.ui.reader.SurahBandStyle = com.quranhub.app.ui.reader.SurahBandStyle.Stars,
    content: @Composable () -> Unit,
) {
    val appDark = when (choice) {
        ThemeChoice.System -> isSystemInDarkTheme()
        ThemeChoice.Dark -> true
        ThemeChoice.Light -> false
    }
    val page = PageStyle.of(pageTheme.resolved(appDark))
    val dark = if (inReader && pageTheme != PageTheme.Automatic) page.isDark else appDark
    val scheme = if (dark) {
        darkColorScheme(primary = GreenLight, background = Color(0xFF121212), surface = Color(0xFF121212))
    } else {
        lightColorScheme(primary = Green, background = Color(0xFFFFFEFA), surface = Color(0xFFFFFEFA))
    }
    val view = LocalView.current
    SideEffect {
        (view.context as? android.app.Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalPaperColor provides page.background, LocalPageStyle provides page, LocalSurahBand provides surahBand) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
