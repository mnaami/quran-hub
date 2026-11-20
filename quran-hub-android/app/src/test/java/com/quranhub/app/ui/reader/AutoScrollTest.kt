package com.quranhub.app.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoScrollTest {
    @Test
    fun velocityIsLinesPerMinuteOfThePage() {
        // 1500 px page = 100 px a line; 6 lines a minute = 10 px a second.
        assertEquals(10f, AutoScroll.velocity(1500f, 6), 0.001f)
    }

    @Test
    fun stepsAreClampedAndCoarserWhenFast() {
        assertEquals(9, AutoScroll.step(8, 1))
        assertEquals(7, AutoScroll.step(8, -1))
        assertEquals(AutoScroll.MIN_SPEED, AutoScroll.step(AutoScroll.MIN_SPEED, -1))
        assertEquals(22, AutoScroll.step(20, 1))
        assertEquals(19, AutoScroll.step(20, -1))
        assertEquals(20, AutoScroll.step(22, -1))
        assertEquals(AutoScroll.MAX_SPEED, AutoScroll.step(AutoScroll.MAX_SPEED, 1))
    }

    @Test
    fun pageInViewSwitchesPastHalf() {
        assertEquals(5, AutoScroll.pageInView(4, 100, 1000))
        assertEquals(6, AutoScroll.pageInView(4, 600, 1000))
    }

    @Test
    fun zoomOffsetStaysInsideThePage() {
        assertEquals(500f, PageZoom.clampOffset(900f, 2f, 1000f), 0.001f)
        assertEquals(0f, PageZoom.clampOffset(50f, 1f, 1000f), 0.001f)
        assertEquals(PageZoom.MAX, PageZoom.clampScale(5f), 0.001f)
    }
}
