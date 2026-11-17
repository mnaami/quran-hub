package com.quranhub.app.data

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.os.Build
import android.util.LruCache
import com.quranhub.app.data.packs.PackManager
import com.quranhub.app.data.packs.PackStorage
import java.io.File

/**
 * Mushaf data for the reader: downloaded resource packs first (see
 * [PackManager]), then the DEV/PROTOTYPE pages 1-3 samples bundled in
 * `assets/devpack/` as an offline fallback. Stores and fonts reopen when packs
 * are installed or removed. Also holds the bookmark store.
 */
class DevPack private constructor(val context: Context) {
    private val packs: PackStorage = PackManager.get(context).storage
    val bookmarks = BookmarkStore(File(context.filesDir, "bookmarks.txt"))

    @Volatile private var loadedRevision = -1
    private var hafsStore: LayoutStore? = null
    private var warshStore: WarshStore? = null
    private var warshTypefaceCache: Typeface? = null
    private var warshFontCache: Font? = null
    private var namesTypefaceCache: Typeface? = null
    private val pageFonts = LruCache<Int, Typeface>(40)
    private val missingPageFonts = HashSet<Int>()

    /** Reopens everything after packs changed. */
    @Synchronized
    private fun refresh() {
        if (loadedRevision == packs.revision) return
        loadedRevision = packs.revision
        hafsStore = (packs.file("hafs_layout.db", "layout")?.let(::openFile) ?: openAsset("hafs_layout_sample.db"))
            ?.let { runCatching { LayoutStore(it) }.getOrNull() }
        warshStore = (packs.file("warsh_text.db", "text")?.let(::openFile) ?: openAsset("warsh_text_sample.db"))
            ?.let { db -> runCatching { WarshStore(db, hafsStore?.surahs?.associate { it.number to it.translatedName }.orEmpty()) }.getOrNull() }
        pageFonts.evictAll()
        missingPageFonts.clear()
        val warshFile = packs.file(WARSH_FONT, "text")
        warshTypefaceCache = warshFile?.let { Typeface.createFromFile(it) } ?: assetTypeface("devpack/fonts/$WARSH_FONT")
        warshFontCache = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) null else runCatching {
            warshFile?.let { Font.Builder(it).build() } ?: Font.Builder(context.assets, "devpack/fonts/$WARSH_FONT").build()
        }.getOrNull()
        namesTypefaceCache = packs.file(NAMES_FONT, "core")?.let { Typeface.createFromFile(it) }
            ?: assetTypeface("devpack/fonts/$NAMES_FONT")
    }

    val hafs: LayoutStore? get() { refresh(); return hafsStore }
    val warsh: WarshStore? get() { refresh(); return warshStore }

    fun store(riwayah: Riwayah): MushafStore? = when (riwayah) {
        Riwayah.Hafs -> hafs
        Riwayah.Warsh -> warsh
    }

    /** Hafs per-page QPC font from the page's font pack (or the bundled sample), else null. */
    @Synchronized
    fun pageTypeface(page: Int): Typeface? {
        refresh()
        pageFonts.get(page)?.let { return it }
        if (page in missingPageFonts) return null
        val typeface = packs.file("p$page.ttf", "fonts", page)?.let { Typeface.createFromFile(it) }
            ?: assetTypeface("devpack/fonts/p$page.ttf")
        if (typeface == null) missingPageFonts += page else pageFonts.put(page, typeface)
        return typeface
    }

    /** KFGQPC Warsh font (unmodified). */
    val warshTypeface: Typeface? get() { refresh(); return warshTypefaceCache }

    /** The same font as an [android.graphics.fonts.Font], for drawing pre-shaped glyphs by id (API 31+). */
    val warshFont: Font? get() { refresh(); return warshFontCache }

    /** Quran.com surah-name calligraphy: "%03d" of a surah number renders its title. */
    val surahNamesTypeface: Typeface? get() { refresh(); return namesTypefaceCache }

    private fun assetTypeface(path: String): Typeface? =
        if (runCatching { context.assets.open(path).close() }.isSuccess) Typeface.createFromAsset(context.assets, path) else null

    private fun openFile(file: File): SqlDb? = runCatching { AndroidSqlDb(file) }.getOrNull()

    /** SQLite needs a real file: copy the bundled sample once (again if its size changes). */
    private fun openAsset(name: String): SqlDb? {
        if (name !in context.assets.list("devpack").orEmpty()) return null
        val file = File(context.noBackupFilesDir, name)
        val size = context.assets.openFd("devpack/$name").use { it.length }
        if (!file.exists() || file.length() != size) {
            context.assets.open("devpack/$name").use { input -> file.outputStream().use { input.copyTo(it) } }
        }
        return openFile(file)
    }

    companion object {
        private const val WARSH_FONT = "warsh.10.ttf"
        private const val NAMES_FONT = "sura_names.ttf"
        @Volatile private var instance: DevPack? = null

        fun get(context: Context): DevPack = instance ?: synchronized(this) {
            instance ?: DevPack(context.applicationContext).also { instance = it }
        }
    }
}
