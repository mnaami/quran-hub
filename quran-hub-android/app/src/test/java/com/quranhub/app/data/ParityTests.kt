package com.quranhub.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

private val hafs by lazy { LayoutStore(JdbcSqlDb(File("src/main/assets/devpack/hafs_layout_sample.db"))) }
private val warsh by lazy {
    WarshStore(JdbcSqlDb(File("src/main/assets/devpack/warsh_text_sample.db")), hafs.surahs.associate { it.number to it.translatedName })
}

/** Width proxy for glyph codes (JVM tests have no fonts): one unit per code point. */
private fun unitWidths(layout: PageLayout) = layout.lines.map { line ->
    (line as? LayoutLine.Words)?.words?.map { it.shaped?.unitWidth ?: it.glyph.codePointCount(0, it.glyph.length).toFloat() }.orEmpty()
}

class PageGeometryTest {
    private fun page3() = hafs.page(3)!!.let { PageGeometry(it, unitWidths(it), 1080f, 2000f) }

    @Test
    fun page3IsJustifiedRightToLeft() {
        val g = page3()
        assertEquals(15, g.rowRects.size)
        val first = (g.rows[0] as PageGeometry.Row.Words).words
        assertEquals(g.textRect.right, first.first().frame.right, 0.5f)
        assertEquals(g.textRect.left, first.last().frame.left, 0.5f)
        assertTrue(first[0].frame.left > first[1].frame.right)
    }

    @Test
    fun hitTestingOnPage3MapsPointsToAyat() {
        val g = page3()
        val line1 = g.rowRects[0]
        assertEquals(AyahRef(2, 6), g.ayahAt(line1.right - 5, line1.midY))
        g.placedWords.forEach { assertEquals(it.word, g.wordAt(it.frame.midX, it.frame.midY)) }
        val last = g.placedWords.last()
        assertEquals(AyahRef(2, 16), g.ayahAt(last.frame.midX, last.frame.midY))
        assertNull(g.ayahAt(line1.midX, line1.top - 2))
        assertNull(g.ayahAt(0.5f, line1.midY))
    }

    @Test
    fun highlightHasOneRectPerLineOfTheAyah() {
        val g = page3()
        val ayah = AyahRef(2, 7)
        val lines = g.placedWords.filter { it.word.ayahRef == ayah }.map { it.frame.top }.toSet()
        assertEquals(lines.size, g.highlightRects(ayah).size)
        assertNotNull(g.markerRow(ayah))
        assertTrue(g.highlightRects(AyahRef(3, 1)).isEmpty())
    }

    @Test
    fun page1HeaderIsNotHittable() {
        val layout = hafs.page(1)!!
        val g = PageGeometry(layout, unitWidths(layout), 1080f, 2000f)
        assertNull(g.ayahAt(g.rowRects[0].midX, g.rowRects[0].midY))
        assertEquals(AyahRef(1, 1), g.ayahAt(g.rowRects[1].midX, g.rowRects[1].midY))
    }
}

class PageProgressTest {
    @Test
    fun mappingIsRightToLeftAndClamps() {
        val p = PageProgress(604, listOf(1))
        assertEquals(300f, p.x(1, 300f), 0.001f)
        assertEquals(0f, p.x(604, 300f), 0.001f)
        assertEquals(1, p.pageAt(300f, 300f))
        assertEquals(604, p.pageAt(0f, 300f))
        assertEquals(604, p.pageAt(-50f, 300f))
        assertEquals(1, p.pageAt(999f, 300f))
        for (page in 1..604) assertEquals(page, p.pageAt(p.x(page, 1208f), 1208f))
    }

    @Test
    fun juzHizbAndSurahLookups() {
        val p = PageProgress.of(hafs)
        assertEquals(30, p.juzSegments.size)
        assertEquals(PageProgress.JuzSegment(1, 1, 21), p.juzSegments.first())
        assertEquals(15, p.juz(301))
        assertEquals(16, p.juz(302))
        assertEquals(22, p.juzStartNear(23, 3))
        assertNull(p.juzStartNear(30, 3))
        assertEquals(PageProgress.HizbQuarter(1, 1), p.hizbQuarter(5))
        assertEquals(PageProgress.HizbQuarter(2, 0), p.hizbQuarter(11))
        assertEquals(" ¾", PageProgress.HizbQuarter(45, 3).fraction)
        assertEquals(2, p.surah(49))
        assertEquals(3, p.surah(50))
        assertEquals(47, p.pagesLeftInSurah(2))
        assertEquals(0, p.pagesLeftInSurah(604))
    }
}

