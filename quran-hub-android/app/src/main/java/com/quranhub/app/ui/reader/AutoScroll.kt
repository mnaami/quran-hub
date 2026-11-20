package com.quranhub.app.ui.reader

/**
 * Auto-scroll reading: the pages form one vertical strip that drifts up at a speed the reader
 * sets in mushaf lines per minute (each page has 15 lines), so the pace stays the same whatever
 * the screen size or zoom. Same numbers as iOS.
 */
object AutoScroll {
    const val LINES_PER_PAGE = 15
    const val MIN_SPEED = 2
    const val MAX_SPEED = 40
    const val DEFAULT_SPEED = 8

    /** How far the strip moves each second for a page [pageHeight] tall (any unit). */
    fun velocity(pageHeight: Float, linesPerMinute: Int): Float =
        pageHeight / LINES_PER_PAGE * linesPerMinute / 60f

    /** One step slower (-1) or faster (+1); bigger steps at higher speeds. */
    fun step(speed: Int, direction: Int): Int {
        val size = if (speed + (if (direction > 0) 0 else -1) >= 20) 2 else 1
        return (speed + direction * size).coerceIn(MIN_SPEED, MAX_SPEED)
    }

    /** The page mostly on screen: the top one until it is more than half scrolled away. */
    fun pageInView(firstIndex: Int, offsetInFirst: Int, pageHeight: Int): Int =
        firstIndex + 1 + if (pageHeight > 0 && offsetInFirst * 2 > pageHeight) 1 else 0
}

/** Pinch zoom on mushaf pages. */
object PageZoom {
    const val MAX = 3f

    fun clampScale(scale: Float): Float = scale.coerceIn(1f, MAX)

    /** Pan offset kept so the zoomed page still covers its box (no empty edges). */
    fun clampOffset(offset: Float, scale: Float, size: Float): Float {
        val limit = (size * (scale - 1f)) / 2f
        return offset.coerceIn(-limit, limit)
    }
}
