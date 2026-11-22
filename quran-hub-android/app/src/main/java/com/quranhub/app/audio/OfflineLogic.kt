package com.quranhub.app.audio

import androidx.media3.common.PlaybackException
import com.quranhub.app.data.AyahRef

/** Why recitation stopped. Same cases as iOS PlaybackError. */
enum class PlaybackError { Offline, ServerUnreachable, Other }

object PlaybackErrors {
    /** Maps a Media3 error code; a network failure is [PlaybackError.Offline] only without a network. */
    fun kind(errorCode: Int, isOnline: Boolean): PlaybackError = when (errorCode) {
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_TIMEOUT ->
            if (isOnline) PlaybackError.ServerUnreachable else PlaybackError.Offline
        else -> PlaybackError.Other
    }

    /** Worth retrying by itself: the audio is fine, the connection wasn't. */
    fun isNetwork(error: PlaybackError?) = error == PlaybackError.Offline || error == PlaybackError.ServerUnreachable
}

/** Which files to fetch ahead of the player. Pure; same rules as iOS Prefetch. */
object Prefetch {
    const val AYAT_AHEAD = 3
    const val SURAH_THRESHOLD = 0.8
    /** A long custom range is fetched only this far, so a repeat can't start a huge download. */
    const val RANGE_FILE_LIMIT = 300

    /** The next [count] different files after [from] in plan order (repeats of a file count once). */
    fun aheadFiles(
        plan: PlaybackPlan, from: PlaybackPosition, count: Int = AYAT_AHEAD, fileName: (RecitationItem) -> String,
    ): List<String> {
        val current = fileName(from.item)
        val out = LinkedHashSet<String>()
        var position: PlaybackPosition = from
        // Ayah repeats walk over the same file: skip them instead of stepping through each play.
        repeat(count * 4 + 8) {
            if (out.size >= count) return out.toList()
            val skipped = if (position.item.isBasmala || plan.options.ayahTimes == RepeatOptions.FOREVER) position
            else position.copy(ayahPlay = maxOf(position.ayahPlay, plan.options.ayahTimes))
            val next = plan.next(skipped) ?: return out.toList()
            val file = fileName(next.item)
            if (file != current) out += file
            position = next
        }
        return out.toList()
    }

    /** The surah that plays after [position]'s once [fraction] of its file is played, or null. */
    fun nextSurah(plan: PlaybackPlan, position: PlaybackPosition, fraction: Double): Int? {
        if (fraction < SURAH_THRESHOLD || plan.options.ayahTimes == RepeatOptions.FOREVER) return null
        val surah = position.item.ayah.surah
        if (surah !in 1..plan.versesCount.size) return null
        val lastAyah = if (surah in plan.wholeSurahs) 1 else plan.versesCount[surah - 1]
        val last = PlaybackPosition(RecitationItem(AyahRef(surah, lastAyah)), plan.options.ayahTimes, position.rangePass)
        return plan.next(last)?.item?.ayah?.surah?.takeIf { it != surah }
    }

    /** Every file of the repeat [range], first to last, at most [limit]. */
    fun rangeFiles(
        plan: PlaybackPlan, range: Pair<AyahRef, AyahRef>, limit: Int = RANGE_FILE_LIMIT, fileName: (RecitationItem) -> String,
    ): List<String> {
        val out = LinkedHashSet<String>()
        var ayah: AyahRef? = range.first
        while (ayah != null && ayah <= range.second && out.size < limit) {
            val start = plan.start(ayah)
            out += fileName(start.item)
            out += fileName(RecitationItem(start.item.ayah))
            ayah = plan.following(start.item.ayah)
        }
        return out.take(limit)
    }
}

/** Resuming a partial download with HTTP Range. Pure; same rules as iOS DownloadResume. */
object DownloadResume {
    enum class Action { Append, Restart, Fail }
    enum class Verdict { Complete, Incomplete, Corrupt }

    fun rangeHeader(have: Long): String? = if (have > 0) "bytes=$have-" else null

    /** What to do with the [have] bytes on disk, given the response. */
    fun action(code: Int, have: Long, contentRangeStart: Long?): Action = when (code) {
        200 -> Action.Restart
        206 -> if (contentRangeStart == have) Action.Append else Action.Restart
        416 -> Action.Restart // The part is longer than the file: start over.
        else -> Action.Fail
    }

    /** "bytes 100-199/200" -> 100. */
    fun contentRangeStart(header: String?): Long? =
        header?.trim()?.removePrefix("bytes")?.trim()?.substringBefore('-')?.toLongOrNull()

    /** Compares the finished file with the size the server promised (null: it didn't say). */
    fun verify(size: Long, expected: Long?): Verdict = when {
        size <= 0 -> Verdict.Corrupt
        expected == null || expected <= 0 || size == expected -> Verdict.Complete
        size < expected -> Verdict.Incomplete
        else -> Verdict.Corrupt
    }
}

object StorageCheck {
    /** Kept free after a download, so the phone isn't left full. */
    const val MARGIN_BYTES = 100L * 1024 * 1024

    fun hasRoom(needed: Long, free: Long) = free - needed >= MARGIN_BYTES

    /** About 20 hours of murattal recitation in all. */
    fun wholeQuranBytes(kbps: Int): Long = kbps * 1000L / 8 * 3600 * 20
}
