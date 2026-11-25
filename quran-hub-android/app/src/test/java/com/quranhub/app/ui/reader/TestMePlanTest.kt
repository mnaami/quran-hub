package com.quranhub.app.ui.reader

import com.quranhub.app.data.AyahRef
import org.junit.Assert.assertEquals
import org.junit.Test

class TestMePlanTest {
    private val counts = mapOf(AyahRef(1, 1) to 4, AyahRef(1, 2) to 4, AyahRef(1, 3) to 2)

    @Test fun wordsFollowTheAyahsInOrder() {
        val words = TestMePlan.words(TestMePlan.range(1, 1, 3)) { counts.getValue(it) }
        assertEquals(10, words.size)
        assertEquals(WordKey(1, 1, 1), words.first())
        assertEquals(WordKey(1, 2, 1), words[4])
        assertEquals(WordKey(1, 3, 2), words.last())
    }

    @Test fun segmentsJoinConsecutiveAyahsOnly() {
        val ayahs = listOf(AyahRef(2, 3), AyahRef(2, 4), AyahRef(2, 9), AyahRef(3, 10), AyahRef(3, 11))
        assertEquals(listOf(Triple(2, 3, 4), Triple(2, 9, 9), Triple(3, 10, 11)), TestMePlan.segments(ayahs))
        assertEquals(emptyList<Triple<Int, Int, Int>>(), TestMePlan.segments(emptyList()))
    }

    @Test fun reviewTakesEachAyahWithAMistakeOnceInOrder() {
        val mistakes = listOf(WordKey(2, 9, 1), WordKey(2, 3, 5), WordKey(2, 9, 4), WordKey(1, 7, 2))
        assertEquals(listOf(AyahRef(1, 7), AyahRef(2, 3), AyahRef(2, 9)), TestMePlan.reviewAyahs(mistakes))
    }

    @Test fun revealingNeverGoesBack() {
        val words = TestMePlan.words(TestMePlan.range(1, 1, 3)) { counts.getValue(it) }
        val order = words.withIndex().associate { it.value to it.index }
        assertEquals(3, TestMePlan.revealedAfter(order, 0, WordKey(1, 1, 3)))
        // Repeating an earlier word keeps what is shown.
        assertEquals(6, TestMePlan.revealedAfter(order, 6, WordKey(1, 1, 2)))
        // A word outside the passage, or no lock, changes nothing.
        assertEquals(6, TestMePlan.revealedAfter(order, 6, WordKey(2, 1, 1)))
        assertEquals(6, TestMePlan.revealedAfter(order, 6, null))
        assertEquals(10, TestMePlan.revealedAfter(order, 6, WordKey(1, 3, 2)))
    }

    @Test fun fadeIsQuickAndCapped() {
        assertEquals(150, TestMePlan.fadeMillis(1))
        assertEquals(600, TestMePlan.fadeMillis(30))
    }
}
