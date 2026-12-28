package com.quranhub.app.audio

import com.quranhub.app.data.AyahRef

/** Mushaf order for ayat. */
operator fun AyahRef.compareTo(other: AyahRef): Int = compareValuesBy(this, other, { it.surah }, { it.ayah })

/** An ayah, or the basmala recited before a surah's first ayah. */
data class RecitationItem(val ayah: AyahRef, val isBasmala: Boolean = false)

/** Restart recitation when the reader settles on another page (Settings › Audio). Same rules as iOS. */
object SwipeFollow {
    /** An ayah with words on a page; [starts] when its first word is on that page. */
    data class PageAyah(val ayah: AyahRef, val starts: Boolean)

    /**
     * The ayah to restart from after the reader settled on a page showing [onPage] (in page
     * order), or null to keep reciting. [autoTurn]: the player turned the page to follow the
     * recitation, never a reason to restart.
     */
    /**
     * Turn the reader to the new playing ayah's page? Yes unless the user dragged the reader
     * away from the recitation ([userDetached], cleared once the reader rests on the playing
     * page again) or is dragging now: a user who swiped elsewhere is never pulled back.
     */
    fun shouldFollow(pageShowsAyah: Boolean, userDetached: Boolean, userScrolling: Boolean) =
        !pageShowsAyah && !userDetached && !userScrolling

    fun restartAyah(onPage: List<PageAyah>, playing: AyahRef?, enabled: Boolean, autoTurn: Boolean): AyahRef? {
        if (!enabled || autoTurn || playing == null || onPage.isEmpty()) return null
        if (onPage.any { it.ayah == playing }) return null
        return (onPage.firstOrNull { it.starts } ?: onPage.first()).ayah
    }
}

/** Repeat settings. [range] null = from the start ayah to the end of the mushaf. */
data class RepeatOptions(
    val ayahTimes: Int = 1,
    val range: Pair<AyahRef, AyahRef>? = null,
    val rangeTimes: Int = 1,
    /** The range was chosen as "this page" (a one-page surah's range is also "this surah"). */
    val rangeIsPage: Boolean = false,
) {
    companion object { const val FOREVER = Int.MAX_VALUE }
}

/** The item playing, how many times this ayah has played, and the pass over the range. */
data class PlaybackPosition(val item: RecitationItem, val ayahPlay: Int = 1, val rangePass: Int = 1)

/**
 * What plays next: ayah order across surahs, the basmala before each surah (not 1 or 9),
 * ayah and range repeats. Pure; same rules as iOS PlaybackPlan.
 */
data class PlaybackPlan(
    /** Ayat per surah, index 0 = surah 1 (the riwayah's own count). */
    val versesCount: List<Int>,
    val options: RepeatOptions = RepeatOptions(),
    val basmala: Boolean = true,
    /** Surahs played as one piece from their ayah 1 (surah files without usable ayah timings). */
    val wholeSurahs: Set<Int> = emptySet(),
) {
    fun start(at: AyahRef, rangePass: Int = 1): PlaybackPosition {
        @Suppress("NAME_SHADOWING") val at = if (at.surah in wholeSurahs) AyahRef(at.surah, 1) else at
        val withBasmala = basmala && at.ayah == 1 && at.surah != 1 && at.surah != 9
        return PlaybackPosition(RecitationItem(at, withBasmala), 1, rangePass)
    }

    fun next(after: PlaybackPosition): PlaybackPosition? {
        val ayah = after.item.ayah
        if (after.item.isBasmala) return PlaybackPosition(RecitationItem(ayah), 1, after.rangePass)
        if (after.ayahPlay < options.ayahTimes) return after.copy(ayahPlay = after.ayahPlay + 1)
        val following = following(ayah)
        val range = options.range
        if (range != null && (reachedEnd(range, ayah) || following == null)) {
            if (after.rangePass >= options.rangeTimes) return null
            return start(range.first, after.rangePass + 1)
        }
        return following?.let { start(it, after.rangePass) }
    }

    /** [ayah] is the range's last ayah, or a whole-played surah holding it (its file just ended). */
    private fun reachedEnd(range: Pair<AyahRef, AyahRef>, ayah: AyahRef) =
        ayah >= range.second || (ayah.surah in wholeSurahs && range.second.surah == ayah.surah)

    fun previous(before: PlaybackPosition): PlaybackPosition? {
        val previous = preceding(before.item.ayah) ?: return null
        options.range?.let { if (previous < it.first) return null }
        return PlaybackPosition(RecitationItem(previous), 1, before.rangePass)
    }

    fun following(ayah: AyahRef): AyahRef? {
        if (ayah.surah !in 1..versesCount.size) return null
        if (ayah.ayah < versesCount[ayah.surah - 1] && ayah.surah !in wholeSurahs) return AyahRef(ayah.surah, ayah.ayah + 1)
        return if (ayah.surah < versesCount.size) AyahRef(ayah.surah + 1, 1) else null
    }

    fun preceding(ayah: AyahRef): AyahRef? {
        if (ayah.ayah > 1 && ayah.surah !in wholeSurahs) return AyahRef(ayah.surah, ayah.ayah - 1)
        if (ayah.surah <= 1 || ayah.surah - 1 > versesCount.size) return null
        val surah = ayah.surah - 1
        return AyahRef(surah, if (surah in wholeSurahs) 1 else versesCount[surah - 1])
    }
}

