package com.quranhub.app.data

/** A rectangle in page pixels (y grows downward). */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
    val midX get() = (left + right) / 2
    val midY get() = (top + bottom) / 2
    fun union(o: Box) = Box(minOf(left, o.left), minOf(top, o.top), maxOf(right, o.right), maxOf(bottom, o.bottom))
}

/**
 * Where every word of a mushaf page sits, for drawing, hit testing and
 * highlighting. Pure geometry (same rules as iOS PageGeometry): glyph widths
 * at font size 1 come in, frames come out.
 *
 * All word lines share one font size, the largest that lets the widest line
 * fit; regular pages are justified, the opening pages (1-2) centred.
 */
class PageGeometry(
    layout: PageLayout,
    /** Per line, the width of each word at font size 1. */
    unitWidths: List<List<Float>>,
    val width: Float,
    val height: Float,
    val metrics: Metrics = Metrics(),
) {
    data class Metrics(
        val horizontalInset: Float = 16f,
        val topInset: Float = 0f,
        val bottomInset: Float = 0f,
        val wordGap: Float = 0.12f,
        val maxFontToRow: Float = 0.62f,
        /** The widest gap a line is stretched to; a line that needs more is centred. */
        val maxWordGap: Float = Float.POSITIVE_INFINITY,
        /** Width of an ayah marker the reader draws itself; null: the marker is a glyph of the font. */
        val markerWidth: Float? = null,
    ) {
        companion object {
            /** [mushaf]'s own rules, for every place that lays out a page. */
            fun of(mushaf: Mushaf, horizontalInset: Float, topInset: Float = 0f, bottomInset: Float = 0f) =
                if (mushaf == Mushaf.MuhammadiText) Metrics(horizontalInset, topInset, bottomInset, maxWordGap = 0.8f, markerWidth = 0.95f)
                else Metrics(horizontalInset, topInset, bottomInset)
        }
    }

    class PlacedWord(val word: LayoutWord, val frame: Box)

    sealed interface Row {
        class Words(val words: List<PlacedWord>) : Row
        class SurahHeader(val surah: Int) : Row
        data object Basmalah : Row
    }

    val fontSize: Float
    val lineHeight: Float
    val rowRects: List<Box>
    val rows: List<Row>
    val textRect: Box

    init {
        val opening = layout.page <= 2
        val textWidth = maxOf(width - 2 * metrics.horizontalInset, 1f)
        val available = maxOf(height - metrics.topInset - metrics.bottomInset, 1f)
        val rowCount = if (opening) layout.lines.size + 4 else LayoutStore.LINES_PER_PAGE
        lineHeight = available / rowCount
        val units = metrics.markerWidth?.let { own ->
            layout.lines.mapIndexed { i, line ->
                val widths = unitWidths.getOrElse(i) { emptyList() }
                val words = (line as? LayoutLine.Words)?.words
                if (words?.size == widths.size) widths.mapIndexed { w, width -> if (words[w].isMarker) own else width } else widths
            }
        } ?: unitWidths
        val fits = units.filter { it.isNotEmpty() }.map { w -> textWidth / (w.sum() + metrics.wordGap * (w.size - 1)) }
        fontSize = minOf(fits.minOrNull() ?: lineHeight, lineHeight * metrics.maxFontToRow)

        val blockHeight = lineHeight * layout.lines.size
        val top = metrics.topInset + (available - blockHeight) / 2
        val left = metrics.horizontalInset
        textRect = Box(left, top, left + textWidth, top + blockHeight)

        val rects = mutableListOf<Box>()
        val built = mutableListOf<Row>()
        layout.lines.forEachIndexed { index, line ->
            val rect = Box(left, top + index * lineHeight, left + textWidth, top + (index + 1) * lineHeight)
            rects += rect
            built += when (line) {
                is LayoutLine.SurahHeader -> Row.SurahHeader(line.surah)
                LayoutLine.Basmalah -> Row.Basmalah
                is LayoutLine.Words -> {
                    val widths = units.getOrElse(index) { emptyList() }.map { it * fontSize }
                    if (widths.size != line.words.size) Row.Words(emptyList()) else {
                        val natural = widths.sum()
                        val gaps = maxOf(line.words.size - 1, 1)
                        val minGap = fontSize * metrics.wordGap
                        val stretched = maxOf((textWidth - natural) / gaps, minGap)
                        val spacing = if (opening) minGap else minOf(stretched, fontSize * metrics.maxWordGap)
                        val total = natural + spacing * (line.words.size - 1)
                        var x = rect.midX + total / 2 // right to left
                        Row.Words(line.words.zip(widths).map { (word, w) ->
                            PlacedWord(word, Box(x - w, rect.top, x, rect.bottom)).also { x -= w + spacing }
                        })
                    }
                }
            }
        }
        rowRects = rects
        rows = built
    }

    val placedWords: List<PlacedWord> get() = rows.flatMap { (it as? Row.Words)?.words.orEmpty() }

    /** The word under (x, y); gaps snap to the nearest word on the line. Headers and margins give null. */
    fun wordAt(x: Float, y: Float): LayoutWord? {
        val index = rowRects.indexOfFirst { y >= it.top && y < it.bottom }
        if (index < 0) return null
        val words = (rows[index] as? Row.Words)?.words?.takeIf { it.isNotEmpty() } ?: return null
        if (x < textRect.left - 8 || x > textRect.right + 8) return null
        words.firstOrNull { x >= it.frame.left && x <= it.frame.right }?.let { return it.word }
        return words.minByOrNull { distance(it.frame, x) }?.word
    }

    fun ayahAt(x: Float, y: Float): AyahRef? = wordAt(x, y)?.ayahRef

    /** One box per line covering [ayah]'s words on this page. */
    fun highlightRects(ayah: AyahRef): List<Box> = rows.mapNotNull { row ->
        val frames = (row as? Row.Words)?.words?.filter { it.word.ayahRef == ayah }?.map { it.frame }.orEmpty()
        frames.reduceOrNull { a, b -> a.union(b) }
    }

    /** Row where [ayah] last appears on this page (for the bookmark ribbon). */
    fun markerRow(ayah: AyahRef): Box? = rowRects.zip(rows).lastOrNull { (_, row) ->
        (row as? Row.Words)?.words?.any { it.word.ayahRef == ayah } == true
    }?.first

    private fun distance(frame: Box, x: Float) = if (x < frame.left) frame.left - x else maxOf(x - frame.right, 0f)
}
