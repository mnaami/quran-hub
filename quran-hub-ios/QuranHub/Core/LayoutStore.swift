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

struct SurahInfo: Hashable, Identifiable {
    let number: Int
    let nameArabic: String
    /// English transliteration, e.g. "Al-Fatihah".
    let nameSimple: String
    /// English meaning, e.g. "The Opener".
    let translatedName: String
    let isMadani: Bool
    let versesCount: Int
    /// Nil when the pack has no layout for the surah's first page.
    let startPage: Int?

    var id: Int { number }
}

struct JuzInfo: Hashable, Identifiable {
    let number: Int
    let startPage: Int
    let start: AyahRef

    var id: Int { number }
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

    /// The dev-only Hafs pack bundled under Resources/DevPack, if present:
    /// the full pack installed by quran-hub-data/scripts/install_devpack.sh,
    /// else the committed pages 1-3 sample.
    static let hafsDevPack: LayoutStore? = {
        for name in ["hafs_layout", "hafs_layout_sample"] {
            if let url = Bundle.main.url(forResource: name, withExtension: "db"),
               let store = try? LayoutStore(url: url) {
                return store
            }
        }
        return nil
    }()

    private var db: OpaquePointer?
    private let lock = NSLock()
    private var surahNames: [Int: (name: String, basmalah: Bool)] = [:]
    /// Pages already read; nil entries mean "no data for this page".
    private var pageCache: [Int: PageLayout?] = [:]
    private(set) var surahs: [SurahInfo] = []
    private(set) var juz: [JuzInfo] = []
    /// Start pages of the 240 quarter-hizb marks (index 0 = rub 1); empty for older packs.
    private(set) var rubStartPages: [Int] = []

    init(url: URL) throws {
        let flags = SQLITE_OPEN_READONLY | SQLITE_OPEN_FULLMUTEX
        guard sqlite3_open_v2(url.path, &db, flags, nil) == SQLITE_OK else {
            let message = db.map { String(cString: sqlite3_errmsg($0)) } ?? "unknown error"
            sqlite3_close(db)
            throw LayoutStoreError.open(message)
        }
        var surahs: [SurahInfo] = []
        var juz: [JuzInfo] = []
        let surahSQL = """
            SELECT number, name_arabic, name_simple, translated_name_en, revelation_place,
                   verses_count, bismillah_pre, start_page
            FROM surahs ORDER BY number
            """
        try query(surahSQL) { stmt in
            surahs.append(SurahInfo(
                number: Int(sqlite3_column_int(stmt, 0)),
                nameArabic: Self.text(stmt, 1) ?? "",
                nameSimple: Self.text(stmt, 2) ?? "",
                translatedName: Self.text(stmt, 3) ?? "",
                isMadani: Self.text(stmt, 4) == "madinah",
                versesCount: Int(sqlite3_column_int(stmt, 5)),
                startPage: sqlite3_column_type(stmt, 7) == SQLITE_NULL ? nil : Int(sqlite3_column_int(stmt, 7))))
            surahNames[surahs.last!.number] = (surahs.last!.nameArabic, sqlite3_column_int(stmt, 6) != 0)
        }
        try query("SELECT number, start_page, start_surah, start_ayah FROM juz ORDER BY number") { stmt in
            juz.append(JuzInfo(
                number: Int(sqlite3_column_int(stmt, 0)),
                startPage: Int(sqlite3_column_int(stmt, 1)),
                start: AyahRef(surah: Int(sqlite3_column_int(stmt, 2)), ayah: Int(sqlite3_column_int(stmt, 3)))))
        }
        self.surahs = surahs
        self.juz = juz
        var rub: [Int] = []
        try? query("SELECT start_page FROM rub ORDER BY number") { rub.append(Int(sqlite3_column_int($0, 0))) }
        rubStartPages = rub
    }

    deinit { sqlite3_close(db) }

    func surahName(_ surah: Int) -> String? { surahNames[surah]?.name }

    /// Basmalah glyphs: the words of al-Fatiha 1:1 (without its number marker),
    /// drawn with the page 1 font. QPC V2 has no separate basmalah font on the CDN.
    private(set) lazy var basmalahGlyphs: [String] = {
        var glyphs: [String] = []
        try? query("""
            SELECT glyph_code FROM words
            WHERE surah = 1 AND ayah = 1 AND char_type = 'word' ORDER BY word_index
            """) { glyphs.append(Self.text($0, 0) ?? "") }
        return glyphs
    }()

    /// Uthmani text of the words of `ayah` (any page in the pack), in order.
    func ayahWords(_ ayah: AyahRef) -> [String] {
        var words: [String] = []
        try? query("""
            SELECT text_uthmani FROM words
            WHERE surah = ? AND ayah = ? AND char_type = 'word' ORDER BY word_index
            """, bind: {
                sqlite3_bind_int($0, 1, Int32(ayah.surah))
                sqlite3_bind_int($0, 2, Int32(ayah.ayah))
            }) { stmt in
            if let text = Self.text(stmt, 0) { words.append(text) }
        }
        return words
    }

    /// Juz containing the start of `page` (nil if the pack has no juz data).
    func juz(forPage page: Int) -> Int? {
        juz.last { $0.startPage <= page }?.number
    }

    /// Surah shown at the top of `page`: the surah of the page's first word,
    /// or the last surah starting on or before the page when no data is loaded.
    func surah(forPage page: Int) -> SurahInfo? {
        if let layout = self.page(page) {
            for line in layout.lines {
                if case .surahHeader(let surah, _) = line { return surahs.first { $0.number == surah } }
                if case .words(let words) = line, let first = words.first {
                    return surahs.first { $0.number == first.surah }
                }
            }
        }
        return surahs.last { ($0.startPage ?? .max) <= page }
    }

    /// Lines for `page`, or nil if the pack has no data for it. Cached.
    func page(_ page: Int) -> PageLayout? {
        lock.lock()
        if let cached = pageCache[page] { lock.unlock(); return cached }
        lock.unlock()
        let layout = loadPage(page)
        lock.lock(); pageCache[page] = .some(layout); lock.unlock()
        return layout
    }

    private func loadPage(_ page: Int) -> PageLayout? {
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
