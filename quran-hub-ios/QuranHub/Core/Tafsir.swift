import Foundation
import SQLite3

/// A tafsir book the app offers. Text comes as a `tafsir-<id>` pack built by
/// quran-hub-data/scripts/build_tafsir.py from Quranpedia's open data.
struct TafsirBook: Identifiable, Hashable {
    let id: String
    let name: String
    let nameEn: String
    let author: String
    let authorEn: String

    var packID: String { "tafsir-\(id)" }
    var fileName: String { "tafsir-\(id).db" }

    func displayName(_ locale: Locale) -> String { locale.isArabicUI ? name : nameEn }

    /// Short to long, so the first is a quick read.
    static let all: [TafsirBook] = [
        TafsirBook(id: "muyassar", name: "الميسر", nameEn: "Al-Muyassar",
                   author: "مجمع الملك فهد لطباعة المصحف الشريف", authorEn: "King Fahd Quran Complex"),
        TafsirBook(id: "jalalayn", name: "الجلالين", nameEn: "Al-Jalalayn",
                   author: "جلال الدين المحلي وجلال الدين السيوطي", authorEn: "Al-Mahalli and Al-Suyuti"),
        TafsirBook(id: "saadi", name: "السعدي", nameEn: "As-Sa'di",
                   author: "عبد الرحمن بن ناصر السعدي", authorEn: "Abd al-Rahman al-Sa'di"),
        TafsirBook(id: "baghawi", name: "البغوي", nameEn: "Al-Baghawi",
                   author: "الحسين بن مسعود البغوي", authorEn: "Al-Husayn ibn Mas'ud al-Baghawi"),
        TafsirBook(id: "ibnkathir", name: "ابن كثير", nameEn: "Ibn Kathir",
                   author: "إسماعيل بن عمر بن كثير", authorEn: "Ibn Kathir"),
        TafsirBook(id: "qurtubi", name: "القرطبي", nameEn: "Al-Qurtubi",
                   author: "محمد بن أحمد القرطبي", authorEn: "Muhammad ibn Ahmad al-Qurtubi"),
        TafsirBook(id: "tabari", name: "الطبري", nameEn: "At-Tabari",
                   author: "محمد بن جرير الطبري", authorEn: "Muhammad ibn Jarir at-Tabari"),
        // I'rab: Al-'Ukbari's book, then each word's role from the Quranic Treebank.
        TafsirBook(id: "ukbari", name: "إعراب العكبري", nameEn: "Al-'Ukbari (i'rab)",
                   author: "التبيان في إعراب القرآن، لأبي البقاء العكبري", authorEn: "At-Tibyan fi I'rab al-Qur'an, Abu al-Baqa' al-'Ukbari"),
        TafsirBook(id: "words", name: "إعراب الكلمات", nameEn: "Word i'rab",
                   author: "Quranic Treebank", authorEn: "Quranic Treebank"),
    ]

    static func book(_ id: String) -> TafsirBook { all.first { $0.id == id } ?? all[0] }
}

/// The commentary on one ayah, or on a group of ayahs explained together.
struct TafsirEntry: Equatable {
    let surah: Int
    let firstAyah: Int
    let lastAyah: Int
    /// Plain text; paragraphs separated by "\n", Quran quotes inside ﴿ ﴾.
    let text: String

    var isGroup: Bool { firstAyah != lastAyah }
}

/// Read-only access to the installed tafsir databases. Ayah numbers are Hafs (Kufi count).
final class TafsirStore: @unchecked Sendable {
    static let shared = TafsirStore()

    private let lock = NSLock()
    private var open: [String: (url: URL, db: OpaquePointer)] = [:]

    func isAvailable(_ book: TafsirBook) -> Bool { url(for: book) != nil }

    func entry(_ book: TafsirBook, ayah: AyahRef) -> TafsirEntry? {
        lock.lock(); defer { lock.unlock() }
        guard let db = connection(book) else { return nil }
        let sql = """
            SELECT e.surah, e.first_ayah, e.last_ayah, e.text FROM ayahs a
            JOIN entries e ON e.id = a.entry_id WHERE a.surah = ? AND a.ayah = ?
            """
        var stmt: OpaquePointer?
        guard sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK else { return nil }
        defer { sqlite3_finalize(stmt) }
        sqlite3_bind_int(stmt, 1, Int32(ayah.surah))
        sqlite3_bind_int(stmt, 2, Int32(ayah.ayah))
        guard sqlite3_step(stmt) == SQLITE_ROW, let text = sqlite3_column_text(stmt, 3) else { return nil }
        return TafsirEntry(surah: Int(sqlite3_column_int(stmt, 0)), firstAyah: Int(sqlite3_column_int(stmt, 1)),
                           lastAyah: Int(sqlite3_column_int(stmt, 2)), text: String(cString: text))
    }

    private func url(for book: TafsirBook) -> URL? {
        PackStorage.shared.file(named: book.fileName, kind: "tafsir")
    }

    /// Opens (or reopens, after the pack was updated or deleted) the book's database.
    private func connection(_ book: TafsirBook) -> OpaquePointer? {
        let current = url(for: book)
        if let cached = open[book.id] {
            if cached.url == current { return cached.db }
            sqlite3_close(cached.db)
            open[book.id] = nil
        }
        guard let current else { return nil }
        var db: OpaquePointer?
        guard sqlite3_open_v2(current.path, &db, SQLITE_OPEN_READONLY | SQLITE_OPEN_FULLMUTEX, nil) == SQLITE_OK,
              let db else {
            sqlite3_close(db)
            return nil
        }
        open[book.id] = (current, db)
        return db
    }
}

extension TafsirEntry {
    /// Paragraphs, so long books (Ibn Kathir runs to 100,000 characters for an ayah) lay out lazily.
    var paragraphs: [String] { text.split(separator: "\n").map(String.init) }

    /// `paragraph` with Quran quotes set apart: ﴿ ﴾ quotes get `quote` attributes.
    static func attributed(_ paragraph: String, quote: AttributeContainer) -> AttributedString {
        var result = AttributedString()
        var rest = Substring(paragraph)
        while let open = rest.firstIndex(of: "﴿") {
            result += AttributedString(String(rest[..<open]))
            guard let close = rest[open...].firstIndex(of: "﴾") else {
                rest = rest[open...]
                break
            }
            var piece = AttributedString(String(rest[open...close]))
            piece.mergeAttributes(quote)
            result += piece
            rest = rest[rest.index(after: close)...]
        }
        result += AttributedString(String(rest))
        return result
    }
}
