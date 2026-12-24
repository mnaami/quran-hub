package com.quranhub.app.data

import android.content.Context
import android.graphics.Typeface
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
    private var warshStore: LayoutStore? = null
    private var muhammadiStore: LayoutStore? = null
    private var muhammadiTextStore: LayoutStore? = null
    private var namesTypefaceCache: Typeface? = null
    private val pageFonts = LruCache<Int, Typeface>(40)
    private val missingPageFonts = HashSet<Int>()
    /** Named font files (KFGQPC QCF4), by file name; null = looked up and missing. */
    private val namedFonts = HashMap<String, Typeface?>()

    /** Reopens everything after packs changed. */
    @Synchronized
    private fun refresh() {
        if (loadedRevision == packs.revision) return
        loadedRevision = packs.revision
        hafsStore = (packs.file("hafs_layout.db", "layout")?.let(::openFile) ?: openAsset("hafs_layout_sample.db"))
            ?.let { runCatching { LayoutStore(it) }.getOrNull() }
        warshStore = (packs.file("warsh_layout.db", "layout")?.let(::openFile) ?: openAsset("warsh_layout_sample.db"))
            ?.let { runCatching { LayoutStore(it, Mushaf.Warsh) }.getOrNull() }
        muhammadiStore = packs.file("muhammadi_layout.db", "layout")?.let(::openFile)
            ?.let { runCatching { ImagePageStore(it, Mushaf.Muhammadi) }.getOrNull() }
        muhammadiTextStore = packs.file("muhammadi_text_layout.db", "layout")?.let(::openFile)
            ?.let { runCatching { LayoutStore(it, Mushaf.MuhammadiText) }.getOrNull() }
        pageFonts.evictAll()
        missingPageFonts.clear()
        namedFonts.clear()
        namesTypefaceCache = packs.file(NAMES_FONT, "core")?.let { Typeface.createFromFile(it) }
            ?: assetTypeface("devpack/fonts/$NAMES_FONT")
    }

    val hafs: LayoutStore? get() { refresh(); return hafsStore }
    val warsh: LayoutStore? get() { refresh(); return warshStore }

    fun store(mushaf: Mushaf): MushafStore? = when (mushaf) {
        Mushaf.Hafs -> hafs
        Mushaf.Warsh -> warsh
        Mushaf.Muhammadi -> { refresh(); muhammadiStore }
        Mushaf.MuhammadiText -> { refresh(); muhammadiTextStore }
    }

    /** The picture of [page] in an edition made of page images; null when it isn't downloaded. */
    fun pageImage(page: Int, mushaf: Mushaf): File? = packs.file("${mushaf.packKey}_p$page.webp", "pages", page)

    /**
     * Font for [page]'s words: the KFGQPC QCF4 font the layout pack names (page_fonts: Warsh, and Hafs
     * since the KFGQPC Hafs layout), else the older Hafs per-page font p<N>.ttf; null if missing.
     */
    fun pageTypeface(page: Int, mushaf: Mushaf = Mushaf.Hafs): Typeface? {
        store(mushaf)?.pageFontFile(page)?.let { return fontTypeface(it) }
        return if (mushaf == Mushaf.Hafs) hafsPageTypeface(page) else null
    }

    @Synchronized
    private fun hafsPageTypeface(page: Int): Typeface? {
        refresh()
        pageFonts.get(page)?.let { return it }
        if (page in missingPageFonts) return null
        val typeface = packs.file("p$page.ttf", "fonts", page)?.let { Typeface.createFromFile(it) }
            ?: assetTypeface("devpack/fonts/p$page.ttf")
        if (typeface == null) missingPageFonts += page else pageFonts.put(page, typeface)
        return typeface
    }

    /** A font file from an installed fonts or layout pack, else the bundled dev pack (KFGQPC QCF4 fonts, unmodified). */
    @Synchronized
    fun fontTypeface(file: String): Typeface? {
        refresh()
        if (file in namedFonts) return namedFonts[file]
        val typeface = (packs.file(file, "fonts") ?: packs.file(file, "layout"))?.let { Typeface.createFromFile(it) }
            ?: assetTypeface("devpack/fonts/$file")
        namedFonts[file] = typeface
        return typeface
    }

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
        private const val NAMES_FONT = "sura_names.ttf"
        @Volatile private var instance: DevPack? = null

        fun get(context: Context): DevPack = instance ?: synchronized(this) {
            instance ?: DevPack(context.applicationContext).also { instance = it }
        }
    }
}
