package com.quranhub.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReciterSearchTest {
    private val sudais = ReciterSearch.key("Abdur-Rahman As-Sudais", "عبد الرحمن السديس")
    private val minshawi = ReciterSearch.key("Mohamed Siddiq Al-Minshawi (Murattal)", "محمد صديق المنشاوي")
    private val akhdar = ReciterSearch.key("Ibrahim Al-Akhdar", "إبراهيم الأخضر")
    private val basit = ReciterSearch.key("Abdul Basit Abdus Samad (Murattal)", "عبد الباسط عبد الصمد")
    private val ali = ReciterSearch.key("Ali Jaber", "علي جابر")
    private val budair = ReciterSearch.key("Salah Al-Budair", "صلاح البدير")

    private fun match(key: ReciterSearch.Key, q: String) = ReciterSearch.matches(key, q)

    @Test fun emptyQueryMatchesAll() {
        assertTrue(match(sudais, ""))
        assertTrue(match(sudais, "   "))
    }

    @Test fun englishIgnoresCaseHyphensAndSpaces() {
        assertTrue(match(sudais, "sudais"))
        assertTrue(match(sudais, "SUDAIS"))
        assertTrue(match(sudais, "abdurrahman"))
        assertTrue(match(sudais, "abdur rahman"))
        assertTrue(match(basit, "abdulbasit"))
        assertTrue(match(basit, "abd al basit"))
    }

    @Test fun englishSpellingVariants() {
        assertTrue(match(minshawi, "muhammad"))
        assertTrue(match(minshawi, "Mohammad Minshawy"))
        assertTrue(match(minshawi, "minshaawi"))
        assertFalse(match(minshawi, "sudais"))
        assertFalse(match(ReciterSearch.key("Mahmoud Khalil Al-Husary", "محمود خليل الحصري"), "mohammad"))
        assertTrue(match(ReciterSearch.key("Mahmoud Khalil Al-Husary", "محمود خليل الحصري"), "mahmood husari"))
    }

    @Test fun shortEnglishWordsAreNotLoose() {
        assertTrue(match(ali, "ali"))
        assertFalse(match(budair, "ali"))
    }

    @Test fun arabicIgnoresHarakatHamzaAndTaMarbuta() {
        assertTrue(match(akhdar, "ابراهيم"))
        assertTrue(match(akhdar, "إبْرَاهِيم الاخضر"))
        assertTrue(match(sudais, "السديس"))
        assertTrue(match(sudais, "سديس"))
        assertTrue(match(sudais, "عبدالرحمن"))
        assertTrue(match(sudais, "عبد الرحمٰن"))
        assertFalse(match(sudais, "المنشاوي"))
    }

    @Test fun arabicQueryInEnglishUiAndBack() {
        assertTrue(match(minshawi, "منشاوي"))
        assertTrue(match(minshawi, "minshawi"))
    }

    @Test fun titleSplitsTheStyle() {
        assertEquals(ReciterTitle("Mahmoud Khalil Al-Husary", "Mujawwad"), splitTitle("Mahmoud Khalil Al-Husary (Mujawwad)"))
        assertEquals(ReciterTitle("محمود خليل الحصري", "مجود"), splitTitle("محمود خليل الحصري - مجود"))
        assertNull(splitTitle("Abdul Basit Abdus Samad (Warsh)").style)
        assertNull(splitTitle("عبد الباسط عبد الصمد - ورش").style)
        assertEquals(ReciterTitle("Ali Jaber", null), splitTitle("Ali Jaber"))
    }

    @Test fun monogramMatchesIos() {
        val en = java.util.Locale.ENGLISH
        assertEquals("MA", com.quranhub.app.ui.audio.monogram("Mishary Rashid Alafasy", en))
        assertEquals("AS", com.quranhub.app.ui.audio.monogram("Abdur-Rahman As-Sudais", en))
        assertEquals("س", com.quranhub.app.ui.audio.monogram("عبد الرحمن السديس", java.util.Locale("ar")))
        assertEquals(7, Math.floorMod("alafasy".hashCode(), 8))
    }
}
