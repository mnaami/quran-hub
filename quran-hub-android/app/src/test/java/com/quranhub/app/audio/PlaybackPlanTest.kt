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

    @Test fun pageRangeAcrossTwoSurahsRepeats() {
        val plan = PlaybackPlan(counts, RepeatOptions(range = a(1, 6) to a(2, 2), rangeTimes = 2))
        assertEquals(listOf("1:6", "1:7", "b2", "2:1", "2:2", "1:6", "1:7", "b2", "2:1", "2:2"), run(plan, a(1, 6)))
    }

    @Test fun rangeInWholePlayedSurahRepeatsTheSurah() {
        val plan = PlaybackPlan(counts, RepeatOptions(range = a(2, 6) to a(2, 16), rangeTimes = 3), wholeSurahs = setOf(2))
        assertEquals(listOf("b2", "2:1", "b2", "2:1", "b2", "2:1"), run(plan, a(2, 6)))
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

/** Same cases as iOS SwipeSequenceTests: a fake mushaf of 6 pages, 3 ayat each, in surah 2. */
class SwipeSequenceTest {
    private fun a(n: Int) = AyahRef(2, n)
    private fun pageOf(ayah: AyahRef) = (ayah.ayah - 1) / 3 + 1
    private fun onPage(page: Int) = (1..3).map { SwipeFollow.PageAyah(a((page - 1) * 3 + it), true) }

    /** Reader page, playing ayah and the user-detached flag, as the reader applies the rules. */
    private inner class Sim {
        var page = 1
        var playing: AyahRef? = null
        var detached = false
        val pages = mutableListOf<Int>()

        fun ayahChanged(to: AyahRef, scrolling: Boolean = false) {
            playing = to
            if (SwipeFollow.shouldFollow(pageOf(to) == page, detached, scrolling)) { page = pageOf(to); pages += page }
        }

        /** The user drags to [page] (no settle yet). */
        fun drag(to: Int) { detached = true; page = to; pages += page }

        /** The pager settles after a drag; 400 ms later the swipe restart runs. */
        fun settle(followSwipes: Boolean = true) {
            playing?.let { if (pageOf(it) == page) detached = false }
            SwipeFollow.restartAyah(onPage(page), playing, followSwipes, autoTurn = false)?.let { playing = it; detached = false }
        }
    }

    @Test fun idleFollowsAcrossThreePageBoundaries() {
        val sim = Sim()
        for (n in 1..10) sim.ayahChanged(a(n))
        assertEquals(listOf(2, 3, 4), sim.pages)
        assertEquals(4, sim.page)
    }

    @Test fun pageTurnInterruptedThenIdleStillFollows() {
        // The screen went off mid-turn: the reader stayed on page 1 while 2:4 (page 2) played.
        val sim = Sim()
        sim.ayahChanged(a(3)); sim.playing = a(4)
        sim.ayahChanged(a(5))
        assertEquals(2, sim.page)
    }

    @Test fun fastMultiSwipeWithLateAyahEventsEndsOnLastPage() {
        val sim = Sim()
        sim.ayahChanged(a(1))
        for (page in 2..4) { sim.drag(page); sim.ayahChanged(a(page), scrolling = page == 3) }
        sim.ayahChanged(a(4))
        sim.drag(5); sim.settle()
        assertEquals(5, sim.page)
        assertEquals(a(13), sim.playing)
        assertEquals(listOf(2, 3, 4, 5), sim.pages)
    }

    @Test fun multiSwipeThenIdleFollowsAgain() {
        val sim = Sim()
        sim.ayahChanged(a(1))
        sim.drag(2); sim.drag(3); sim.settle()
        assertEquals(a(7), sim.playing)
        for (n in 8..13) sim.ayahChanged(a(n))
        assertEquals(5, sim.page)
    }

    @Test fun settingOffStaysWhereTheUserWent() {
        val sim = Sim()
        sim.ayahChanged(a(1))
        sim.drag(4); sim.settle(followSwipes = false)
        sim.ayahChanged(a(2)); sim.ayahChanged(a(4))
        assertEquals(4, sim.page)
        // Back on the playing page: following resumes.
        sim.drag(2); sim.settle(followSwipes = false)
        sim.ayahChanged(a(7))
        assertEquals(3, sim.page)
    }
}

/** Same cases as iOS SpeedControlTests. */
class SpeedControlTest {
    @Test fun snapsToStepsAndRange() {
        assertEquals(1.07f, com.quranhub.app.ui.audio.snapSpeed(1.072f), 0.0001f)
        assertEquals(0.5f, com.quranhub.app.ui.audio.snapSpeed(0.3f), 0.0001f)
        assertEquals(2f, com.quranhub.app.ui.audio.snapSpeed(2.4f), 0.0001f)
        assertEquals(1.02f, com.quranhub.app.ui.audio.snapSpeed(1.02f), 0.0001f)
        assertEquals(0.01f, com.quranhub.app.ui.audio.nudgeStep(0), 0.0001f)
        assertEquals(0.05f, com.quranhub.app.ui.audio.nudgeStep(20), 0.0001f)
        assertEquals(com.quranhub.app.ui.audio.speedTick(1.03f), com.quranhub.app.ui.audio.speedTick(1.07f))
    }

    @Test fun labelFollowsTheDigits() {
        assertEquals("1.07×", com.quranhub.app.ui.audio.speedLabel(1.07f, java.util.Locale.ENGLISH))
        assertEquals("1.00×", com.quranhub.app.ui.audio.speedLabel(1f, java.util.Locale.ENGLISH))
    }
}
