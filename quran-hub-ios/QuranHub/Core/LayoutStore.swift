import Foundation
import SQLite3

/// One word (or ayah-number marker) on a mushaf line.
struct LayoutWord: Hashable {
    let position: Int
    let surah: Int
    let ayah: Int
    let wordIndex: Int
    /// QPC glyph code; draw it with the page's font.
    let glyph: String
    /// `word` or `end` (ayah-number marker).
    let charType: String
    let textUthmani: String?

    var ayahRef: AyahRef { AyahRef(surah: surah, ayah: ayah) }
}

/// A row of the printed page.
enum LayoutLine: Hashable {
    case words([LayoutWord])
    case surahHeader(surah: Int, name: String)
    case basmalah
}

struct PageLayout: Hashable {
    let page: Int
    /// Index 0 is line 1, at the top of the page.
    let lines: [LayoutLine]
}

enum LayoutStoreError: Error {
    case open(String)
    case query(String)
}

/// Read-only access to a page layout database (see quran-hub-data).
final class LayoutStore: @unchecked Sendable {
    /// Lines on a regular Madinah page. Pages 1 and 2 are shorter.
    static let linesPerPage = 15

    /// The dev-only Hafs pack bundled under Resources/DevPack, if present.
    static let hafsDevPack: LayoutStore? = {
        guard let url = Bundle.main.url(forResource: "hafs_layout", withExtension: "db") else { return nil }
        return try? LayoutStore(url: url)
    }()

    private var db: OpaquePointer?
    private let lock = NSLock()
    private var surahNames: [Int: (name: String, basmalah: Bool)] = [:]

    init(url: URL) throws {
        let flags = SQLITE_OPEN_READONLY | SQLITE_OPEN_FULLMUTEX
        guard sqlite3_open_v2(url.path, &db, flags, nil) == SQLITE_OK else {
            let message = db.map { String(cString: sqlite3_errmsg($0)) } ?? "unknown error"
            sqlite3_close(db)
            throw LayoutStoreError.open(message)
        }
        try query("SELECT surah, name_arabic, bismillah_pre FROM surahs") { stmt in
            surahNames[Int(sqlite3_column_int(stmt, 0))] =
                (Self.text(stmt, 1) ?? "", sqlite3_column_int(stmt, 2) != 0)
        }
    }

    deinit { sqlite3_close(db) }

    func surahName(_ surah: Int) -> String? { surahNames[surah]?.name }

    /// Lines for `page`, or nil if the pack has no data for it.
    func page(_ page: Int) -> PageLayout? {
        var byLine: [Int: [LayoutWord]] = [:]
        let sql = """
            SELECT line, position, surah, ayah, word_index, glyph_code, char_type, text_uthmani
            FROM words WHERE page = ? ORDER BY line, position
            """
        do {
            try query(sql, bind: { sqlite3_bind_int($0, 1, Int32(page)) }) { stmt in
                let word = LayoutWord(
                    position: Int(sqlite3_column_int(stmt, 1)),
                    surah: Int(sqlite3_column_int(stmt, 2)),
                    ayah: Int(sqlite3_column_int(stmt, 3)),
                    wordIndex: Int(sqlite3_column_int(stmt, 4)),
                    glyph: Self.text(stmt, 5) ?? "",
                    charType: Self.text(stmt, 6) ?? "word",
                    textUthmani: Self.text(stmt, 7))
                byLine[Int(sqlite3_column_int(stmt, 0)), default: []].append(word)
            }
        } catch {
            return nil
        }
        guard let lastWordLine = byLine.keys.max() else { return nil }
        let lineCount = page <= 2 ? lastWordLine : Self.linesPerPage
        return PageLayout(page: page, lines: fillLines(byLine, count: lineCount))
    }

    /// Lines with no words are surah headers or basmalah lines. Work out which
    /// from where the following (or, at the page end, the previous) surah starts.
    private func fillLines(_ byLine: [Int: [LayoutWord]], count: Int) -> [LayoutLine] {
        var lines = [LayoutLine?](repeating: nil, count: count)
        for (line, words) in byLine where line <= count { lines[line - 1] = .words(words) }

        // Empty lines right above a line that starts a surah: header, then basmalah.
        for (line, words) in byLine where line <= count {
            guard let first = words.first, first.ayah == 1, first.wordIndex == 1 else { continue }
            var above = [LayoutLine]()
            if hasBasmalah(first.surah) { above.append(.basmalah) }
            above.append(header(first.surah))
            var i = line - 2
            for item in above where i >= 0 && lines[i] == nil {
                lines[i] = item
                i -= 1
            }
        }
        // Empty lines at the bottom: the next surah starts on the following page.
        if let lastSurah = byLine.values.joined().map(\.surah).max() {
            let next = lastSurah + 1
            var trailing = [LayoutLine]()
            trailing.append(header(next))
            if hasBasmalah(next) { trailing.append(.basmalah) }
            let firstEmpty = (lines.lastIndex { $0 != nil } ?? -1) + 1
            for (offset, item) in trailing.enumerated() where firstEmpty + offset < count {
                lines[firstEmpty + offset] = item
            }
        }
        return lines.map { $0 ?? .basmalah }
    }

    private func header(_ surah: Int) -> LayoutLine {
        .surahHeader(surah: surah, name: surahName(surah) ?? "")
    }

    private func hasBasmalah(_ surah: Int) -> Bool { surahNames[surah]?.basmalah ?? false }

    private func query(_ sql: String,
                       bind: (OpaquePointer?) -> Void = { _ in },
                       row: (OpaquePointer?) -> Void) throws {
        lock.lock(); defer { lock.unlock() }
        var stmt: OpaquePointer?
        guard sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK else {
            throw LayoutStoreError.query(String(cString: sqlite3_errmsg(db)))
        }
        defer { sqlite3_finalize(stmt) }
        bind(stmt)
        while true {
            let rc = sqlite3_step(stmt)
            if rc == SQLITE_ROW { row(stmt) } else if rc == SQLITE_DONE { break } else {
                throw LayoutStoreError.query(String(cString: sqlite3_errmsg(db)))
            }
        }
    }

    private static func text(_ stmt: OpaquePointer?, _ column: Int32) -> String? {
        sqlite3_column_text(stmt, column).map { String(cString: $0) }
    }
}
