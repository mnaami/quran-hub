package com.quranhub.app.data

/**
 * Read-only access to the Warsh pack (`warsh_text.db`, KFGQPC Warsh v10, see
 * quran-hub-data/docs/warsh-sources.md). DEV/PROTOTYPE ONLY.
 *
 * The source gives each ayah's page and start/end line but not where a
 * multi-line ayah breaks, so [page] approximates line breaks with
 * [WarshLineBreaker]. Words carry HarfBuzz shaping from the pipeline.
 */
class WarshStore(
    private val db: SqlDb,
    /** English surah meanings (not in the Warsh data), e.g. from the Hafs pack. */
    meanings: Map<Int, String> = emptyMap(),
) : MushafStore {
    override val riwayah = Riwayah.Warsh
    override val surahs: List<SurahInfo>
    override val juz: List<JuzInfo>
    /** The Warsh data has no hizb marks. */
    override val rubStartPages: List<Int> = emptyList()
    private val unitsPerEm: Int
    private val pageCache = HashMap<Int, PageLayout?>()

    data class Ayah(
        val ref: AyahRef, val page: Int, val pageEnd: Int,
        val lineStart: Int, val lineEnd: Int, val text: String,
    )

    init {
        surahs = db.query(
            "SELECT number, name_arabic, name_en, revelation_place, verses_count, start_page FROM surahs ORDER BY number",
        ) { r ->
            SurahInfo(r.int(0), r.string(1).orEmpty(), r.string(2).orEmpty(), meanings[r.int(0)].orEmpty(),
                r.string(3) == "madinah", r.int(4), r.int(5))
        }
        juz = db.query("SELECT number, start_page, start_surah, start_ayah FROM juz ORDER BY number") { r ->
            JuzInfo(r.int(0), r.int(1), AyahRef(r.int(2), r.int(3)))
        }
        unitsPerEm = runCatching {
            db.query("SELECT value FROM meta WHERE key = 'units_per_em'") { it.string(0)?.toIntOrNull() }.firstOrNull()
        }.getOrNull() ?: 2048
    }

    override fun surahName(surah: Int): String? = surahs.firstOrNull { it.number == surah }?.nameArabic

    override fun search(fts: String, limit: Int) = SearchSql.search(db, fts, limit)

    override fun pageOf(ayah: AyahRef) = SearchSql.pageOf(db, ayah)

    override fun ayahWords(ayah: AyahRef): List<String> =
        db.query("SELECT text FROM ayahs WHERE surah = ? AND ayah = ?", listOf(ayah.surah, ayah.ayah)) { it.string(0) }
            .firstOrNull()?.let(::wordsWithoutNumber).orEmpty()

    fun ayahs(onPage: Int): List<Ayah> = db.query(
        """SELECT surah, ayah, page, page_end, line_start, line_end, text FROM ayahs
           WHERE page = ? OR page_end = ? ORDER BY surah, ayah""",
        listOf(onPage, onPage),
    ) { r -> Ayah(AyahRef(r.int(0), r.int(1)), r.int(2), r.int(3), r.int(4), r.int(5), r.string(6).orEmpty()) }

    fun shapedWords(ayahs: List<AyahRef>): Map<AyahRef, Map<Int, ShapedGlyphs>> {
        val result = HashMap<AyahRef, MutableMap<Int, ShapedGlyphs>>()
        val shapedTable = runCatching { db.query("SELECT 1 FROM shaped LIMIT 1") { 1 } }.isSuccess
        if (!shapedTable) return result
        for (ayah in ayahs) {
            db.query("SELECT word_index, glyphs FROM shaped WHERE surah = ? AND ayah = ?", listOf(ayah.surah, ayah.ayah)) { r ->
                r.int(0) to r.string(1)
            }.forEach { (index, encoded) ->
                ShapedGlyphs.parse(encoded ?: return@forEach, unitsPerEm)?.let { result.getOrPut(ayah) { HashMap() }[index] = it }
            }
        }
        return result
    }

    @Synchronized
    override fun page(page: Int): PageLayout? = pageCache.getOrPut(page) { loadPage(page) }

    private fun loadPage(page: Int): PageLayout? {
        val ayahs = ayahs(page)
        if (ayahs.isEmpty()) return null
        val byLine = WarshLineBreaker.breakLines(ayahs, page, shapedWords(ayahs.map { it.ref }))
        val lastLine = byLine.keys.maxOrNull() ?: return null
        val count = if (page <= 2) lastLine else LayoutStore.LINES_PER_PAGE
        // Every Warsh surah but at-Tawbah opens with a basmalah line, al-Fatiha included.
        val lines = PageLines.fill(byLine, count, { it != 9 }, { surahName(it).orEmpty() })
        return PageLayout(page, lines)
    }

    companion object {
        /** Splits an ayah into words (on U+0020 only), dropping the trailing ayah number. */
        fun wordsWithoutNumber(text: String): List<String> {
            val words = text.split(' ').filter { it.isNotEmpty() }.toMutableList()
            if (words.isNotEmpty()) {
                val stripped = words.last().replace(Regex(" ?[٠-٩]+$"), "")
                if (stripped.isEmpty()) words.removeAt(words.lastIndex) else words[words.lastIndex] = stripped
            }
            return words.filter { it.isNotEmpty() }
        }
    }
}

