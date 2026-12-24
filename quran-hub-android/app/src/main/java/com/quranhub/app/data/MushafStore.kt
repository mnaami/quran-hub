package com.quranhub.app.data

/**
 * What the reader, index and chrome need from a riwayah's data pack.
 * [LayoutStore] implements it for Hafs (QPC V2 glyphs) and Warsh (KFGQPC QCF4 glyphs), [ImagePageStore] for page images.
 */
interface MushafStore {
    val mushaf: Mushaf
    val surahs: List<SurahInfo>
    val juz: List<JuzInfo>
    /** Start pages of the 240 quarter-hizb marks (index 0 = rub 1); may be empty. */
    val rubStartPages: List<Int>
    fun surahName(surah: Int): String?
    /** Lines for [page], or null when the pack has no data for it. */
    fun page(page: Int): PageLayout?
    /** Uthmani words of [ayah], without its number, for copy/share. */
    fun ayahWords(ayah: AyahRef): List<String>
    /** Full-text search (FTS4 query from [QuranSearch.ftsQuery]); null when the pack has no search index. */
    fun search(fts: String, limit: Int): SearchResult?
    /** Page where [ayah] starts, when known. */
    fun pageOf(ayah: AyahRef): Int?
    /** Font file for [page]'s words when the pack names one (Warsh QCF4); null for Hafs `p{page}.ttf`. */
    fun pageFontFile(page: Int): String? = null
    /** The pack's glyph for surah-name / basmalah [line] (1-based) of a loaded page; null when the reader draws its own. */
    fun lineGlyph(page: Int, line: Int): LineGlyph? = null

    fun juzForPage(page: Int): Int? = juz.lastOrNull { it.startPage <= page }?.number

    /** Surah of the page's first line, else the last surah starting on or before it. */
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
}

/** Fills the lines that have no words with surah headers and basmalah lines. */
object PageLines {
    /**
     * Empty lines right above a line that starts a surah become header (then
     * basmalah when the surah has one); empty lines at the bottom belong to the
     * surah that starts on the next page.
     */
    fun fill(
        byLine: Map<Int, List<LayoutWord>>,
        count: Int,
        hasBasmalah: (Int) -> Boolean,
        name: (Int) -> String,
    ): List<LayoutLine> {
        val lines = arrayOfNulls<LayoutLine>(count)
        for ((line, words) in byLine) if (line in 1..count) lines[line - 1] = LayoutLine.Words(words)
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
