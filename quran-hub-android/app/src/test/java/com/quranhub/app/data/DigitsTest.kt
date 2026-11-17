package com.quranhub.app.data

import com.quranhub.app.ui.index.SurahSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.util.Locale

class DigitsTest {
    private fun formatted(style: DigitStyle, ui: String, n: Int = 279) = Digits.format(n, style.locale(Locale.forLanguageTag(ui)))

    @Test
    fun allModesInArabicAndEnglishUi() {
        assertEquals("٢٧٩", formatted(DigitStyle.Automatic, "ar"))
        assertEquals("279", formatted(DigitStyle.Automatic, "en"))
        assertEquals("٢٧٩", formatted(DigitStyle.ArabicIndic, "ar"))
        assertEquals("٢٧٩", formatted(DigitStyle.ArabicIndic, "en"))
        assertEquals("279", formatted(DigitStyle.Western, "ar"))
        assertEquals("279", formatted(DigitStyle.Western, "en"))
        assertEquals("١٦٠٤", formatted(DigitStyle.ArabicIndic, "en", 1604))
    }

    @Test
    fun localeKeepsLanguage() {
        val l = DigitStyle.Western.locale(Locale.forLanguageTag("ar-SA"))
        assertEquals("ar", l.language)
        assertEquals("latn", l.getUnicodeLocaleType("nu"))
        assertEquals("٢٧٩", String.format(DigitStyle.ArabicIndic.locale(Locale.ENGLISH), "%d", 279))
        assertEquals("279", String.format(l, "%d", 279))
    }

    @Test
    fun parsingAndSearchAcceptEveryDigitStyle() {
        assertEquals(18, Digits.parse("١٨"))
        assertEquals(18, Digits.parse("۱۸"))
        assertEquals(18, Digits.parse("18"))
        assertNull(Digits.parse("الكهف"))
        val surahs = LayoutStore(JdbcSqlDb(File("src/main/assets/devpack/hafs_layout_sample.db"))).surahs
        assertEquals(listOf(18), SurahSearch.filter(surahs, "١٨").map { it.number })
    }

    @Test
    fun copyReferenceFollowsTheSetting() {
        val arab = DigitStyle.ArabicIndic.locale(Locale.ENGLISH)
        assertEquals("x [٢:٦]", AyahText.copyText(listOf("x"), AyahRef(2, 6), arab))
        assertEquals("x [2:6]", AyahText.copyText(listOf("x"), AyahRef(2, 6)))
    }
}