/**
 * Where each ayah is in a reciter's surah files: [start, end] ms from the file start
 * (quran-hub-data/scripts/fetch_timings.py). Surahs in [untimed] (or missing) have no usable
 * timings: they play whole, with no ayah highlighted. Same as iOS SurahTimings.
 * [points] (VBR files only, fetch_qua_timings.py): [byte, ms] of an MP3 frame just before each ayah,
 * where the file is opened instead of seeking.
 */
class SurahTimings(
    private val surahs: Map<Int, List<IntArray>>,
    val untimed: List<Int> = emptyList(),
    private val points: Map<Int, List<IntArray>> = emptyMap(),
) {
    /** Where to open a file so that it plays from [ms] (its time at [byte]). */
    data class Opening(val byte: Long, val ms: Long)

    /** The last point at or before the ayah heard at [ms]; null when the file can be seeked. */
    fun opening(surah: Int, ms: Long): Opening? {
        val list = points[surah] ?: return null
        val segments = surahs[surah] ?: return null
        val index = segments.indexOfLast { it[0] <= ms }
        return if (ms <= 0 || index < 0) Opening(0, 0) else Opening(list[index][0].toLong(), list[index][1].toLong())
    }


    /** [start, end] ms of each ayah of [surah] (index 0 = ayah 1), or null if untimed. */
    fun segments(surah: Int): List<IntArray>? = surahs[surah]

    fun isTimed(surah: Int) = surahs.containsKey(surah)

    /** Surahs to play whole. */
    val untimedSurahs: Set<Int> get() = (1..114).filterNot { isTimed(it) }.toSet()

    companion object {
        /** Parses timing JSON: {"surahs": {"1": [[start, end], ...]}, "untimed": [26, ...]}. */
        fun parse(json: String): SurahTimings {
            val o = org.json.JSONObject(json)
            fun pairs(s: org.json.JSONObject) = s.keys().asSequence().associate { key ->
                val array = s.getJSONArray(key)
                key.toInt() to (0 until array.length()).map { i ->
                    array.getJSONArray(i).let { intArrayOf(it.getInt(0), it.getInt(1)) }
                }
            }
            val u = o.optJSONArray("untimed")
            return SurahTimings(
                pairs(o.getJSONObject("surahs")),
                (0 until (u?.length() ?: 0)).map { u!!.getInt(it) },
                o.optJSONObject("points")?.let { pairs(it) }.orEmpty(),
            )
        }
    }
}

/**
 * Playing ayat out of one file per surah: when to move on, and where to seek. Pure; the
 * controller asks [step] on every time tick and at the file end. Same rules as iOS.
 */
object SurahFilePlayback {
    sealed interface Step {
        /** Keep playing. */
        data object Keep : Step
        /** The next ayah follows on in the file: just move the position (gapless). */
        data class Advance(val position: PlaybackPosition) : Step
        /** Seek in the same file (ayah repeat, range repeat). */
        data class Seek(val position: PlaybackPosition, val ms: Long) : Step
        /** Open another surah's file at [ms]. */
        data class Load(val position: PlaybackPosition, val ms: Long) : Step
        /** End of the plan. */
        data object End : Step
    }

    /** Where [position] starts in its file; a surah's first ayah from 0 so its basmala is heard. */
    fun startMs(position: PlaybackPosition, timings: SurahTimings): Long {
        val ayah = position.item.ayah
        val segments = timings.segments(ayah.surah) ?: return 0
        if (ayah.ayah !in 1..segments.size) return 0
        if (ayah.ayah == 1 && position.ayahPlay == 1) return 0
        return segments[ayah.ayah - 1][0].toLong()
    }

    /** Where [position] ends, or null to play to the end of the file (last ayah, untimed surah). */
    fun endMs(position: PlaybackPosition, timings: SurahTimings): Long? {
        val ayah = position.item.ayah
        val segments = timings.segments(ayah.surah) ?: return null
        if (ayah.ayah !in 1..segments.size || ayah.ayah == segments.size) return null
        return segments[ayah.ayah - 1][1].toLong()
    }

    fun step(position: PlaybackPosition, timeMs: Long, fileEnded: Boolean, plan: PlaybackPlan, timings: SurahTimings): Step {
        if (!fileEnded) {
            val end = endMs(position, timings) ?: return Step.Keep
            if (timeMs < end) return Step.Keep
        }
        val next = plan.next(position) ?: return Step.End
        val current = position.item.ayah
        val ayah = next.item.ayah
        if (ayah.surah == current.surah && !fileEnded) {
            if (next.ayahPlay == 1 && ayah.ayah == current.ayah + 1) return Step.Advance(next)
            return Step.Seek(next, startMs(next, timings))
        }
        return Step.Load(next, startMs(next, timings))
    }
}