class BookmarkStoreTest {
    @Test
    fun addListRemoveTogglePersist() {
        val file = Files.createTempFile("bookmarks", ".txt").toFile().also { it.delete() }
        val store = BookmarkStore(file)
        store.add(AyahRef(2, 255), 42, Riwayah.Hafs, at = 1_000)
        store.add(AyahRef(18, 1), 293, Riwayah.Hafs, at = 2_000)
        store.add(AyahRef(1, 1), 1, Riwayah.Warsh, at = 3_000)
        assertEquals(listOf(AyahRef(18, 1), AyahRef(2, 255)), store.all(Riwayah.Hafs).map { it.ayah })
        store.add(AyahRef(2, 255), 42, Riwayah.Hafs)
        assertEquals(2, store.all(Riwayah.Hafs).size)
        store.remove(AyahRef(2, 255), Riwayah.Hafs)
        assertFalse(store.isBookmarked(AyahRef(2, 255), Riwayah.Hafs))
        assertTrue(store.toggle(AyahRef(36, 1), 440, Riwayah.Hafs))
        assertFalse(store.toggle(AyahRef(36, 1), 440, Riwayah.Hafs))
        // Reloads from disk, newest first.
        val reloaded = BookmarkStore(file)
        assertEquals(listOf(AyahRef(1, 1), AyahRef(18, 1)), reloaded.all().map { it.ayah })
        assertEquals(Riwayah.Warsh, reloaded.all().first().riwayah)
    }

    @Test
    fun copyTextFormat() {
        assertEquals("قُلْ هُوَ ٱللَّهُ أَحَدٌ [112:1]", AyahText.copyText(listOf("قُلْ", "هُوَ", "ٱللَّهُ", "أَحَدٌ"), AyahRef(112, 1)))
        assertEquals("[2:1]", AyahText.copyText(emptyList(), AyahRef(2, 1)))
        val words = hafs.ayahWords(AyahRef(1, 2))
        assertEquals(4, words.size)
        assertTrue(AyahText.copyText(words, AyahRef(1, 2)).endsWith(" [1:2]"))
    }
}

class WarshStoreTest {
    @Test
    fun surahsUseMadaniCount() {
        assertEquals((1..114).toList(), warsh.surahs.map { it.number })
        assertEquals(6214, warsh.surahs.sumOf { it.versesCount })
        assertEquals(285, warsh.surahs[1].versesCount)
        assertEquals(105, warsh.surahs[17].versesCount)
        assertEquals(30, warsh.juz.size)
        assertEquals("The Cave", warsh.surahs[17].translatedName)
    }

    @Test
    fun page1HasHeaderBasmalahAndShapedFatiha() {
        val page = warsh.page(1)!!
        assertTrue(page.lines[0] is LayoutLine.SurahHeader)
        assertEquals(LayoutLine.Basmalah, page.lines[1])
        val words = page.lines.filterIsInstance<LayoutLine.Words>().flatMap { it.words }
        assertEquals((1..7).toSet(), words.map { it.ayah }.toSet())
        assertTrue(words.all { it.shaped != null })
        assertTrue(words.first().shaped!!.dy.any { it > 500 })
    }

    @Test
    fun ayatStayOnTheirLines() {
        for (number in 1..3) {
            val page = warsh.page(number) ?: continue
            val ayahs = warsh.ayahs(number)
            page.lines.forEachIndexed { index, line ->
                (line as? LayoutLine.Words)?.words?.forEach { w ->
                    val a = ayahs.first { it.ref == w.ayahRef }
                    val first = if (a.page == number) a.lineStart else 1
                    val last = if (a.pageEnd == number) a.lineEnd else 15
                    assertTrue("page $number ${w.surah}:${w.ayah} on line ${index + 1}", index + 1 in first..last)
                }
            }
        }
    }

    @Test
    fun copyWordsDropTheAyahNumber() {
        assertEquals(listOf("قُلْ", "هُوَ"), WarshStore.wordsWithoutNumber("قُلْ هُوَ ١"))
        assertTrue(warsh.ayahWords(AyahRef(1, 1)).joinToString("").none { it in '٠'..'٩' })
    }

    @Test
    fun shapedGlyphsParse() {
        val g = ShapedGlyphs.parse("86:275:1050:0,164:0:0:973", 2048)!!
        assertEquals(2, g.ids.size)
        assertEquals(973f / 2048, g.unitWidth, 0.0001f)
        assertNull(ShapedGlyphs.parse("bad", 2048))
    }
}

/** Same cases as iOS SurahNeighborhoodTests. */
class SurahNeighborhoodTest {
    private val progress = PageProgress(
        604, listOf(1), surahStarts = listOf(1 to 1, 2 to 2, 17 to 282, 18 to 293, 19 to 305, 111 to 603, 112 to 604, 113 to 604, 114 to 604),
        surahsOnPage = { if (it == 604) listOf(112, 113, 114) else null },
    )

    @org.junit.Test fun midSurahShowsNeighbours() {
        val n = progress.neighborhood(301)!!
        org.junit.Assert.assertEquals(PageProgress.SurahStart(17, 282), n.previous)
        org.junit.Assert.assertEquals(listOf(PageProgress.SurahStart(18, 293)), n.current)
        org.junit.Assert.assertEquals(PageProgress.SurahStart(19, 305), n.next)
    }

    @org.junit.Test fun shortSurahsShareThePage() {
        val n = progress.neighborhood(604)!!
        org.junit.Assert.assertEquals(listOf(112, 113, 114), n.current.map { it.surah })
        org.junit.Assert.assertEquals(PageProgress.SurahStart(111, 603), n.previous)
        org.junit.Assert.assertNull(n.next)
    }

    @org.junit.Test fun firstPageHasNoPrevious() {
        val n = progress.neighborhood(1)!!
        org.junit.Assert.assertNull(n.previous)
        org.junit.Assert.assertEquals(PageProgress.SurahStart(2, 2), n.next)
    }
}
