import Foundation
import SQLite3
import UIKit

/// Read-only access to the Warsh text pack (`warsh_text.db`, KFGQPC Warsh v10,
/// see quran-hub-data/docs/warsh-sources.md). DEV/PROTOTYPE ONLY.
///
/// The source gives each ayah's page and start/end line, but not where a
/// multi-line ayah breaks between lines, so `page(_:)` approximates those
/// breaks by balancing word widths (see `WarshLineBreaker`).
final class WarshStore: MushafStore, @unchecked Sendable {
    /// The full pack installed by install_devpack.sh, else the committed pages 1-3 sample.
    /// The Warsh store: the downloaded `warsh-text` pack when installed, else a
    /// bundled dev pack (full, or the pages 1-3 sample as an offline fallback).
    static var devPack: WarshStore? { Mushaf.warsh }

    static func openBest() -> WarshStore? {
        let candidates = [PackStorage.shared.file(named: "warsh_text.db", kind: "text")]
            + ["warsh_text", "warsh_text_sample"].map { Bundle.main.url(forResource: $0, withExtension: "db") }
        for case let url? in candidates {
            if let store = try? WarshStore(url: url) { return store }
        }
        return nil
    }

    static let fontResource = "warsh.10"

    private var db: OpaquePointer?
    private let lock = NSLock()
    private var pageCache: [Int: PageLayout?] = [:]
    private(set) var surahs: [SurahInfo] = []
    private(set) var juz: [JuzInfo] = []
    /// The Warsh data has no hizb marks.
    let rubStartPages: [Int] = []
    private(set) var unitsPerEm = 2048

    struct Ayah {
        let ref: AyahRef
        let page: Int
        let pageEnd: Int
        let lineStart: Int
        let lineEnd: Int
        let text: String
    }

    init(url: URL) throws {
        let flags = SQLITE_OPEN_READONLY | SQLITE_OPEN_FULLMUTEX
        guard sqlite3_open_v2(url.path, &db, flags, nil) == SQLITE_OK else {
            sqlite3_close(db)
            throw LayoutStoreError.open(url.lastPathComponent)
        }
        // English meanings are not in the Warsh data; borrow them from the Hafs pack
        // (same surah order).
        let meanings = Dictionary(uniqueKeysWithValues:
            (LayoutStore.hafsDevPack?.surahs ?? []).map { ($0.number, $0.translatedName) })
        var surahs: [SurahInfo] = []
        try query("""
            SELECT number, name_arabic, name_en, revelation_place, verses_count, start_page
            FROM surahs ORDER BY number
            """) { stmt in
            let number = Int(sqlite3_column_int(stmt, 0))
            surahs.append(SurahInfo(
                number: number,
                nameArabic: Self.text(stmt, 1) ?? "",
                nameSimple: Self.text(stmt, 2) ?? "",
                translatedName: meanings[number] ?? "",
                isMadani: Self.text(stmt, 3) == "madinah",
                versesCount: Int(sqlite3_column_int(stmt, 4)),
                startPage: Int(sqlite3_column_int(stmt, 5))))
        }
        var juz: [JuzInfo] = []
        try query("SELECT number, start_page, start_surah, start_ayah FROM juz ORDER BY number") { stmt in
            juz.append(JuzInfo(number: Int(sqlite3_column_int(stmt, 0)),
                               startPage: Int(sqlite3_column_int(stmt, 1)),
                               start: AyahRef(surah: Int(sqlite3_column_int(stmt, 2)),
                                              ayah: Int(sqlite3_column_int(stmt, 3)))))
        }
        self.surahs = surahs
        self.juz = juz
        try? query("SELECT value FROM meta WHERE key = 'units_per_em'") {
            if let value = Self.text($0, 0).flatMap(Int.init) { self.unitsPerEm = value }
        }
    }

    /// HarfBuzz shaping for every word of the given ayat, keyed by (ayah, word index).
    func shapedWords(for ayahs: [AyahRef]) -> [AyahRef: [Int: ShapedGlyphs]] {
        var result: [AyahRef: [Int: ShapedGlyphs]] = [:]
        for ayah in ayahs {
            try? query("SELECT word_index, glyphs FROM shaped WHERE surah = ? AND ayah = ?", bind: {
                sqlite3_bind_int($0, 1, Int32(ayah.surah))
                sqlite3_bind_int($0, 2, Int32(ayah.ayah))
            }) { stmt in
                if let encoded = Self.text(stmt, 1),
                   let shaped = ShapedGlyphs(encoded: encoded, unitsPerEm: self.unitsPerEm) {
                    result[ayah, default: [:]][Int(sqlite3_column_int(stmt, 0))] = shaped
                }
            }
        }
        return result
    }

    deinit { sqlite3_close(db) }

    func surahName(_ surah: Int) -> String? {
        surahs.first { $0.number == surah }?.nameArabic
    }

