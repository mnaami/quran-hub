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
) {
    fun start(at: AyahRef, rangePass: Int = 1): PlaybackPosition {
        val withBasmala = basmala && at.ayah == 1 && at.surah != 1 && at.surah != 9
        return PlaybackPosition(RecitationItem(at, withBasmala), 1, rangePass)
    }

    fun next(after: PlaybackPosition): PlaybackPosition? {
        val ayah = after.item.ayah
        if (after.item.isBasmala) return PlaybackPosition(RecitationItem(ayah), 1, after.rangePass)
        if (after.ayahPlay < options.ayahTimes) return after.copy(ayahPlay = after.ayahPlay + 1)
        val following = following(ayah)
        val range = options.range
        if (range != null && (ayah >= range.second || following == null)) {
            if (after.rangePass >= options.rangeTimes) return null
            return start(range.first, after.rangePass + 1)
        }
        return following?.let { start(it, after.rangePass) }
    }

    fun previous(before: PlaybackPosition): PlaybackPosition? {
        val previous = preceding(before.item.ayah) ?: return null
        options.range?.let { if (previous < it.first) return null }
        return PlaybackPosition(RecitationItem(previous), 1, before.rangePass)
    }

    fun following(ayah: AyahRef): AyahRef? {
        if (ayah.surah !in 1..versesCount.size) return null
        if (ayah.ayah < versesCount[ayah.surah - 1]) return AyahRef(ayah.surah, ayah.ayah + 1)
        return if (ayah.surah < versesCount.size) AyahRef(ayah.surah + 1, 1) else null
    }

    fun preceding(ayah: AyahRef): AyahRef? {
        if (ayah.ayah > 1) return AyahRef(ayah.surah, ayah.ayah - 1)
        if (ayah.surah <= 1 || ayah.surah - 1 > versesCount.size) return null
        return AyahRef(ayah.surah - 1, versesCount[ayah.surah - 2])
    }
}
