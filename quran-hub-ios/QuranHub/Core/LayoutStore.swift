import Foundation
import SQLite3

/// One word (or ayah-number marker) on a mushaf line.
struct LayoutWord: Hashable {
    let position: Int
    let surah: Int
    let ayah: Int
    let wordIndex: Int
    /// QPC / QCF4 glyph code; draw it with the page's font.
    let glyph: String
    /// `word`, `end` (ayah-number marker) or `sajda` (Warsh sajda mark).
    let charType: String
    let textUthmani: String?

    var ayahRef: AyahRef { AyahRef(surah: surah, ayah: ayah) }
    var isMarker: Bool { charType == "end" }
}

/// A row of the printed page.
enum LayoutLine: Hashable {
    case words([LayoutWord])
    case surahHeader(surah: Int, name: String)
    case basmalah
}

extension Locale {
    /// True when the app UI is in Arabic.
    var isArabicUI: Bool { language.languageCode == .arabic }
}

extension SurahInfo {
    /// The name in the UI language: Arabic in the Arabic UI, the transliteration otherwise.
    func displayName(_ locale: Locale) -> String { locale.isArabicUI ? nameArabic : nameSimple }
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
final class LayoutStore: MushafStore, @unchecked Sendable {
    /// Lines on a regular Madinah page. Pages 1 and 2 are shorter.
    static let linesPerPage = 15

    /// The dev-only Hafs pack bundled under Resources/DevPack, if present:
    /// the full pack installed by quran-hub-data/scripts/install_devpack.sh,
    /// else the committed pages 1-3 sample.
    /// The Hafs store: the downloaded `hafs-layout` pack when installed, else a
    /// bundled dev pack (full, or the pages 1-3 sample as an offline fallback).
    static var hafsDevPack: LayoutStore? { Mushaf.hafs }

    static func openBest() -> LayoutStore? { openBest(database: "hafs_layout") }

    /// The Warsh store: KFGQPC's official word layout and QCF4 fonts (`warsh-layout` pack),
    /// else the bundled pages 1-3 sample.
    static func openWarsh() -> LayoutStore? { openBest(database: "warsh_layout") }

    /// The downloaded pack's `<database>.db`, else a bundled full or pages 1-3 sample copy.
    private static func openBest(database: String) -> LayoutStore? {
        let candidates = [PackStorage.shared.file(named: "\(database).db", kind: "layout")]
            + [database, "\(database)_sample"].map { Bundle.main.url(forResource: $0, withExtension: "db") }
        for case let url? in candidates {
            if let store = try? LayoutStore(url: url) { return store }
        }
        return nil
    }

    private var db: OpaquePointer?
    private let lock = NSLock()
    private var surahNames: [Int: (name: String, basmalah: Bool)] = [:]
    /// Pages already read; nil entries mean "no data for this page".
    private var pageCache: [Int: PageLayout?] = [:]
    private(set) var surahs: [SurahInfo] = []
    private(set) var juz: [JuzInfo] = []
    /// Start pages of the 240 quarter-hizb marks (index 0 = rub 1); empty for older packs.
    private(set) var rubStartPages: [Int] = []
    /// Font file per page when the pack has several page fonts per file (KFGQPC QCF4, Warsh and
    /// Hafs); empty for the older QPC Hafs pack, which uses `p{page}.ttf`.
    private var pageFonts: [Int: String] = [:]
    /// Whether surah-name and basmalah lines come from the pack (`line_glyphs`, KFGQPC packs).
    private var hasLineGlyphs = false
    /// Surah-name / basmalah glyphs of loaded pages, by page then line.
    private var lineGlyphCache: [Int: [Int: LineGlyph]] = [:]

    struct LineGlyph {
        let isSurahName: Bool
        let surah: Int
        let fontFile: String
        let glyph: String
    }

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
        var fonts: [Int: String] = [:]
        try? query("SELECT page, font_file FROM page_fonts") { fonts[Int(sqlite3_column_int($0, 0))] = Self.text($0, 1) }
        pageFonts = fonts
        try? query("SELECT 1 FROM sqlite_master WHERE name = 'line_glyphs'") { _ in hasLineGlyphs = true }
    }

    deinit { sqlite3_close(db) }

    func surahName(_ surah: Int) -> String? { surahNames[surah]?.name }

    /// Hafs basmalah glyphs: the words of al-Fatiha 1:1 (without its number marker),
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

    func fontName(forPage page: Int) -> String? {
        guard let file = pageFonts[page] else { return PageFontLoader.postScriptName(forPage: page) }
        return PageFontLoader.postScriptName(file: file, packKinds: ["fonts", "layout"])
    }

    func lineGlyph(page: Int, line: Int) -> (fontName: String, glyph: String)? {
        lock.lock(); let glyph = lineGlyphCache[page]?[line]; lock.unlock()
        guard let glyph, let font = PageFontLoader.postScriptName(file: glyph.fontFile, packKinds: ["layout", "fonts"])
        else { return nil }
        return (font, glyph.glyph)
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
        if hasLineGlyphs { return PageLayout(page: page, lines: packLines(page, byLine, count: lineCount)) }
        return PageLayout(page: page, lines: fillLines(byLine, count: lineCount))
    }

    /// Lines when the pack places surah names and basmalahs itself (Warsh).
    private func packLines(_ page: Int, _ byLine: [Int: [LayoutWord]], count: Int) -> [LayoutLine] {
        var glyphs: [Int: LineGlyph] = [:]
        try? query("SELECT line, kind, surah, font_file, glyph_code FROM line_glyphs WHERE page = ?",
                   bind: { sqlite3_bind_int($0, 1, Int32(page)) }) { stmt in
            glyphs[Int(sqlite3_column_int(stmt, 0))] = LineGlyph(
                isSurahName: Self.text(stmt, 1) == "surah", surah: Int(sqlite3_column_int(stmt, 2)),
                fontFile: Self.text(stmt, 3) ?? "", glyph: Self.text(stmt, 4) ?? "")
        }
        lock.lock(); lineGlyphCache[page] = glyphs; lock.unlock()
        return (1...max(count, glyphs.keys.max() ?? 0)).map { line in
            if let words = byLine[line] { return .words(words) }
            guard let glyph = glyphs[line] else { return .words([]) }
            return glyph.isSurahName ? .surahHeader(surah: glyph.surah, name: surahName(glyph.surah) ?? "") : .basmalah
        }
    }

    private func fillLines(_ byLine: [Int: [LayoutWord]], count: Int) -> [LayoutLine] {
        PageLines.fill(byLine, count: count,
                       hasBasmalah: { self.surahNames[$0]?.basmalah ?? false },
                       name: { self.surahName($0) ?? "" })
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
