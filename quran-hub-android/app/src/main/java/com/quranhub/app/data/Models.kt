package com.quranhub.app.data

/** A stable address for an ayah. */
data class AyahRef(val surah: Int, val ayah: Int)

/** One word (or ayah-number marker) on a mushaf line. */
data class LayoutWord(
    val position: Int,
    val surah: Int,
    val ayah: Int,
    val wordIndex: Int,
    /** QPC glyph code; draw it with the page's font. */
    val glyph: String,
    /** `word` or `end` (ayah-number marker). */
    val charType: String,
    val textUthmani: String?,
) {
    val ayahRef: AyahRef get() = AyahRef(surah, ayah)
}

/** A row of the printed page. */
sealed interface LayoutLine {
    data class Words(val words: List<LayoutWord>) : LayoutLine
    data class SurahHeader(val surah: Int, val name: String) : LayoutLine
    data object Basmalah : LayoutLine
}

data class PageLayout(val page: Int, val lines: List<LayoutLine>)

data class SurahInfo(
    val number: Int,
    val nameArabic: String,
    val nameSimple: String,
    val translatedName: String,
    val isMadani: Boolean,
    val versesCount: Int,
    val startPage: Int?,
)

data class JuzInfo(val number: Int, val startPage: Int, val start: AyahRef)
