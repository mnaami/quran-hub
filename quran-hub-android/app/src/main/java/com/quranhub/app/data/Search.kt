package com.quranhub.app.data

import com.quranhub.app.ui.index.SurahSearch

/** Arabic normalisation for search; same rules as quran-hub-data/scripts/arabic_normalize.py. */
object ArabicNormalizer {
    private val alefs = setOf('آ', 'أ', 'إ', 'ٱ', 'ٲ', 'ٳ', 'ٵ')
    private val map = mapOf('ى' to 'ي', 'ة' to 'ه', 'ؤ' to 'و', 'ئ' to 'ي', 'ی' to 'ي', 'ک' to 'ك')

    private fun dropped(c: Int) = c in 0x0610..0x061A || c in 0x064B..0x065F || c == 0x0670 ||
        c in 0x06D6..0x06ED || c in 0x08D3..0x08FF || c == 0x0640 || c == 0x0621

    private fun letter(c: Int) = c in 0x0620..0x064A || c in 0x066E..0x06D3 || c == 0x06D5

    fun normalize(text: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            if (dropped(cp)) continue
            val ch = if (Character.charCount(cp) == 1) cp.toChar() else ' '
            when {
                ch in alefs -> out.append('ا')
                map.containsKey(ch) -> out.append(map.getValue(ch))
                letter(cp) -> out.appendCodePoint(cp)
                else -> out.append(' ')
            }
        }
        return out.split(' ').filter { it.isNotEmpty() }.joinToString(" ")
    }

    /** Alef-less word skeletons: what the FTS index stores and queries use. */
    fun searchKey(text: String): String =
        normalize(text).split(' ').map { it.replace("ا", "") }.filter { it.isNotEmpty() }.joinToString(" ")
}

/** [alt]: per word of [text], the search key of its everyday spelling; "_" when the same, "+" joins words. */
data class SearchHit(val ayah: AyahRef, val page: Int, val text: String, val alt: String = "")
data class SearchResult(val count: Int, val hits: List<SearchHit>)

object QuranSearch {
    /** Prefixes a word may carry (و ف ب ل ك and pairs), tried as alternatives. */
    val clitics = listOf("", "و", "ف", "ب", "ل", "ك", "وب", "ول", "وك", "فب", "فل", "فك")

    /**
     * Search keys of the query words. A standalone "يا" joins the next word, as the
     * mushaf writes it (يا أيها -> يأيها); alone it would match every word starting with ي.
     */
    fun terms(query: String): List<String> {
        val terms = mutableListOf<String>()
        var vocative = false
        for (word in ArabicNormalizer.searchKey(query).split(' ').filter { it.isNotEmpty() }) {
            when {
                vocative -> { terms += "ي$word"; vocative = false }
                word == "ي" -> vocative = true
                else -> terms += word
            }
        }
        if (vocative) terms += "ي"
        return terms
    }

    /** Every term must match as a word prefix, with optional clitics; null when there is nothing to search. */
    fun ftsQuery(query: String): String? {
        val terms = terms(query)
        if (terms.isEmpty()) return null
        return terms.joinToString(" ") { term -> clitics.joinToString(" OR ", "(", ")") { "$it$term*" } }
    }

    /** Indexes of words in [text] matching a query term, for highlighting. */
    fun matchedWords(text: String, query: String, alt: String = ""): Set<Int> {
        val terms = terms(query)
        val alts = alt.split(' ')
        return text.split(' ').withIndex().filter { (i, word) ->
            val keys = listOf(ArabicNormalizer.searchKey(word)) +
                (alts.getOrNull(i)?.takeIf { it.isNotEmpty() && it != "_" }?.split('+') ?: emptyList())
            keys.any { key -> terms.any { t -> clitics.any { key.startsWith(it + t) } } }
        }.map { it.index }.toSet()
    }
}

/** "Go to" suggestions parsed from the search text. */
sealed interface QuickJump {
    val id: String
    val page: Int?

    data class Ayah(val ayah: AyahRef, override val page: Int) : QuickJump { override val id = "a${ayah.surah}:${ayah.ayah}" }
    data class Page(override val page: Int) : QuickJump { override val id = "p$page" }
    data class Juz(val juz: Int, override val page: Int) : QuickJump { override val id = "j$juz" }
    data class Surah(val surah: SurahInfo) : QuickJump {
        override val id = "s${surah.number}"
        override val page get() = surah.startPage
    }

    companion object {
        private val pageWords = setOf("page", "p", "صفحة", "صفحه", "ص", "الصفحة")
        private val juzWords = setOf("juz", "j", "جزء", "الجزء", "ج")

        fun parse(raw: String, store: MushafStore): List<QuickJump> {
            val text = Digits.westernize(raw).trim().lowercase()
            if (text.isEmpty()) return emptyList()
            val numbers = Regex("\\d+").findAll(text).map { it.value.toInt() }.toList()
            val words = text.split(Regex("[\\d\\s:/]+")).filter { it.isNotEmpty() }
            val jumps = mutableListOf<QuickJump>()
            if (numbers.size == 2 && (words.isEmpty() || ':' in text || '/' in text)) {
                val surah = store.surahs.firstOrNull { it.number == numbers[0] }
                if (surah != null && numbers[1] in 1..surah.versesCount) {
                    val ayah = AyahRef(numbers[0], numbers[1])
                    store.pageOf(ayah)?.let { jumps += Ayah(ayah, it) }
                }
            }
            if (numbers.size == 1) {
                val n = numbers[0]
                val explicitPage = words.any { it in pageWords }
                val explicitJuz = words.any { it in juzWords }
                if (words.isEmpty()) store.surahs.firstOrNull { it.number == n }?.let { jumps += Surah(it) }
                if ((explicitPage || words.isEmpty()) && n in 1..store.mushaf.pageCount) jumps += Page(n)
                if (explicitJuz || words.isEmpty()) store.juz.firstOrNull { it.number == n }?.let { jumps += Juz(n, it.startPage) }
            }
            if (numbers.isEmpty()) jumps += SurahSearch.filter(store.surahs, raw).take(3).map { Surah(it) }
            return jumps
        }
    }
}

/** Last searches, newest first. */
object RecentSearches {
    const val MAX = 8
    fun add(text: String, items: List<String>): List<String> {
        val t = text.trim()
        if (t.isEmpty()) return items
        return (listOf(t) + items.filter { it != t }).take(MAX)
    }
}

/** Shared SQL for both stores (tables from quran-hub-data/scripts/build_search.py). */
internal object SearchSql {
    fun search(db: SqlDb, fts: String, limit: Int): SearchResult? = runCatching {
        val count = db.query("SELECT COUNT(*) FROM search_fts WHERE search_fts MATCH ?", listOf(fts)) { it.int(0) }.first()
        val hits = db.query(
            """SELECT a.surah, a.ayah, a.page, a.text, a.alt FROM search_fts f JOIN search_ayahs a ON a.id = f.rowid
               WHERE search_fts MATCH ? ORDER BY a.id LIMIT ?""",
            listOf(fts, limit),
        ) { SearchHit(AyahRef(it.int(0), it.int(1)), it.int(2), it.string(3).orEmpty(), it.string(4).orEmpty()) }
        SearchResult(count, hits)
    }.getOrNull()

    fun pageOf(db: SqlDb, ayah: AyahRef): Int? = runCatching {
        db.query("SELECT page FROM search_ayahs WHERE surah = ? AND ayah = ?", listOf(ayah.surah, ayah.ayah)) { it.int(0) }.firstOrNull()
    }.getOrNull()
}
