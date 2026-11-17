package com.quranhub.app.data

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SearchTest {
    private val hafs by lazy { LayoutStore(JdbcSqlDb(File("src/main/assets/devpack/hafs_layout_sample.db"))) }
    private val warsh by lazy { WarshStore(JdbcSqlDb(File("src/main/assets/devpack/warsh_text_sample.db"))) }

    @Test
    fun normalizationMatchesThePipeline() {
        val vectors = JSONArray(javaClass.classLoader!!.getResource("normalize_vectors.json")!!.readText())
        assertTrue(vectors.length() > 10)
        for (i in 0 until vectors.length()) {
            val v = vectors.getJSONObject(i)
            assertEquals(v.getString("input"), v.getString("expected"), ArabicNormalizer.normalize(v.getString("input")))
            assertEquals(v.getString("input"), v.getString("key"), ArabicNormalizer.searchKey(v.getString("input")))
        }
    }

    @Test
    fun searchInBundledSamples() {
        assertNull(QuranSearch.ftsQuery(" ١٢ ! "))
        val fatiha = hafs.search(QuranSearch.ftsQuery("الحمد لله رب العالمين")!!, 10)!!
        assertEquals(AyahRef(1, 2), fatiha.hits.first().ayah)
        assertEquals(1, fatiha.hits.first().page)
        val alladhina = hafs.search(QuranSearch.ftsQuery("الذين")!!, 50)!!
        assertTrue(alladhina.count > 3)
        assertEquals(3, hafs.pageOf(AyahRef(2, 6)))
        assertEquals(AyahRef(1, 1), warsh.search(QuranSearch.ftsQuery("الحمد لله")!!, 5)!!.hits.first().ayah)
    }

    @Test
    fun highlightedWords() {
        assertEquals(setOf(3), QuranSearch.matchedWords("ٱلْحَمْدُ لِلَّهِ رَبِّ ٱلْعَـٰلَمِينَ", "العالمين"))
        assertEquals(setOf(0, 1), QuranSearch.matchedWords("وَٱلَّذِينَ يُؤْمِنُونَ", "الذين يؤمنون"))
    }

    @Test
    fun quickJumps() {
        assertEquals(listOf(QuickJump.Ayah(AyahRef(2, 6), 3)), QuickJump.parse("2:6", hafs))
        assertEquals(3, QuickJump.parse("٢:٦", hafs).first().page)
        assertTrue(QuickJump.parse("2:999", hafs).isEmpty())
        assertEquals(listOf(QuickJump.Page(300)), QuickJump.parse("page 300", hafs))
        assertEquals(listOf(QuickJump.Page(300)), QuickJump.parse("صفحة ٣٠٠", hafs))
        assertEquals(listOf(QuickJump.Juz(2, 22)), QuickJump.parse("juz 2", hafs))
        assertEquals(listOf("s18", "p18", "j18"), QuickJump.parse("18", hafs).map { it.id })
        assertNotNull(QuickJump.parse("الكهف", hafs).firstOrNull { it.id == "s18" })
    }

    @Test
    fun recentSearches() {
        var items = RecentSearches.add("الرحمن", emptyList())
        items = RecentSearches.add("2:255", items)
        items = RecentSearches.add("الرحمن", items)
        assertEquals(listOf("الرحمن", "2:255"), items)
        repeat(20) { items = RecentSearches.add("q$it", items) }
        assertEquals(RecentSearches.MAX, items.size)
    }
}