/**
 * Approximates Warsh line breaks from per-ayah line ranges: fill each line to
 * a target width (the page's text spread over its text lines), never taking
 * words of an ayah that starts on a later line, always finishing ayat that end
 * on this line, and leaving a word for each line an unfinished ayah still has.
 * Same algorithm as the iOS WarshLineBreaker.
 */
object WarshLineBreaker {
    class Token(
        val ayah: AyahRef, val wordIndex: Int, val text: String, val width: Float,
        val shaped: ShapedGlyphs?, val firstLine: Int, val lastLine: Int,
    )

    /** Width of an unshaped word at size 20 (rough fallback when there is no shaping data). */
    private fun fallbackWidth(text: String) = text.length * 7f

    fun breakLines(
        ayahs: List<WarshStore.Ayah>, page: Int, shaped: Map<AyahRef, Map<Int, ShapedGlyphs>>,
    ): Map<Int, List<LayoutWord>> {
        val tokens = mutableListOf<Token>()
        for (ayah in ayahs) {
            val first = if (ayah.page == page) ayah.lineStart else 0
            val last = if (ayah.pageEnd == page) ayah.lineEnd else 16
            var all = ayah.text.split(' ').filter { it.isNotEmpty() }.mapIndexed { i, word ->
                val glyphs = shaped[ayah.ref]?.get(i + 1)
                Token(ayah.ref, i + 1, word, glyphs?.let { it.unitWidth * 20 } ?: fallbackWidth(word), glyphs, first, last)
            }
            // An ayah over a page break keeps only this page's share of its words.
            if (ayah.page != ayah.pageEnd) {
                val linesTotal = (16 - ayah.lineStart) + ayah.lineEnd
                val cut = Math.round(all.size.toDouble() * (16 - ayah.lineStart) / linesTotal).toInt()
                all = if (ayah.page == page) all.take(maxOf(cut, 1)) else all.drop(minOf(cut, all.size - 1))
            }
            tokens += all
        }
        return fill(tokens, space = 4f)
    }

    fun fill(tokens: List<Token>, space: Float): Map<Int, List<LayoutWord>> {
        if (tokens.isEmpty()) return emptyMap()
        val firstLine = maxOf(tokens.minOf { it.firstLine }, 1)
        val lastLine = minOf(tokens.maxOf { it.lastLine }, 15)
        val textLines = maxOf(lastLine - firstLine + 1, 1)
        val target = tokens.sumOf { (it.width + space).toDouble() }.toFloat() / textLines

        fun word(position: Int, t: Token) =
            LayoutWord(position, t.ayah.surah, t.ayah.ayah, t.wordIndex, t.text, "word", t.text, t.shaped)

        val result = sortedMapOf<Int, List<LayoutWord>>()
        var index = 0
        for (line in firstLine..lastLine) {
            if (index >= tokens.size) break
            var width = 0f
            val placed = mutableListOf<Token>()
            while (index < tokens.size) {
                val token = tokens[index]
                if (token.firstLine > line) break
                val mustFinish = token.lastLine <= line
                val remaining = tokens.subList(index, tokens.size).takeWhile { it.ayah == token.ayah }.size
                val linesLeft = minOf(token.lastLine, lastLine) - line
                val fits = width + token.width <= target * 1.04f || placed.isEmpty()
                if (!mustFinish && (!fits || remaining <= linesLeft)) break
                placed += token
                width += token.width + space
                index++
            }
            if (placed.isNotEmpty()) result[line] = placed.mapIndexed { i, t -> word(i + 1, t) }
        }
        if (index < tokens.size) {
            val last = result[lastLine].orEmpty().toMutableList()
            tokens.subList(index, tokens.size).forEach { last += word(last.size + 1, it) }
            result[lastLine] = last
        }
        return result
    }
}
