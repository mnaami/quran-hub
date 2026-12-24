package com.quranhub.app.data

import com.quranhub.app.ui.audio.firstAyah
import com.quranhub.app.ui.audio.pageAyahs
import com.quranhub.app.ui.audio.pageContains
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager

/** The page-image edition, on a made-up two-page mushaf (no real page images or positions). */
class ImagePageStoreTest {
    private lateinit var store: ImagePageStore

    @Before
    fun build() {
        val file: File = Files.createTempFile("images", ".db").toFile().also { it.deleteOnExit() }
        DriverManager.getConnection("jdbc:sqlite:${file.path}").use { c ->
            c.createStatement().use { s ->
                s.executeUpdate("""CREATE TABLE surahs (number, name_arabic, name_simple, translated_name_en, revelation_place,
                    verses_count, bismillah_pre, start_page)""")
                s.executeUpdate("INSERT INTO surahs VALUES (1,'ا','One','One','makkah',2,0,1), (2,'ب','Two','Two','makkah',2,1,2)")
                s.executeUpdate("CREATE TABLE juz (number, start_page, start_surah, start_ayah)")
                s.executeUpdate("INSERT INTO juz VALUES (1,1,1,1)")
                s.executeUpdate("CREATE TABLE search_ayahs (id, surah, ayah, page, text, alt)")
                s.executeUpdate("INSERT INTO search_ayahs VALUES (1,1,1,1,'a b','_ _'), (2,1,2,1,'c','_'), (3,2,1,2,'d','_'), (4,2,2,2,'e','_')")
                s.executeUpdate("CREATE TABLE segments (page, line, surah, ayah, left, top, right, bottom, first)")
                // Page 1: 1:1 takes line 0 and the right half of line 1; 1:2 goes on onto page 2. Page 2 has a title on line 1.
                s.executeUpdate("""INSERT INTO segments VALUES (1,0,1,1,0,0,1,0.25,1), (1,1,1,2,0,0.25,0.5,0.5,1), (1,1,1,1,0.5,0.25,1,0.5,0),
                    (2,0,1,2,0.5,0,1,0.25,0), (2,2,2,1,0.5,0.5,1,0.75,1), (2,2,2,2,0,0.5,0.5,0.75,1)""")
            }
        }
        store = ImagePageStore(JdbcSqlDb(file), Mushaf.Muhammadi)
    }

    @Test
    fun pagesTellWhichAyahsTheyHoldAndWhereTheyStart() {
        assertEquals(listOf(AyahRef(1, 1) to true, AyahRef(1, 2) to true), pageAyahs(1, store).map { it.ayah to it.starts })
        assertEquals(listOf(AyahRef(1, 2) to false, AyahRef(2, 1) to true, AyahRef(2, 2) to true),
            pageAyahs(2, store).map { it.ayah to it.starts })
        assertEquals(AyahRef(1, 2), firstAyah(2, store))
        assertTrue(pageContains(2, store, AyahRef(1, 2)))
        assertFalse(pageContains(1, store, AyahRef(2, 1)))
        assertEquals(1, store.surahForPage(2)?.number)
        assertEquals(1, store.pageOf(AyahRef(1, 2)))
        assertEquals(listOf("a", "b"), store.ayahWords(AyahRef(1, 1)))
        assertNull(store.page(3))
    }

    @Test
    fun touchAndHighlightsFollowThePictureOnScreen() {
        // A picture half as wide as tall in a 120 x 400 area with a 10 px margin: 100 x 200, 100 px from the top.
        val g = ImagePageGeometry(store.segments(1), 0.5f, 120f, 400f, 10f)
        assertEquals(Box(10f, 100f, 110f, 300f), g.image)
        assertEquals(AyahRef(1, 1), g.ayahAt(20f, 110f))
        assertEquals(AyahRef(1, 1), g.ayahAt(100f, 160f))
        assertEquals(AyahRef(1, 2), g.ayahAt(20f, 160f))
        assertNull(g.ayahAt(20f, 90f))
        assertEquals(listOf(Box(10f, 100f, 110f, 150f), Box(60f, 150f, 110f, 200f)), g.highlightRects(AyahRef(1, 1)))
        assertEquals(Box(10f, 150f, 110f, 200f), g.markerRow(AyahRef(1, 1)))
        // The surah title on page 2 belongs to no ayah; a gap on a text line goes to the nearest one.
        val second = ImagePageGeometry(store.segments(2), 0.5f, 120f, 400f, 10f)
        assertNull(second.ayahAt(60f, 160f))
        assertEquals(AyahRef(1, 2), second.ayahAt(20f, 110f))
    }

    @Test
    fun pageCountsAndJumpsFollowTheEdition() {
        assertEquals(638, PageProgress.of(store).pageCount)
        assertEquals(listOf(638), QuickJump.parse("page 638", store).map { it.page })
        assertTrue(QuickJump.parse("page 639", store).isEmpty())
        assertEquals(listOf("hafs", "warsh", "muhammadi", "muhammaditext"), Mushaf.entries.map { it.packKey })
        assertEquals(listOf(Mushaf.Hafs, Mushaf.Warsh), Riwayah.entries.map(Mushaf::of))
    }
}