    func fontName(forPage page: Int) -> String? {
        PageFontLoader.postScriptName(file: "\(Self.fontResource).ttf", packKind: "text")
    }

    /// Words of the ayah without the trailing ayah number.
    func ayahWords(_ ayah: AyahRef) -> [String] {
        var text: String?
        try? query("SELECT text FROM ayahs WHERE surah = ? AND ayah = ?", bind: {
            sqlite3_bind_int($0, 1, Int32(ayah.surah))
            sqlite3_bind_int($0, 2, Int32(ayah.ayah))
        }) { text = Self.text($0, 0) }
        return text.map(Self.wordsWithoutNumber) ?? []
    }

    /// All ayat that appear on `page`, in order.
    func ayahs(onPage page: Int) -> [Ayah] {
        var result: [Ayah] = []
        try? query("""
            SELECT surah, ayah, page, page_end, line_start, line_end, text FROM ayahs
            WHERE page = ?1 OR page_end = ?1 ORDER BY surah, ayah
            """, bind: { sqlite3_bind_int($0, 1, Int32(page)) }) { stmt in
            result.append(Ayah(ref: AyahRef(surah: Int(sqlite3_column_int(stmt, 0)),
                                            ayah: Int(sqlite3_column_int(stmt, 1))),
                               page: Int(sqlite3_column_int(stmt, 2)),
                               pageEnd: Int(sqlite3_column_int(stmt, 3)),
                               lineStart: Int(sqlite3_column_int(stmt, 4)),
                               lineEnd: Int(sqlite3_column_int(stmt, 5)),
                               text: Self.text(stmt, 6) ?? ""))
        }
        return result
    }

    func page(_ page: Int) -> PageLayout? {
        lock.lock()
        if let cached = pageCache[page] { lock.unlock(); return cached }
        lock.unlock()
        let layout = loadPage(page)
        lock.lock(); pageCache[page] = .some(layout); lock.unlock()
        return layout
    }

    private func loadPage(_ page: Int) -> PageLayout? {
        let ayahs = ayahs(onPage: page)
        guard !ayahs.isEmpty, let font = fontName(forPage: page) else { return nil }
        let shaped = shapedWords(for: ayahs.map(\.ref))
        let byLine = WarshLineBreaker.breakLines(ayahs, page: page, fontName: font, shaped: shaped)
        guard let lastLine = byLine.keys.max() else { return nil }
        let count = page <= 2 ? lastLine : LayoutStore.linesPerPage
        // In the Warsh mushaf every surah but at-Tawbah opens with a basmalah line,
        // al-Fatiha included (its basmalah is not a numbered ayah).
        let lines = PageLines.fill(byLine, count: count,
                                   hasBasmalah: { $0 != 9 },
                                   name: { self.surahName($0) ?? "" })
        return PageLayout(page: page, lines: lines)
    }

    /// Splits an ayah's text into words, dropping the trailing ayah number.
    static func wordsWithoutNumber(_ text: String) -> [String] {
        var words = text.split(whereSeparator: { $0 == " " }).map(String.init)
        if let last = words.last {
            let stripped = last.replacingOccurrences(of: "\u{00A0}?[٠-٩]+$", with: "", options: .regularExpression)
            if stripped.isEmpty { words.removeLast() } else { words[words.count - 1] = stripped }
        }
        return words.filter { !$0.isEmpty }
    }

    // MARK: Search (tables added by quran-hub-data/scripts/build_search.py)

    func search(fts: String, limit: Int) -> (count: Int, hits: [SearchHit])? {
        var count = 0
        var hits: [SearchHit] = []
        do {
            try query("SELECT COUNT(*) FROM search_fts WHERE search_fts MATCH ?", bind: {
                sqlite3_bind_text($0, 1, fts, -1, SQLITE_TRANSIENT_)
            }) { count = Int(sqlite3_column_int($0, 0)) }
            try query("""
                SELECT a.surah, a.ayah, a.page, a.text, a.alt FROM search_fts f JOIN search_ayahs a ON a.id = f.rowid
                WHERE search_fts MATCH ? ORDER BY a.id LIMIT ?
                """, bind: {
                    sqlite3_bind_text($0, 1, fts, -1, SQLITE_TRANSIENT_)
                    sqlite3_bind_int($0, 2, Int32(limit))
                }) { stmt in
                hits.append(SearchHit(ayah: AyahRef(surah: Int(sqlite3_column_int(stmt, 0)), ayah: Int(sqlite3_column_int(stmt, 1))),
                                      page: Int(sqlite3_column_int(stmt, 2)),
                                      text: sqlite3_column_text(stmt, 3).map { String(cString: $0) } ?? "",
                                      alt: sqlite3_column_text(stmt, 4).map { String(cString: $0) } ?? ""))
            }
        } catch {
            return nil
        }
        return (count, hits)
    }

