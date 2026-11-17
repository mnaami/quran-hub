package com.quranhub.app.data

/**
 * Mushaf position math for the page progress styles (same as iOS). Tracks run
 * right to left: page 1 at the right end (x = width), the last page at x = 0.
 */
class PageProgress(
    val pageCount: Int,
    val juzStarts: List<Int>,
    val rubStarts: List<Int> = emptyList(),
    /** (surah, start page), in order. */
    val surahStarts: List<Pair<Int, Int>> = emptyList(),
) {
    data class JuzSegment(val juz: Int, val startPage: Int, val endPage: Int)
    data class HizbQuarter(val hizb: Int, val quarter: Int) {
        val fraction: String get() = arrayOf("", " ¼", " ½", " ¾")[quarter]
    }

    fun clamp(page: Int) = page.coerceIn(1, maxOf(pageCount, 1))

    /** 1 for page 1 (right edge), 0 for the last page. */
    fun fraction(page: Int): Float = if (pageCount <= 1) 1f else 1f - (clamp(page) - 1).toFloat() / (pageCount - 1)

    fun x(page: Int, width: Float) = fraction(page) * width

    fun pageAt(x: Float, width: Float): Int {
        if (width <= 0f || pageCount <= 1) return 1
        val f = (x / width).coerceIn(0f, 1f)
        return clamp(Math.round((1 - f) * (pageCount - 1)) + 1)
    }

    val juzSegments: List<JuzSegment>
        get() = juzStarts.mapIndexed { i, start ->
            val end = if (i + 1 < juzStarts.size) maxOf(juzStarts[i + 1] - 1, start) else pageCount
            JuzSegment(i + 1, start, end)
        }

    fun juz(page: Int): Int? = juzStarts.indexOfLast { it <= page }.takeIf { it >= 0 }?.plus(1)

    fun hizbQuarter(page: Int): HizbQuarter? =
        rubStarts.indexOfLast { it <= page }.takeIf { it >= 0 }?.let { HizbQuarter(it / 4 + 1, it % 4) }

    fun surah(page: Int): Int? = surahStarts.lastOrNull { it.second <= page }?.first

    /** Full pages after [page] before the next surah begins. */
    fun pagesLeftInSurah(page: Int): Int? {
        val i = surahStarts.indexOfLast { it.second <= page }.takeIf { it >= 0 } ?: return null
        val nextStart = if (i + 1 < surahStarts.size) surahStarts[i + 1].second else pageCount + 1
        return maxOf(nextStart - 1 - page, 0)
    }

    fun juzStartNear(page: Int, radius: Int): Int? =
        juzStarts.minByOrNull { kotlin.math.abs(it - page) }?.takeIf { kotlin.math.abs(it - page) <= radius }

    companion object {
        fun of(store: MushafStore, pageCount: Int = LayoutStore.PAGE_COUNT) = PageProgress(
            pageCount, store.juz.map { it.startPage }, store.rubStartPages,
            store.surahs.mapNotNull { s -> s.startPage?.let { s.number to it } },
        )
    }
}
