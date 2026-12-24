package com.quranhub.app.data

/**
 * An edition whose pages are pictures (`muhammadi_layout.db`, quran-hub-data/scripts/build_muhammadi.py):
 * the same surahs, juz and search tables as [LayoutStore], and instead of words the line rectangles each ayah covers.
 */
class ImagePageStore(db: SqlDb, mushaf: Mushaf) : LayoutStore(db, mushaf) {
    /** A part of a line covered by [ayah]; [box] in fractions of the page picture. [first]: the ayah starts here. */
    data class Segment(val line: Int, val ayah: AyahRef, val box: Box, val first: Boolean)

    private val segmentCache = HashMap<Int, List<Segment>>()

    @Synchronized
    fun segments(page: Int): List<Segment> = segmentCache.getOrPut(page) {
        db.query(
            "SELECT line, surah, ayah, left, top, right, bottom, first FROM segments WHERE page = ? ORDER BY line, right DESC",
            listOf(page),
        ) { r ->
            Segment(r.int(0), AyahRef(r.int(1), r.int(2)), Box(r.float(3), r.float(4), r.float(5), r.float(6)), r.int(7) != 0)
        }
    }

    /**
     * The page as lines, one glyph-less "word" per segment: enough for everything that asks which ayahs a page
     * has and where they start (audio, repeat, titles). There is no `end` word, so nothing tries to draw glyphs.
     */
    override fun loadPage(page: Int): PageLayout? {
        val segments = segments(page).ifEmpty { return null }
        return PageLayout(page, segments.groupBy { it.line }.toSortedMap().values.map { line ->
            LayoutLine.Words(line.mapIndexed { i, s ->
                LayoutWord(i + 1, s.ayah.surah, s.ayah.ayah, if (s.first) 1 else 2, glyph = "", charType = "word", textUthmani = null)
            })
        })
    }

    override fun ayahWords(ayah: AyahRef): List<String> = db.query(
        "SELECT text FROM search_ayahs WHERE surah = ? AND ayah = ?", listOf(ayah.surah, ayah.ayah),
    ) { it.string(0) }.firstOrNull()?.split(' ').orEmpty()
}

/** Where the ayahs of a page picture sit on screen, for touch and highlights: the picture fitted into [width] x [height]. */
class ImagePageGeometry(private val segments: List<ImagePageStore.Segment>, imageAspect: Float, width: Float, height: Float, inset: Float) {
    /** The picture, as large as fits, centred. [imageAspect] = its width / height. */
    val image: Box

    init {
        val room = maxOf(width - 2 * inset, 1f)
        val w = minOf(room, height * imageAspect)
        val h = w / imageAspect
        val left = (width - w) / 2
        val top = (height - h) / 2
        image = Box(left, top, left + w, top + h)
    }

    private fun place(b: Box) = Box(image.left + b.left * image.width, image.top + b.top * image.height,
        image.left + b.right * image.width, image.top + b.bottom * image.height)

    /** The ayah under (x, y); a gap on a line snaps to the nearest ayah of that line. Surah titles and margins give null. */
    fun ayahAt(x: Float, y: Float): AyahRef? {
        if (x < image.left - 8 || x > image.right + 8) return null
        return segments.map { it to place(it.box) }.filter { (_, b) -> y >= b.top && y < b.bottom }
            .minByOrNull { (_, b) -> if (x < b.left) b.left - x else maxOf(x - b.right, 0f) }?.first?.ayah
    }

    fun highlightRects(ayah: AyahRef): List<Box> = segments.filter { it.ayah == ayah }.map { place(it.box) }

    /** The line where [ayah] ends on this page, across the picture (for the bookmark ribbon). */
    fun markerRow(ayah: AyahRef): Box? =
        highlightRects(ayah).lastOrNull()?.let { Box(image.left, it.top, image.right, it.bottom) }
}
