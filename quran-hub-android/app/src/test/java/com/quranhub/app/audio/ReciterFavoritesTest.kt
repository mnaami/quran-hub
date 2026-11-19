package com.quranhub.app.audio

import org.junit.Assert.assertEquals
import org.junit.Test

/** Same cases as iOS ReciterFavoritesTests. */
class ReciterFavoritesTest {
    private val ids = listOf("a", "b", "c", "d", "e")

    @Test fun favoritesComeFirstInBundledOrder() {
        assertEquals(listOf("b", "d", "a", "c", "e"), Reciters.favoritesFirst(ids, setOf("d", "b")) { it })
        assertEquals(ids, Reciters.favoritesFirst(ids, emptySet()) { it })
        // A favourite of the other riwayah is not in this list and changes nothing.
        assertEquals(ids, Reciters.favoritesFirst(ids, setOf("warsh_x")) { it })
    }
}
