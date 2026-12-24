package com.quranhub.app.data

/** A stable address for an ayah. */
data class AyahRef(val surah: Int, val ayah: Int)

/** One word (or ayah-number marker) on a mushaf line. */
data class LayoutWord(
    val position: Int,
    val surah: Int,
    val ayah: Int,
    val wordIndex: Int,
    /** QPC / QCF4 glyph code; draw it with the page's font. */
    val glyph: String,
    /** `word`, `end` (ayah-number marker) or `sajda` (Warsh sajda mark). */
    val charType: String,
    val textUthmani: String?,
) {
    val ayahRef: AyahRef get() = AyahRef(surah, ayah)
    val isMarker: Boolean get() = charType == "end"
}

/** A surah-name or basmalah line the pack draws as one glyph of [fontFile] (Warsh, KFGQPC). */
data class LineGlyph(val isSurahName: Boolean, val surah: Int, val fontFile: String, val glyph: String)

enum class Riwayah { Hafs, Warsh }

/**
 * A printed mushaf the reader can show. Audio, tafsir and ayah numbers follow its [riwayah]; pages (last page,
 * page jumps, packs) follow the edition. Hafs and Warsh keep the names of their riwayah, so saved settings,
 * bookmarks and packs from before editions still load.
 */
enum class Mushaf(val riwayah: Riwayah, val pageCount: Int = 604, /** Pages are pictures: no per-word data. */ val isImages: Boolean = false) {
    Hafs(Riwayah.Hafs),
    Warsh(Riwayah.Warsh),
    /** المصحف المحمدي, the Moroccan Warsh mushaf (quran-hub-data/scripts/build_muhammadi.py). */
    Muhammadi(Riwayah.Warsh, pageCount = 638, isImages = true),
    /** The same mushaf, page for page and line for line, as text (build_muhammadi_text.py). */
    MuhammadiText(Riwayah.Warsh, pageCount = 638);

    /** One of the two forms of the Muhammadi mushaf; they have the same pages. */
    val isMuhammadi: Boolean get() = this == Muhammadi || this == MuhammadiText

    /** The manifest's `riwayah` value of this edition's packs. */
    val packKey: String get() = name.lowercase()

    companion object {
        fun of(riwayah: Riwayah) = if (riwayah == Riwayah.Hafs) Hafs else Warsh
    }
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
