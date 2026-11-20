package com.quranhub.app.data

import java.io.File

/**
 * A tafsir book the app offers. Text comes as a `tafsir-<id>` pack built by
 * quran-hub-data/scripts/build_tafsir.py from Quranpedia's open data. Same list as iOS.
 */
data class TafsirBook(val id: String, val name: String, val nameEn: String, val author: String, val authorEn: String) {
    val packId get() = "tafsir-$id"
    val fileName get() = "tafsir-$id.db"

    companion object {
        /** Short to long, so the first is a quick read. */
        val all = listOf(
            TafsirBook("muyassar", "الميسر", "Al-Muyassar", "مجمع الملك فهد لطباعة المصحف الشريف", "King Fahd Quran Complex"),
            TafsirBook("jalalayn", "الجلالين", "Al-Jalalayn", "جلال الدين المحلي وجلال الدين السيوطي", "Al-Mahalli and Al-Suyuti"),
            TafsirBook("saadi", "السعدي", "As-Sa'di", "عبد الرحمن بن ناصر السعدي", "Abd al-Rahman al-Sa'di"),
            TafsirBook("baghawi", "البغوي", "Al-Baghawi", "الحسين بن مسعود البغوي", "Al-Husayn ibn Mas'ud al-Baghawi"),
            TafsirBook("ibnkathir", "ابن كثير", "Ibn Kathir", "إسماعيل بن عمر بن كثير", "Ibn Kathir"),
            TafsirBook("qurtubi", "القرطبي", "Al-Qurtubi", "محمد بن أحمد القرطبي", "Muhammad ibn Ahmad al-Qurtubi"),
            TafsirBook("tabari", "الطبري", "At-Tabari", "محمد بن جرير الطبري", "Muhammad ibn Jarir at-Tabari"),
            // I'rab: Al-'Ukbari's book, then each word's role from the Quranic Treebank.
            TafsirBook("ukbari", "إعراب العكبري", "Al-'Ukbari (i'rab)", "التبيان في إعراب القرآن، لأبي البقاء العكبري",
                "At-Tibyan fi I'rab al-Qur'an, Abu al-Baqa' al-'Ukbari"),
            TafsirBook("words", "إعراب الكلمات", "Word i'rab", "Quranic Treebank", "Quranic Treebank"),
        )

        fun book(id: String?) = all.firstOrNull { it.id == id } ?: all[0]
    }
}

/** The commentary on one ayah, or on a group of ayahs explained together. */
data class TafsirEntry(val surah: Int, val firstAyah: Int, val lastAyah: Int, val text: String) {
    val isGroup get() = firstAyah != lastAyah
}

/** Read-only access to installed tafsir databases. Ayah numbers are Hafs (Kufi count). */
object TafsirStore {
    private val open = HashMap<String, Pair<File, SqlDb>>()

    /** [file] is the book's installed database, or null when its pack is not installed. */
    @Synchronized
    fun entry(book: TafsirBook, file: File?, ayah: AyahRef): TafsirEntry? {
        val db = connection(book, file) ?: return null
        return runCatching {
            db.query(
                "SELECT e.surah, e.first_ayah, e.last_ayah, e.text FROM ayahs a " +
                    "JOIN entries e ON e.id = a.entry_id WHERE a.surah = ? AND a.ayah = ?",
                listOf(ayah.surah, ayah.ayah),
            ) { TafsirEntry(it.int(0), it.int(1), it.int(2), it.string(3).orEmpty()) }.firstOrNull()
        }.getOrNull()
    }

    private fun connection(book: TafsirBook, file: File?): SqlDb? {
        open[book.id]?.let { (cached, db) -> if (cached == file) return db }
        open.remove(book.id)
        if (file == null) return null
        val db = runCatching { AndroidSqlDb(file) }.getOrNull() ?: return null
        open[book.id] = file to db
        return db
    }
}
