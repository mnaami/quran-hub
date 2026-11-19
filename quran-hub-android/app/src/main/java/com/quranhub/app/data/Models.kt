package com.quranhub.app.data

/** A stable address for an ayah. */
data class AyahRef(val surah: Int, val ayah: Int)

/** One word (or ayah-number marker) on a mushaf line. */
data class LayoutWord(
    val position: Int,
    val surah: Int,
    val ayah: Int,
    val wordIndex: Int,
    /** QPC glyph code; draw it with the page's font. */
    val glyph: String,
    /** `word` or `end` (ayah-number marker). */
    val charType: String,
    val textUthmani: String?,
    /** Pre-shaped glyphs (Warsh): drawn by glyph id instead of laying out [glyph] as text. */
    val shaped: ShapedGlyphs? = null,
) {
    val ayahRef: AyahRef get() = AyahRef(surah, ayah)
    val isMarker: Boolean get() = charType == "end"
}

/**
 * A word shaped offline by HarfBuzz (quran-hub-data/scripts/build_warsh_text.py):
 * glyph ids and offsets in font units, in visual left-to-right order.
 */
class ShapedGlyphs(
    val ids: IntArray,
    val dx: IntArray,
    val dy: IntArray,
    val advance: IntArray,
    val unitsPerEm: Int,
) {
    /** Width at font size 1. */
    val unitWidth: Float get() = advance.sum().toFloat() / unitsPerEm

    companion object {
        /** Parses "gid:dx:dy:ax,..." as stored in the `shaped` table. */
        fun parse(encoded: String, unitsPerEm: Int): ShapedGlyphs? {
            val parts = encoded.split(',').filter { it.isNotEmpty() }
            if (parts.isEmpty() || unitsPerEm <= 0) return null
            val ids = IntArray(parts.size); val dx = IntArray(parts.size)
            val dy = IntArray(parts.size); val ax = IntArray(parts.size)
            parts.forEachIndexed { i, part ->
                val v = part.split(':')
                if (v.size != 4) return null
                ids[i] = v[0].toIntOrNull() ?: return null
                dx[i] = v[1].toIntOrNull() ?: return null
                dy[i] = v[2].toIntOrNull() ?: return null
                ax[i] = v[3].toIntOrNull() ?: return null
            }
            return ShapedGlyphs(ids, dx, dy, ax, unitsPerEm)
        }
    }
}

enum class Riwayah { Hafs, Warsh }

/** A row of the printed page. */
sealed interface LayoutLine {
    data class Words(val words: List<LayoutWord>) : LayoutLine
    data class SurahHeader(val surah: Int, val name: String) : LayoutLine
    data object Basmalah : LayoutLine
}

data class PageLayout(val page: Int, val lines: List<LayoutLine>)

data class SurahInfo(
    val number: Int,
    val nameArabic: String,
    val nameSimple: String,
    val translatedName: String,
    val isMadani: Boolean,
    val versesCount: Int,
    val startPage: Int?,
)

data class JuzInfo(val number: Int, val startPage: Int, val start: AyahRef)
