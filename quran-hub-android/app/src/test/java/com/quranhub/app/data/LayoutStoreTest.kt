package com.quranhub.app.data

import com.quranhub.app.ui.index.SurahSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Reads the committed pages 1-3 sample (same data as the iOS app). */
class LayoutStoreTest {
    private lateinit var store: LayoutStore

    @Before
    fun setUp() {
        val file = File("src/main/assets/devpack/hafs_layout_sample.db")
        assertTrue("sample DB missing at ${file.absolutePath}", file.exists())
        store = LayoutStore(JdbcSqlDb(file))
    }

    private fun words(page: PageLayout) = page.lines.filterIsInstance<LayoutLine.Words>().flatMap { it.words }

    @Test
    fun page1IsFatihaWithHeader() {
        val page = store.page(1)!!
        assertEquals(8, page.lines.size)
        assertEquals(LayoutLine.SurahHeader(1, "الفاتحة"), page.lines[0])
        val words = words(page)
        assertEquals((1..7).map { AyahRef(1, it) }.toSet(), words.map { it.ayahRef }.toSet())
        assertEquals(7, words.count { it.charType == "end" })
        assertTrue(words.none { it.glyph.isEmpty() })
    }

    @Test
    fun page2StartsBaqarahWithHeaderAndBasmalah() {
        val page = store.page(2)!!
        assertTrue(page.lines[0] is LayoutLine.SurahHeader && (page.lines[0] as LayoutLine.SurahHeader).surah == 2)
        assertEquals(LayoutLine.Basmalah, page.lines[1])
    }

    @Test
    fun page3HasFifteenWordLinesInOrder() {
        val page = store.page(3)!!
        assertEquals(LayoutStore.LINES_PER_PAGE, page.lines.size)
        page.lines.forEach { line ->
            line as LayoutLine.Words
            assertEquals((1..line.words.size).toList(), line.words.map { it.position })
        }
    }

    @Test
    fun missingPagesReturnNull() {
        assertNull(store.page(0))
        assertNull(store.page(605))
    }

    @Test
    fun surahsJuzAndLookups() {
        assertEquals((1..114).toList(), store.surahs.map { it.number })
        assertEquals(6236, store.surahs.sumOf { it.versesCount })
        assertEquals(1, store.surahs[0].startPage)
        assertEquals(604, store.surahs[113].startPage)
        assertTrue(store.surahs[1].isMadani)
        assertEquals((1..30).toList(), store.juz.map { it.number })
        assertEquals(AyahRef(2, 142), store.juz[1].start)
        assertEquals(2, store.juzForPage(22))
        assertEquals(2, store.surahForPage(3)?.number)
        assertEquals(4, store.basmalahGlyphs.size)
    }

    @Test
    fun surahSearch() {
        assertEquals(114, SurahSearch.filter(store.surahs, "").size)
        assertEquals(listOf(18), SurahSearch.filter(store.surahs, "18").map { it.number })
        assertEquals(listOf(1), SurahSearch.filter(store.surahs, "al fatiha").map { it.number })
        assertEquals(listOf(1), SurahSearch.filter(store.surahs, "الفاتحه").map { it.number })
        assertTrue(SurahSearch.filter(store.surahs, "zzzz").isEmpty())
    }

    @Test
    fun fillLinesPutsHeaderAndBasmalahAboveSurahStart() {
        val first = LayoutWord(1, 2, 1, 1, "x", "word", null)
        val lines = LayoutStore.fillLines(mapOf(3 to listOf(first)), 3, { true }, { "S$it" })
        assertEquals(listOf(LayoutLine.SurahHeader(2, "S2"), LayoutLine.Basmalah, LayoutLine.Words(listOf(first))), lines)
    }
}
