package com.quranhub.app.data

/**
 * Read-only access to the Hafs page layout pack (`hafs_layout.db`, built by
 * quran-hub-data/scripts/build_hafs_layout.py). Same rules as the iOS app.
 */
class LayoutStore(private val db: SqlDb) {
    val surahs: List<SurahInfo>
    val juz: List<JuzInfo>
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
    }

    fun surahName(surah: Int): String? = surahs.firstOrNull { it.number == surah }?.nameArabic

    fun juzForPage(page: Int): Int? = juz.lastOrNull { it.startPage <= page }?.number

    /** Surah of the page's first line. */
    fun surahForPage(page: Int): SurahInfo? {
        page(page)?.lines?.forEach { line ->
            when (line) {
                is LayoutLine.SurahHeader -> return surahs.firstOrNull { it.number == line.surah }
                is LayoutLine.Words -> line.words.firstOrNull()?.let { w -> return surahs.firstOrNull { it.number == w.surah } }
                LayoutLine.Basmalah -> Unit
            }
        }
        return surahs.lastOrNull { (it.startPage ?: Int.MAX_VALUE) <= page }
    }

    /** Words of al-Fatiha 1:1 (no number marker), drawn with the page 1 font as the basmalah. */
    val basmalahGlyphs: List<String> by lazy {
        db.query(
            "SELECT glyph_code FROM words WHERE surah = 1 AND ayah = 1 AND char_type = 'word' ORDER BY word_index",
        ) { it.string(0).orEmpty() }
    }

    /** Lines for [page], or null when the pack has no data for it. Cached. */
    @Synchronized
    fun page(page: Int): PageLayout? = pageCache.getOrPut(page) { loadPage(page) }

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

        /**
         * Lines with no words are surah headers or basmalah lines: empty lines
         * right above a line starting a surah become header (then basmalah when
         * the surah has one); empty lines at the bottom belong to the next surah.
         */
        fun fillLines(
            byLine: Map<Int, List<LayoutWord>>,
            count: Int,
            hasBasmalah: (Int) -> Boolean,
            name: (Int) -> String,
        ): List<LayoutLine> {
            val lines = arrayOfNulls<LayoutLine>(count)
            for ((line, words) in byLine) if (line <= count) lines[line - 1] = LayoutLine.Words(words)
            for ((line, words) in byLine) {
                val first = words.firstOrNull() ?: continue
                if (line > count || first.ayah != 1 || first.wordIndex != 1) continue
                val above = buildList {
                    if (hasBasmalah(first.surah)) add(LayoutLine.Basmalah)
                    add(LayoutLine.SurahHeader(first.surah, name(first.surah)))
                }
                var i = line - 2
                for (item in above) {
                    if (i < 0 || lines[i] != null) break
                    lines[i] = item
                    i--
                }
            }
            val lastSurah = byLine.values.flatten().maxOfOrNull { it.surah }
            if (lastSurah != null && lastSurah < 114) {
                val next = lastSurah + 1
                val trailing = buildList {
                    add(LayoutLine.SurahHeader(next, name(next)))
                    if (hasBasmalah(next)) add(LayoutLine.Basmalah)
                }
                val firstEmpty = lines.indexOfLast { it != null } + 1
                trailing.forEachIndexed { offset, item ->
                    if (firstEmpty + offset < count) lines[firstEmpty + offset] = item
                }
            }
            return lines.map { it ?: LayoutLine.Basmalah }
        }
    }
}
