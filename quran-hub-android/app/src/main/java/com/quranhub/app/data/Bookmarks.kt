package com.quranhub.app.data

import java.io.File

/** A bookmarked ayah. It belongs to the riwayah, so every mushaf of that riwayah shows it; [page] is the page in [mushaf]. */
data class Bookmark(val ayah: AyahRef, val page: Int, val mushaf: Mushaf, val createdAt: Long) {
    val riwayah: Riwayah get() = mushaf.riwayah

    /** The bookmark's page in [target], whose data is [store]. */
    fun pageIn(target: Mushaf, store: MushafStore?): Int =
        if (target == mushaf) page else store?.pageOf(ayah) ?: page.coerceAtMost(target.pageCount)
}

/**
 * Bookmarks kept in a small text file (one per line), newest first.
 * Pure Kotlin so it is unit-testable; the UI observes [all] via a listener.
 */
class BookmarkStore(private val file: File?) {
    private val items = mutableListOf<Bookmark>()
    var onChange: (() -> Unit)? = null

    init {
        file?.takeIf { it.exists() }?.readLines()?.mapNotNullTo(items, ::decode)
        items.sortByDescending { it.createdAt }
    }

    /** All bookmarks for [riwayah], newest first (all riwayat when null). */
    fun all(riwayah: Riwayah? = null): List<Bookmark> = items.filter { riwayah == null || it.riwayah == riwayah }

    fun find(ayah: AyahRef, riwayah: Riwayah) = items.firstOrNull { it.ayah == ayah && it.riwayah == riwayah }

    fun isBookmarked(ayah: AyahRef, riwayah: Riwayah) = find(ayah, riwayah) != null

    fun add(ayah: AyahRef, page: Int, mushaf: Mushaf, at: Long = System.currentTimeMillis()): Bookmark {
        find(ayah, mushaf.riwayah)?.let { return it }
        return Bookmark(ayah, page, mushaf, at).also {
            items += it
            items.sortByDescending { b -> b.createdAt }
            save()
        }
    }

    fun remove(ayah: AyahRef, riwayah: Riwayah) {
        if (items.removeAll { it.ayah == ayah && it.riwayah == riwayah }) save()
    }

    /** Adds or removes; returns whether the ayah is bookmarked afterwards. */
    fun toggle(ayah: AyahRef, page: Int, mushaf: Mushaf): Boolean =
        if (isBookmarked(ayah, mushaf.riwayah)) { remove(ayah, mushaf.riwayah); false } else { add(ayah, page, mushaf); true }

    private fun save() {
        file?.let { f ->
            val tmp = File(f.path + ".tmp")
            tmp.writeText(items.joinToString("\n", transform = ::encode))
            tmp.renameTo(f)
        }
        onChange?.invoke()
    }

    companion object {
        /** `riwayah|surah|ayah|page|createdAt`, then `|mushaf` only for an edition other than the riwayah's own. */
        fun encode(b: Bookmark) = "${b.riwayah.name}|${b.ayah.surah}|${b.ayah.ayah}|${b.page}|${b.createdAt}" +
            if (b.mushaf == Mushaf.of(b.riwayah)) "" else "|${b.mushaf.name}"

        fun decode(line: String): Bookmark? {
            val p = line.split('|')
            if (p.size !in 5..6) return null
            val riwayah = runCatching { Riwayah.valueOf(p[0]) }.getOrNull() ?: return null
            val mushaf = if (p.size == 5) Mushaf.of(riwayah) else Mushaf.entries.firstOrNull { it.name == p[5] } ?: return null
            return Bookmark(AyahRef(p[1].toIntOrNull() ?: return null, p[2].toIntOrNull() ?: return null),
                p[3].toIntOrNull() ?: return null, mushaf, p[4].toLongOrNull() ?: return null)
        }
    }
}

object AyahText {
    /** "<Uthmani words> [surah:ayah]"; the reference follows Settings › Numbers via [locale]. */
    fun copyText(words: List<String>, ayah: AyahRef, locale: java.util.Locale = java.util.Locale.ROOT): String {
        val reference = "[${Digits.format(ayah.surah, locale)}:${Digits.format(ayah.ayah, locale)}]"
        val text = words.joinToString(" ")
        return if (text.isEmpty()) reference else "$text $reference"
    }
}
