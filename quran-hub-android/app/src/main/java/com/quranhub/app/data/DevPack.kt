package com.quranhub.app.data

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.os.Build
import android.util.LruCache
import java.io.File

/**
 * DEV/PROTOTYPE ONLY packs in `assets/devpack/` (see assets/devpack/README.md):
 * Hafs (full pack from scripts/install_devpack.sh, else the pages 1-3 sample)
 * and Warsh (same), plus the fonts and the bookmark store.
 */
class DevPack private constructor(private val context: Context) {
    val hafs: LayoutStore? = openDb("hafs_layout")?.let { runCatching { LayoutStore(it) }.getOrNull() }
    val warsh: WarshStore? = openDb("warsh_text")?.let { db ->
        runCatching { WarshStore(db, hafs?.surahs?.associate { it.number to it.translatedName }.orEmpty()) }.getOrNull()
    }
    val bookmarks = BookmarkStore(File(context.filesDir, "bookmarks.txt"))

    private val pageFonts = LruCache<Int, Typeface>(40)

    fun store(riwayah: Riwayah): MushafStore? = when (riwayah) {
        Riwayah.Hafs -> hafs
        Riwayah.Warsh -> warsh
    }

    /** Hafs per-page QPC font, or null when the pack has none for [page]. */
    fun pageTypeface(page: Int): Typeface? {
        pageFonts.get(page)?.let { return it }
        return asset("devpack/fonts/p$page.ttf")?.let { Typeface.createFromAsset(context.assets, it) }
            ?.also { pageFonts.put(page, it) }
    }

    /** KFGQPC Warsh font (unmodified). */
    val warshTypeface: Typeface? by lazy { asset(WARSH_FONT)?.let { Typeface.createFromAsset(context.assets, it) } }

    /** The same font as an [android.graphics.fonts.Font], for drawing pre-shaped glyphs by id (API 31+). */
    val warshFont: Font? by lazy {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) null
        else asset(WARSH_FONT)?.let { runCatching { Font.Builder(context.assets, it).build() }.getOrNull() }
    }

    /** Quran.com surah-name calligraphy: "%03d" of a surah number renders its title. */
    val surahNamesTypeface: Typeface? by lazy {
        asset("devpack/fonts/sura_names.ttf")?.let { Typeface.createFromAsset(context.assets, it) }
    }

    private fun asset(path: String): String? = path.takeIf {
        runCatching { context.assets.open(it).close() }.isSuccess
    }

    /** Full pack if installed, else the committed sample. SQLite needs a real file, so copy it once. */
    private fun openDb(name: String): SqlDb? {
        val names = context.assets.list("devpack").orEmpty()
        val asset = listOf("$name.db", "${name}_sample.db").firstOrNull { it in names } ?: return null
        val file = File(context.noBackupFilesDir, asset)
        val size = context.assets.openFd("devpack/$asset").use { it.length }
        if (!file.exists() || file.length() != size) {
            context.assets.open("devpack/$asset").use { input -> file.outputStream().use { input.copyTo(it) } }
        }
        return runCatching { AndroidSqlDb(file) }.getOrNull()
    }

    companion object {
        private const val WARSH_FONT = "devpack/fonts/warsh.10.ttf"
        @Volatile private var instance: DevPack? = null

        fun get(context: Context): DevPack = instance ?: synchronized(this) {
            instance ?: DevPack(context.applicationContext).also { instance = it }
        }
    }
}
