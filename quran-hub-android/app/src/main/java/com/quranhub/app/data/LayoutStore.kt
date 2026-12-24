package com.quranhub.app.data

/**
 * Read-only access to a page layout pack: Hafs (`hafs_layout.db`, built by
 * quran-hub-data/scripts/build_hafs_layout.py) or Warsh (`warsh_layout.db`,
 * KFGQPC's official word layout, build_warsh_layout.py). Same rules as the iOS app.
 */
open class LayoutStore(protected val db: SqlDb, final override val mushaf: Mushaf = Mushaf.Hafs) : MushafStore {
    final override val surahs: List<SurahInfo>
    final override val juz: List<JuzInfo>
    final override val rubStartPages: List<Int>
    private val basmalahPre: Map<Int, Boolean>
    private val pageCache = HashMap<Int, PageLayout?>()
    /** Font file per page (KFGQPC packs); empty for the older QPC Hafs pack. */
    private val pageFonts: Map<Int, String>
    /** Whether the pack places surah names and basmalahs itself (`line_glyphs`, KFGQPC packs). */
    private val hasLineGlyphs: Boolean
    private val lineGlyphCache = HashMap<Int, Map<Int, LineGlyph>>()

    init {
        val rows = db.query(
            """SELECT number, name_arabic, name_simple, translated_name_en, revelation_place,
                      verses_count, bismillah_pre, start_page FROM surahs ORDER BY number""",
        ) { r ->
            SurahInfo(
                number = r.int(0),
                nameArabic = r.string(1).orEmpty(),
                nameSimple = r.string(2).orEmpty(),
                translatedName = r.string(3).orEmpty(),
                isMadani = r.string(4) == "madinah",
                versesCount = r.int(5),
                startPage = if (r.isNull(7)) null else r.int(7),
            ) to (r.int(6) != 0)
        }
        surahs = rows.map { it.first }
        basmalahPre = rows.associate { it.first.number to it.second }
        juz = db.query("SELECT number, start_page, start_surah, start_ayah FROM juz ORDER BY number") { r ->
            JuzInfo(r.int(0), r.int(1), AyahRef(r.int(2), r.int(3)))
        }
        rubStartPages = runCatching { db.query("SELECT start_page FROM rub ORDER BY number") { it.int(0) } }
            .getOrDefault(emptyList())
        pageFonts = runCatching { db.query("SELECT page, font_file FROM page_fonts") { it.int(0) to it.string(1).orEmpty() } }
            .getOrDefault(emptyList()).toMap()
        hasLineGlyphs = db.query("SELECT COUNT(*) FROM sqlite_master WHERE name = 'line_glyphs'") { it.int(0) }.firstOrNull() == 1
    }

    override fun pageFontFile(page: Int): String? = pageFonts[page]

    @Synchronized
    override fun lineGlyph(page: Int, line: Int): LineGlyph? = lineGlyphCache[page]?.get(line)

    override fun surahName(surah: Int): String? = surahs.firstOrNull { it.number == surah }?.nameArabic

    /** Hafs: words of al-Fatiha 1:1 (no number marker), drawn with the page 1 font as the basmalah. */
    val basmalahGlyphs: List<String> by lazy {
        db.query(
            "SELECT glyph_code FROM words WHERE surah = 1 AND ayah = 1 AND char_type = 'word' ORDER BY word_index",
        ) { it.string(0).orEmpty() }
    }

    /** Lines for [page], or null when the pack has no data for it. Cached. */
    @Synchronized
    override fun page(page: Int): PageLayout? = pageCache.getOrPut(page) { loadPage(page) }

    override fun search(fts: String, limit: Int) = SearchSql.search(db, fts, limit)

    override fun pageOf(ayah: AyahRef) = SearchSql.pageOf(db, ayah)

    override fun ayahWords(ayah: AyahRef): List<String> = db.query(
        "SELECT text_uthmani FROM words WHERE surah = ? AND ayah = ? AND char_type = 'word' ORDER BY word_index",
        listOf(ayah.surah, ayah.ayah),
    ) { it.string(0) }.filterNotNull()

    protected open fun loadPage(page: Int): PageLayout? {
        val byLine = sortedMapOf<Int, MutableList<LayoutWord>>()
        db.query(
            """SELECT line, position, surah, ayah, word_index, glyph_code, char_type, text_uthmani
               FROM words WHERE page = ? ORDER BY line, position""",
            listOf(page),
        ) { r ->
            r.int(0) to LayoutWord(
                position = r.int(1), surah = r.int(2), ayah = r.int(3), wordIndex = r.int(4),
                glyph = r.string(5).orEmpty(), charType = r.string(6) ?: "word", textUthmani = r.string(7),
            )
        }.forEach { (line, word) -> byLine.getOrPut(line) { mutableListOf() } += word }
        val lastLine = byLine.keys.maxOrNull() ?: return null
        val count = if (page <= 2) lastLine else LINES_PER_PAGE
        if (hasLineGlyphs) return PageLayout(page, packLines(page, byLine, count))
        return PageLayout(page, fillLines(byLine, count, { basmalahPre[it] ?: false }, { surahName(it).orEmpty() }))
    }

    /** Lines when the pack places surah names and basmalahs itself (Warsh). */
    private fun packLines(page: Int, byLine: Map<Int, List<LayoutWord>>, count: Int): List<LayoutLine> {
        val glyphs = db.query(
            "SELECT line, kind, surah, font_file, glyph_code FROM line_glyphs WHERE page = ?", listOf(page),
        ) { r -> r.int(0) to LineGlyph(r.string(1) == "surah", r.int(2), r.string(3).orEmpty(), r.string(4).orEmpty()) }.toMap()
        lineGlyphCache[page] = glyphs
        return (1..maxOf(count, glyphs.keys.maxOrNull() ?: 0)).map { line ->
            byLine[line]?.let { return@map LayoutLine.Words(it) }
            val glyph = glyphs[line] ?: return@map LayoutLine.Words(emptyList())
            if (glyph.isSurahName) LayoutLine.SurahHeader(glyph.surah, surahName(glyph.surah).orEmpty()) else LayoutLine.Basmalah
        }
    }

    companion object {
        const val LINES_PER_PAGE = 15

        fun fillLines(
            byLine: Map<Int, List<LayoutWord>>,
            count: Int,
            hasBasmalah: (Int) -> Boolean,
            name: (Int) -> String,
        ): List<LayoutLine> = PageLines.fill(byLine, count, hasBasmalah, name)
    }
}
