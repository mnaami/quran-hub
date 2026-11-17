package com.quranhub.app.data

import java.io.File

data class Bookmark(val ayah: AyahRef, val page: Int, val riwayah: Riwayah, val createdAt: Long)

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

    fun add(ayah: AyahRef, page: Int, riwayah: Riwayah, at: Long = System.currentTimeMillis()): Bookmark {
        find(ayah, riwayah)?.let { return it }
        return Bookmark(ayah, page, riwayah, at).also {
            items += it
            items.sortByDescending { b -> b.createdAt }
            save()
        }
    }

    fun remove(ayah: AyahRef, riwayah: Riwayah) {
        if (items.removeAll { it.ayah == ayah && it.riwayah == riwayah }) save()
    }

    /** Adds or removes; returns whether the ayah is bookmarked afterwards. */
    fun toggle(ayah: AyahRef, page: Int, riwayah: Riwayah): Boolean =
        if (isBookmarked(ayah, riwayah)) { remove(ayah, riwayah); false } else { add(ayah, page, riwayah); true }

    private fun save() {
        file?.let { f ->
            val tmp = File(f.path + ".tmp")
            tmp.writeText(items.joinToString("\n", transform = ::encode))
            tmp.renameTo(f)
        }
        onChange?.invoke()
    }

    companion object {
        fun encode(b: Bookmark) = "${b.riwayah.name}|${b.ayah.surah}|${b.ayah.ayah}|${b.page}|${b.createdAt}"

        fun decode(line: String): Bookmark? {
            val p = line.split('|')
            if (p.size != 5) return null
            val riwayah = runCatching { Riwayah.valueOf(p[0]) }.getOrNull() ?: return null
            return Bookmark(AyahRef(p[1].toIntOrNull() ?: return null, p[2].toIntOrNull() ?: return null),
                p[3].toIntOrNull() ?: return null, riwayah, p[4].toLongOrNull() ?: return null)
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