    func page(of ayah: AyahRef) -> Int? {
        var page: Int?
        try? query("SELECT page FROM search_ayahs WHERE surah = ? AND ayah = ?", bind: {
            sqlite3_bind_int($0, 1, Int32(ayah.surah))
            sqlite3_bind_int($0, 2, Int32(ayah.ayah))
        }) { page = Int(sqlite3_column_int($0, 0)) }
        return page
    }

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

/// Approximates Warsh line breaks from per-ayah line ranges.
///
/// Known: each ayah's first and last line. Unknown: where a multi-line ayah
/// breaks. Each line is filled up to a target width (the page's text width
/// spread over its text lines), never taking words from an ayah that starts on
/// a later line, always finishing ayat that end on this line, and leaving at
/// least one word for each line an unfinished ayah still has to reach.
enum WarshLineBreaker {
    struct Token {
        let ayah: AyahRef
        let wordIndex: Int
        let text: String
        let width: CGFloat
        let shaped: ShapedGlyphs?
        /// Lines on this page (1-15) where the token's ayah starts / ends;
        /// 0 = started on the previous page, 16 = ends on the next page.
        let firstLine: Int
        let lastLine: Int
    }

    static func breakLines(_ ayahs: [WarshStore.Ayah], page: Int, fontName: String,
                           shaped: [AyahRef: [Int: ShapedGlyphs]] = [:]) -> [Int: [LayoutWord]] {
        let font = UIFont(name: fontName, size: 20) ?? .systemFont(ofSize: 20)
        let space = (" " as NSString).size(withAttributes: [.font: font]).width
        var tokens: [Token] = []
        for ayah in ayahs {
            let first = ayah.page == page ? ayah.lineStart : 0
            let last = ayah.pageEnd == page ? ayah.lineEnd : 16
            // Keep the ayah number on its last word (it is joined by a no-break space).
            let words = ayah.text.split(whereSeparator: { $0 == " " }).map(String.init)
            var all = words.enumerated().map { index, word in
                let glyphs = shaped[ayah.ref]?[index + 1]
                return Token(ayah: ayah.ref, wordIndex: index + 1, text: word,
                             width: glyphs.map { $0.unitWidth * 20 }
                                ?? (word as NSString).size(withAttributes: [.font: font]).width,
                             shaped: glyphs, firstLine: first, lastLine: last)
            }
            // An ayah over a page break: keep only this page's share, split by the
            // number of lines it has on each page.
            if ayah.page != ayah.pageEnd {
                let linesTotal = (16 - ayah.lineStart) + ayah.lineEnd
                let cut = Int((Double(all.count) * Double(16 - ayah.lineStart) / Double(linesTotal)).rounded())
                all = ayah.page == page ? Array(all.prefix(max(cut, 1))) : Array(all.dropFirst(min(cut, all.count - 1)))
            }
            tokens += all
        }
        return fill(tokens, space: space)
    }

    /// Greedy fill under the line constraints. Exposed for tests.
    static func fill(_ tokens: [Token], space: CGFloat) -> [Int: [LayoutWord]] {
        guard !tokens.isEmpty else { return [:] }
        let firstLine = max(tokens.map(\.firstLine).min() ?? 1, 1)
        let lastLine = min(tokens.map(\.lastLine).max() ?? 15, 15)
        let textLines = max(lastLine - firstLine + 1, 1)
        let total = tokens.reduce(0) { $0 + $1.width + space }
        let target = total / CGFloat(textLines)

        var result: [Int: [LayoutWord]] = [:]
        var index = 0
        for line in firstLine...lastLine where index < tokens.count {
            var width: CGFloat = 0
            var placed: [Token] = []
            while index < tokens.count {
                let token = tokens[index]
                if token.firstLine > line { break }              // starts on a later line
                let mustFinish = token.lastLine <= line          // its ayah ends here
                // Words of this ayah still to place, and lines it still has after this one.
                let remaining = tokens[index...].prefix { $0.ayah == token.ayah }.count
                let linesLeft = min(token.lastLine, lastLine) - line
                let fits = width + token.width <= target * 1.04 || placed.isEmpty
                if !mustFinish && (!fits || remaining <= linesLeft) { break }
                placed.append(token)
                width += token.width + space
                index += 1
            }
            if !placed.isEmpty {
                result[line] = placed.enumerated().map { position, token in
                    LayoutWord(position: position + 1, surah: token.ayah.surah, ayah: token.ayah.ayah,
                               wordIndex: token.wordIndex, glyph: token.text,
                               charType: "word", textUthmani: token.text, shaped: token.shaped)
                }
            }
        }
        // Anything left (shouldn't happen) goes on the last line.
        if index < tokens.count {
            var last = result[lastLine] ?? []
            for token in tokens[index...] {
                last.append(LayoutWord(position: last.count + 1, surah: token.ayah.surah, ayah: token.ayah.ayah,
                                       wordIndex: token.wordIndex, glyph: token.text,
                                       charType: "word", textUthmani: token.text, shaped: token.shaped))
            }
            result[lastLine] = last
        }
        return result
    }
}
