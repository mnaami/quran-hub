package com.quranhub.app.audio

import androidx.media3.common.PlaybackException
import com.quranhub.app.data.AyahRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineLogicTest {
    private val counts = listOf(7, 286, 200)
    private fun file(item: RecitationItem) = if (item.isBasmala) "basmala" else "%03d%03d".format(item.ayah.surah, item.ayah.ayah)
    private fun at(surah: Int, ayah: Int) = PlaybackPosition(RecitationItem(AyahRef(surah, ayah)))

    @Test fun networkErrorsDependOnConnectivity() {
        val code = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
        assertEquals(PlaybackError.Offline, PlaybackErrors.kind(code, isOnline = false))
        assertEquals(PlaybackError.ServerUnreachable, PlaybackErrors.kind(code, isOnline = true))
        assertEquals(PlaybackError.Offline, PlaybackErrors.kind(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT, false))
    }

    @Test fun otherErrorsAreNotRetried() {
        val kind = PlaybackErrors.kind(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, isOnline = true)
        assertEquals(PlaybackError.Other, kind)
        assertFalse(PlaybackErrors.isNetwork(kind))
        assertTrue(PlaybackErrors.isNetwork(PlaybackError.Offline))
    }

    @Test fun prefetchTakesNextThreeAyat() {
        assertEquals(listOf("001002", "001003", "001004"), Prefetch.aheadFiles(PlaybackPlan(counts), at(1, 1), fileName = ::file))
    }

    @Test fun prefetchSkipsRepeatsOfTheSameFile() {
        val plan = PlaybackPlan(counts, RepeatOptions(ayahTimes = 3))
        assertEquals(listOf("001002", "001003", "001004"), Prefetch.aheadFiles(plan, at(1, 1), fileName = ::file))
    }

    @Test fun prefetchStopsAtPlanEnd() {
        val plan = PlaybackPlan(counts, RepeatOptions(range = AyahRef(1, 1) to AyahRef(1, 2)))
        assertEquals(listOf("001002"), Prefetch.aheadFiles(plan, at(1, 1), fileName = ::file))
    }

    @Test fun nextSurahOnlyAfterThreshold() {
        val plan = PlaybackPlan(counts)
        assertNull(Prefetch.nextSurah(plan, at(1, 3), 0.79))
        assertEquals(2, Prefetch.nextSurah(plan, at(1, 3), 0.8))
    }

    @Test fun nextSurahMustBeInThePlan() {
        val range = PlaybackPlan(counts, RepeatOptions(range = AyahRef(1, 1) to AyahRef(1, 7)))
        assertNull(Prefetch.nextSurah(range, at(1, 3), 0.9))
        val forever = PlaybackPlan(counts, RepeatOptions(ayahTimes = RepeatOptions.FOREVER))
        assertNull(Prefetch.nextSurah(forever, at(1, 3), 0.9))
    }

    @Test fun rangeFilesCoverTheRangeWithBasmala() {
        val plan = PlaybackPlan(counts, RepeatOptions(range = AyahRef(1, 7) to AyahRef(2, 2)))
        assertEquals(listOf("001007", "basmala", "002001", "002002"),
            Prefetch.rangeFiles(plan, plan.options.range!!, fileName = ::file))
    }

    @Test fun rangeFilesRespectTheLimit() {
        val plan = PlaybackPlan(counts)
        assertEquals(2, Prefetch.rangeFiles(plan, AyahRef(2, 2) to AyahRef(2, 200), limit = 2, fileName = ::file).size)
    }

    @Test fun rangeHeaderOnlyWithBytes() {
        assertNull(DownloadResume.rangeHeader(0))
        assertEquals("bytes=1024-", DownloadResume.rangeHeader(1024))
    }

    @Test fun resumeActions() {
        assertEquals(DownloadResume.Action.Append, DownloadResume.action(206, 100, 100))
        assertEquals(DownloadResume.Action.Restart, DownloadResume.action(206, 100, 50))
        assertEquals(DownloadResume.Action.Restart, DownloadResume.action(200, 100, null))
        assertEquals(DownloadResume.Action.Restart, DownloadResume.action(416, 100, null))
        assertEquals(DownloadResume.Action.Fail, DownloadResume.action(404, 100, null))
    }

    @Test fun parsesContentRange() {
        assertEquals(100L, DownloadResume.contentRangeStart("bytes 100-199/200"))
        assertNull(DownloadResume.contentRangeStart(null))
        assertNull(DownloadResume.contentRangeStart("bytes */200"))
    }

    @Test fun verifiesSize() {
        assertEquals(DownloadResume.Verdict.Complete, DownloadResume.verify(10, 10))
        assertEquals(DownloadResume.Verdict.Complete, DownloadResume.verify(10, null))
        assertEquals(DownloadResume.Verdict.Incomplete, DownloadResume.verify(5, 10))
        assertEquals(DownloadResume.Verdict.Corrupt, DownloadResume.verify(11, 10))
        assertEquals(DownloadResume.Verdict.Corrupt, DownloadResume.verify(0, 10))
    }

    @Test fun storageKeepsAMargin() {
        assertTrue(StorageCheck.hasRoom(100, 100 + StorageCheck.MARGIN_BYTES))
        assertFalse(StorageCheck.hasRoom(101, 100 + StorageCheck.MARGIN_BYTES))
    }

    @Test fun lowBitrateOnlyOnExpensiveNetworks() {
        val base = Reciter("r", "", "", com.quranhub.app.data.Riwayah.Hafs, "https://a/", 128, null)
        val low = base.copy(lowBitrateUrl = "https://low/")
        assertEquals("https://low/", AudioFiles.streamBase(low, expensive = true))
        assertEquals("https://a/", AudioFiles.streamBase(low, expensive = false))
        assertEquals("https://a/", AudioFiles.streamBase(base, expensive = true))
    }

    @Test fun keepsOnlyWholeFilesWithRoom() {
        val room = 1_000 + StorageCheck.MARGIN_BYTES
        assertTrue(KeepPlayed.canKeep(enabled = true, downloaded = false, length = 1_000, cached = 1_000, free = room))
        assertFalse(KeepPlayed.canKeep(enabled = false, downloaded = false, length = 1_000, cached = 1_000, free = room))
        assertFalse(KeepPlayed.canKeep(enabled = true, downloaded = true, length = 1_000, cached = 1_000, free = room))
        assertFalse(KeepPlayed.canKeep(enabled = true, downloaded = false, length = 1_000, cached = 999, free = room))
        assertFalse(KeepPlayed.canKeep(enabled = true, downloaded = false, length = null, cached = 1_000, free = room))
        assertFalse(KeepPlayed.canKeep(enabled = true, downloaded = false, length = 1_000, cached = 1_000, free = room - 1))
    }

    @Test fun onlyAShortMissingEndIsFetched() {
        assertTrue(KeepPlayed.isTailGap(154_771, 154_643)) // a 128-byte ID3v1 tag
        assertTrue(KeepPlayed.isTailGap(100_000, 100_000 - KeepPlayed.TAIL_GAP_BYTES))
        assertFalse(KeepPlayed.isTailGap(100_000, 100_000 - KeepPlayed.TAIL_GAP_BYTES - 1)) // left mid-way
        assertFalse(KeepPlayed.isTailGap(100_000, 100_000)) // already whole
        assertFalse(KeepPlayed.isTailGap(100_000, -1)) // nothing from the start
    }

    @Test fun aListenedSurahFileIsDownloadedWholeOnce() {
        val enough = KeepPlayed.SURAH_LISTEN_MS
        assertTrue(KeepPlayed.shouldDownloadSurah(enabled = true, surahFiles = true, listenedMs = enough, alreadyAsked = false))
        assertFalse(KeepPlayed.shouldDownloadSurah(enabled = true, surahFiles = true, listenedMs = enough - 1, alreadyAsked = false))
        assertFalse(KeepPlayed.shouldDownloadSurah(enabled = true, surahFiles = true, listenedMs = enough, alreadyAsked = true))
        assertFalse(KeepPlayed.shouldDownloadSurah(enabled = false, surahFiles = true, listenedMs = enough, alreadyAsked = false))
        assertFalse(KeepPlayed.shouldDownloadSurah(enabled = true, surahFiles = false, listenedMs = enough, alreadyAsked = false))
    }

    @Test fun keptCopyMustBeWhole() {
        assertTrue(KeepPlayed.isWhole(1_000, 1_000))
        assertFalse(KeepPlayed.isWhole(999, 1_000))
        assertFalse(KeepPlayed.isWhole(1_001, 1_000))
        assertFalse(KeepPlayed.isWhole(1_000, null))
        assertFalse(KeepPlayed.isWhole(0, 0))
    }

    @Test fun keepsAFileWhenThePlayerLeavesIt() {
        assertEquals("001001.mp3", KeepPlayed.leftFile("001001.mp3", "001002.mp3"))
        assertEquals("001007.mp3", KeepPlayed.leftFile("001007.mp3", null))
        assertNull(KeepPlayed.leftFile("002.mp3", "002.mp3"))
        assertNull(KeepPlayed.leftFile(null, "001001.mp3"))
    }
}
