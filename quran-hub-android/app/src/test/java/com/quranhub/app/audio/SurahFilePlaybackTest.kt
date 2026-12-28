package com.quranhub.app.audio

import com.quranhub.app.audio.SurahFilePlayback.Step
import com.quranhub.app.data.AyahRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Same cases as iOS SurahFilePlaybackTests. */
class SurahFilePlaybackTest {
    private val counts = listOf(3, 2, 2)
    /** Surah 1: three ayat after a 5 s basmala; surah 2: two ayat; surah 3 has no timings. */
    private val timings = SurahTimings(
        mapOf(
            1 to listOf(intArrayOf(5000, 8000), intArrayOf(8000, 12000), intArrayOf(12000, 15000)),
            2 to listOf(intArrayOf(4000, 6000), intArrayOf(6500, 9000)),
        ),
        untimed = listOf(3),
    )

    private fun a(s: Int, ayah: Int) = AyahRef(s, ayah)

    private fun plan(options: RepeatOptions = RepeatOptions()) =
        PlaybackPlan(counts, options, basmala = false, wholeSurahs = timings.untimedSurahs.filter { it <= 3 }.toSet())

    private fun step(p: PlaybackPosition, ms: Long, ended: Boolean = false, plan: PlaybackPlan = plan()) =
        SurahFilePlayback.step(p, ms, ended, plan, timings)

    @Test fun firstAyahStartsAtTheFileStartSoTheBasmalaIsHeard() {
        assertEquals(0L, SurahFilePlayback.startMs(plan().start(a(1, 1)), timings))
        assertEquals(8000L, SurahFilePlayback.startMs(plan().start(a(1, 2)), timings))
    }

    @Test fun advancesWithoutSeekingThroughContiguousAyat() {
        val p = plan().start(a(1, 1))
        assertEquals(Step.Keep, step(p, 7999))
        assertEquals(Step.Advance(plan().start(a(1, 2))), step(p, 8000))
    }

    @Test fun lastAyahRunsToTheFileEndThenLoadsTheNextSurah() {
        val p = plan().start(a(1, 3))
        assertEquals(Step.Keep, step(p, 20000))
        assertEquals(Step.Load(plan().start(a(2, 1)), 0), step(p, 20000, ended = true))
    }

    @Test fun ayahRepeatSeeksBackToTheAyahItself() {
        val plan = plan(RepeatOptions(ayahTimes = 2))
        val p = plan.start(a(1, 1))
        assertEquals(Step.Seek(PlaybackPosition(RecitationItem(a(1, 1)), ayahPlay = 2), 5000), step(p, 8000, plan = plan))
        assertEquals(Step.Advance(plan.start(a(1, 2))), step(p.copy(ayahPlay = 2), 8000, plan = plan))
    }

    @Test fun rangeRepeatSeeksToTheRangeStart() {
        val plan = plan(RepeatOptions(range = a(2, 1) to a(2, 2), rangeTimes = 2))
        assertEquals(Step.Load(plan.start(a(2, 1), rangePass = 2), 0), step(plan.start(a(2, 2)), 9000, ended = true, plan = plan))
        val mid = PlaybackPlan(counts, RepeatOptions(range = a(1, 1) to a(1, 2), rangeTimes = 2), basmala = false)
        assertEquals(Step.Seek(mid.start(a(1, 1), rangePass = 2), 0), step(mid.start(a(1, 2)), 12000, plan = mid))
    }

    @Test fun untimedSurahPlaysWholeAndEndsThePlan() {
        val plan = plan()
        assertEquals(a(3, 1), plan.start(a(3, 2)).item.ayah)
        val p = plan.start(a(3, 1))
        assertNull(SurahFilePlayback.endMs(p, timings))
        assertEquals(Step.Keep, step(p, 999_999))
        assertEquals(Step.End, step(p, 999_999, ended = true))
        assertEquals(a(3, 1), plan.preceding(a(4, 1)))
        assertEquals(a(3, 1), plan.following(a(2, 2)))
    }

    @Test fun surahFileNames() {
        val r = Reciter("x", "X", "X", com.quranhub.app.data.Riwayah.Warsh, "https://e/", 96, null, surahFiles = true)
        assertEquals("002.mp3", r.fileName(RecitationItem(a(2, 255))))
        assertEquals(listOf("067.mp3"), AudioDownloads.files(r, 67, 31))
    }

    // VBR files, opened at an ayah's byte

    @Test fun vbrFileOpensAtTheAyahsPoint() {
        val vbr = SurahTimings.parse("""{"surahs":{"1":[[5000,8000],[8000,12000]],"2":[[4000,6000]]},"untimed":[],"points":{"1":[[900,4900],[2000,7920]]}}""")
        assertEquals(SurahTimings.Opening(0, 0), vbr.opening(1, 0))
        assertEquals(SurahTimings.Opening(900, 4900), vbr.opening(1, 5000))
        assertEquals(SurahTimings.Opening(2000, 7920), vbr.opening(1, 8000))
        assertEquals("inside an ayah: its start", SurahTimings.Opening(2000, 7920), vbr.opening(1, 11000))
        assertEquals("no points: seek as usual", null, vbr.opening(2, 4000))
    }

    @Test fun offsetTravelsInTheUriFragment() {
        assertEquals("https://x/002.mp3", AudioOffset.uri("https://x/002.mp3", 0))
        assertEquals("https://x/002.mp3#from=81234", AudioOffset.uri("https://x/002.mp3", 81234))
        assertEquals(81234L, AudioOffset.byte("from=81234"))
        assertEquals(null, AudioOffset.byte(null))
    }

    @Test fun oddlyNamedSurahFile() {
        val json = """{"reciters":[{"id":"k","name_en":"K","name_ar":"K","riwayah":"hafs","base_url":"https://x/","mode":"surah","file_map":{"099":"99"}}]}"""
        val reciter = Reciters.parse(json).single()
        assertEquals("99.mp3", reciter.fileName(RecitationItem(AyahRef(99, 1))))
        assertEquals("098.mp3", reciter.fileName(RecitationItem(AyahRef(98, 1))))
    }
}
