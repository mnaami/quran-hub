package com.quranhub.app.data

import java.util.Locale

/**
 * How app-drawn numbers are written (Settings › Numbers). Mushaf glyphs,
 * ayah-end markers included, come from the fonts and are not affected.
 */
enum class DigitStyle {
    /** Arabic-Indic (٠١٢) when the UI is Arabic, Western (012) otherwise. */
    Automatic,
    ArabicIndic,
    Western;

    /** Unicode numbering system for a UI in [language] ("ar", "en", ...). */
    fun numberingSystem(language: String): String = when (this) {
        ArabicIndic -> "arab"
        Western -> "latn"
        Automatic -> if (language.startsWith("ar")) "arab" else "latn"
    }

    /**
     * [base] with its numbering system set. The app runs its UI with this
     * locale, so `stringResource("Page %d")` and [Digits.format] follow it.
     */
    fun locale(base: Locale): Locale =
        Locale.Builder().setLocale(base).setUnicodeLocaleKeyword("nu", numberingSystem(base.language)).build()
}

/** Number formatting and parsing shared by every screen. */
object Digits {
    private const val ARABIC_INDIC = "٠١٢٣٤٥٦٧٨٩"
    private const val EXTENDED = "۰۱۲۳۴۵۶۷۸۹"

    /** [number] in the digits of [locale]'s numbering system (default Western), no grouping. */
    fun format(number: Int, locale: Locale): String {
        val western = number.toString()
        if (locale.getUnicodeLocaleType("nu") != "arab") return western
        return western.map { c -> if (c in '0'..'9') ARABIC_INDIC[c - '0'] else c }.joinToString("")
    }

    /** Arabic-Indic and Persian digits turned into Western, so "١٨" parses like "18". */
    fun westernize(text: String): String = text.map { c ->
        val a = ARABIC_INDIC.indexOf(c)
        val e = EXTENDED.indexOf(c)
        when {
            a >= 0 -> '0' + a
            e >= 0 -> '0' + e
            else -> c
        }
    }.joinToString("")

    /** An integer typed in any digit style. */
    fun parse(text: String): Int? = westernize(text).trim().toIntOrNull()
}
