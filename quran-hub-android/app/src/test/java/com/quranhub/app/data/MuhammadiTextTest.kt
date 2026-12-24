package com.quranhub.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MuhammadiTextTest {
    private fun word(position: Int, type: String = "word") = LayoutWord(position, 1, 1, position, "x", type, null)
    private val full = LayoutLine.Words((1..9).map { word(it) } + word(10, "end"))
    private val short = LayoutLine.Words(listOf(word(1), word(2), word(3, "end")))
    private val layout = PageLayout(50, listOf(full, short))
    private val units = listOf(List(9) { 1f } + 3f, listOf(1f, 1f, 3f))

    private fun geometry(mushaf: Mushaf) =
        PageGeometry(layout, units, 1000f, 2000f, PageGeometry.Metrics.of(mushaf, horizontalInset = 0f))

    @Test
    fun markersTakeTheWidthTheReaderDrawsThemAt() {
        val g = geometry(Mushaf.MuhammadiText)
        assertEquals(0.95f * g.fontSize, g.placedWords[9].frame.width, 0.01f)
        assertEquals(3f * geometry(Mushaf.Warsh).fontSize, geometry(Mushaf.Warsh).placedWords[9].frame.width, 0.01f)
    }

    @Test
    fun aShortLineIsCentredInsteadOfStretched() {
        val g = geometry(Mushaf.MuhammadiText)
        val line = (g.rows[1] as PageGeometry.Row.Words).words
        assertEquals(0.8f * g.fontSize, line[0].frame.left - line[1].frame.right, 0.01f)
        assertEquals(500f, (line.first().frame.right + line.last().frame.left) / 2, 0.01f)
        val justified = (geometry(Mushaf.Warsh).rows[1] as PageGeometry.Row.Words).words
        assertEquals(1000f, justified.first().frame.right, 0.01f)
        assertEquals(0f, justified.last().frame.left, 0.01f)
    }

    @Test
    fun bothFormsHaveTheSamePagesAndRiwayah() {
        val forms = Mushaf.entries.filter { it.isMuhammadi }
        assertEquals(listOf(Mushaf.Muhammadi, Mushaf.MuhammadiText), forms)
        assertTrue(forms.all { it.pageCount == 638 && it.riwayah == Riwayah.Warsh })
        val saved = Bookmark(AyahRef(2, 255), 41, Mushaf.MuhammadiText, 5)
        assertEquals(saved, BookmarkStore.decode(BookmarkStore.encode(saved)))
    }
}
