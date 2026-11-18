package com.quranhub.app.audio

import com.quranhub.app.data.AyahRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Same cases as iOS PlaybackPlanTests. */
class PlaybackPlanTest {
    private val counts = listOf(7, 286, 200, 176, 120, 165, 206, 75, 129, 109)
    private fun a(s: Int, ayah: Int) = AyahRef(s, ayah)

    private fun run(plan: PlaybackPlan, from: AyahRef, limit: Int = 50): List<String> {
        val out = mutableListOf<String>()
        var p: PlaybackPosition? = plan.start(from)
        while (p != null && out.size < limit) {
            out += if (p.item.isBasmala) "b${p.item.ayah.surah}" else "${p.item.ayah.surah}:${p.item.ayah.ayah}"
            p = plan.next(p)
        }
        return out
    }

    @Test fun continuesIntoNextSurahWithBasmala() {
        val plan = PlaybackPlan(counts)
        assertEquals(listOf("1:6", "1:7", "b2", "2:1", "2:2"), run(plan, a(1, 6), 5))
        assertEquals(listOf("8:75", "9:1", "9:2"), run(plan, a(8, 75), 3))
        assertEquals(listOf("1:1"), run(plan, a(1, 1), 1))
    }

    @Test fun basmalaCanBeTurnedOff() {
        assertEquals(listOf("1:7", "2:1"), run(PlaybackPlan(counts, basmala = false), a(1, 7), 2))
    }

    @Test fun stopsAtTheEnd() {
        assertEquals(listOf("2:2", "2:3"), run(PlaybackPlan(listOf(7, 3)), a(2, 2)))
    }

    @Test fun ayahRepeat() {
        val plan = PlaybackPlan(counts, RepeatOptions(ayahTimes = 3))
        assertEquals(listOf("2:255", "2:255", "2:255", "2:256"), run(plan, a(2, 255), 4))
    }

    @Test fun rangeRepeat() {
        val plan = PlaybackPlan(counts, RepeatOptions(range = a(2, 1) to a(2, 3), rangeTimes = 2))
        assertEquals(listOf("b2", "2:1", "2:2", "2:3", "b2", "2:1", "2:2", "2:3"), run(plan, a(2, 1)))
    }

    @Test fun rangeAndAyahRepeat() {
        val plan = PlaybackPlan(counts, RepeatOptions(ayahTimes = 2, range = a(1, 6) to a(1, 7)), basmala = false)
        assertEquals(listOf("1:6", "1:6", "1:7", "1:7"), run(plan, a(1, 6)))
    }

    @Test fun foreverKeepsGoing() {
        val plan = PlaybackPlan(counts, RepeatOptions(range = a(1, 1) to a(1, 2), rangeTimes = RepeatOptions.FOREVER))
        assertEquals(7, run(plan, a(1, 1), 7).size)
    }

    @Test fun previousStaysInRange() {
        val plan = PlaybackPlan(counts)
        assertEquals(a(1, 7), plan.previous(plan.start(a(2, 1)))?.item?.ayah)
        assertNull(plan.previous(plan.start(a(1, 1))))
        val ranged = plan.copy(options = RepeatOptions(range = a(2, 5) to a(2, 9)))
        assertNull(ranged.previous(ranged.start(a(2, 5))))
    }

    @Test fun fileNamesAndReciterJson() {
        assertEquals("002255.mp3", Reciter.fileName(a(2, 255)))
        val reciters = Reciters.parse("""{"reciters":[
            {"id":"x","name_en":"X","name_ar":"س","riwayah":"hafs","base_url":"https://e.org/data/X","bitrate_kbps":128},
            {"id":"w","name_en":"W","name_ar":"و","riwayah":"warsh","base_url":"https://e.org/w/","basmala_file":null}]}""")
        assertEquals("https://e.org/data/X/", reciters[0].baseUrl)
        assertEquals("001001.mp3", reciters[0].basmalaFile)
        assertNull(reciters[1].basmalaFile)
    }
}

/** Same cases as iOS SwipeFollowTests. */
class SwipeFollowTest {
    private fun a(s: Int, ayah: Int) = AyahRef(s, ayah)
    private val page3 = listOf(SwipeFollow.PageAyah(a(2, 5), false)) + (6..16).map { SwipeFollow.PageAyah(a(2, it), true) }

    @Test fun userSwipeRestartsAtFirstAyahStartingOnThePage() =
        assertEquals(a(2, 6), SwipeFollow.restartAyah(page3, a(2, 255), enabled = true, autoTurn = false))

    @Test fun autoTurnNeverRestarts() = assertNull(SwipeFollow.restartAyah(page3, a(2, 255), enabled = true, autoTurn = true))

    @Test fun pageShowingThePlayingAyahKeepsGoing() {
        assertNull(SwipeFollow.restartAyah(page3, a(2, 5), enabled = true, autoTurn = false))
        assertNull(SwipeFollow.restartAyah(page3, a(2, 9), enabled = true, autoTurn = false))
    }

    @Test fun settingOff() = assertNull(SwipeFollow.restartAyah(page3, a(2, 255), enabled = false, autoTurn = false))

    @Test fun pageInsideOneLongAyah() =
        assertEquals(a(2, 282), SwipeFollow.restartAyah(listOf(SwipeFollow.PageAyah(a(2, 282), false)), a(2, 255), enabled = true, autoTurn = false))

    @Test fun nothingPlaying() = assertNull(SwipeFollow.restartAyah(page3, null, enabled = true, autoTurn = false))
}
