package com.quranhub.app.ui.reader

import com.quranhub.app.data.AyahRef

/** Pure rules behind Test me (unit tested): which words are hidden, how they come back, what to review. */
object TestMePlan {
    /** The passage's words in reciting order; [count] is an ayah's number of words (page-layout numbering). */
    fun words(ayahs: List<AyahRef>, count: (AyahRef) -> Int): List<WordKey> =
        ayahs.flatMap { a -> (1..count(a)).map { WordKey(a.surah, a.ayah, it) } }

    /** Ayahs [from]..[to] of [surah]. */
    fun range(surah: Int, from: Int, to: Int): List<AyahRef> = (from..to).map { AyahRef(surah, it) }

    /** Runs of consecutive ayahs, one listening take each: (surah, from ayah, to ayah). */
    fun segments(ayahs: List<AyahRef>): List<Triple<Int, Int, Int>> {
        val out = mutableListOf<Triple<Int, Int, Int>>()
        for (a in ayahs) {
            val last = out.lastOrNull()
            if (last != null && last.first == a.surah && last.third + 1 == a.ayah) out[out.size - 1] = last.copy(third = a.ayah)
            else out += Triple(a.surah, a.ayah, a.ayah)
        }
        return out
    }

    /** The ayahs to go over again: each one with a mistake, once, in mushaf order. */
    fun reviewAyahs(mistakes: Collection<WordKey>): List<AyahRef> =
        mistakes.map { AyahRef(it.surah, it.ayah) }.distinct().sortedWith(compareBy({ it.surah }, { it.ayah }))

    /**
     * Words shown after the tracker locks on [current]: that word and every earlier one. Never goes back, so a
     * tracker that jumps back (the reciter repeating) leaves the revealed words as they are.
     */
    fun revealedAfter(order: Map<WordKey, Int>, revealed: Int, current: WordKey?): Int {
        val index = current?.let { order[it] } ?: return revealed
        return maxOf(revealed, index + 1)
    }

    /**
     * Whether a word the tracker locked on counts in Test me. Only the expected ayah (the one holding the next
     * hidden word) is listened for, so a word that also occurs elsewhere in the Quran, or further on in the
     * passage, never reveals words or turns the page. The opening [LEAD] words of the ayah after it count too, so
     * a last word the tracker missed does not stop the test.
     */
    fun accepts(words: List<WordKey>, revealed: Int, current: WordKey?): Boolean {
        if (current == null) return false
        val next = words.getOrNull(revealed) ?: return false
        if (current.surah == next.surah && current.ayah == next.ayah) return true
        val following = words.drop(revealed).firstOrNull { it.surah != next.surah || it.ayah != next.ayah } ?: return false
        return current.surah == following.surah && current.ayah == following.ayah && current.word <= LEAD
    }

    const val LEAD = 2

    /** The best of the tracker's [candidates] (best first) that [accepts] takes, or null. */
    fun firstAccepted(words: List<WordKey>, revealed: Int, candidates: List<WordKey>): WordKey? =
        candidates.firstOrNull { accepts(words, revealed, it) }

    /** How long the words fade in: about 150 ms a word, at most 600 ms however many come back at once. */
    fun fadeMillis(words: Int): Int = (words * 150).coerceIn(0, 600)
}
