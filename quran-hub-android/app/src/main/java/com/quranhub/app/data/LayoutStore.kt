package com.quranhub.app.data

/**
 * Read-only access to the Hafs page layout pack (`hafs_layout.db`, built by
 * quran-hub-data/scripts/build_hafs_layout.py). Same rules as the iOS app.
 */
class LayoutStore(private val db: SqlDb) : MushafStore {
    override val riwayah = Riwayah.Hafs
    override val surahs: List<SurahInfo>
    override val juz: List<JuzInfo>
    override val rubStartPages: List<Int>
    private val basmalahPre: Map<Int, Boolean>
    private val pageCache = HashMap<Int, PageLayout?>()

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
    }

    override fun surahName(surah: Int): String? = surahs.firstOrNull { it.number == surah }?.nameArabic

    /** Words of al-Fatiha 1:1 (no number marker), drawn with the page 1 font as the basmalah. */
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

    private fun loadPage(page: Int): PageLayout? {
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
        return PageLayout(page, fillLines(byLine, count, { basmalahPre[it] ?: false }, { surahName(it).orEmpty() }))
    }

    companion object {
        const val LINES_PER_PAGE = 15
        const val PAGE_COUNT = 604

        fun fillLines(
            byLine: Map<Int, List<LayoutWord>>,
            count: Int,
            hasBasmalah: (Int) -> Boolean,
            name: (Int) -> String,
        ): List<LayoutLine> = PageLines.fill(byLine, count, hasBasmalah, name)
    }
}
