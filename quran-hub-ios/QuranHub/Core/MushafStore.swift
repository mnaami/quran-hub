import Foundation

/// What the reader, index and chrome need from a riwayah's data pack.
/// `LayoutStore` adopts it for both Hafs (QPC V2 glyphs) and Warsh (KFGQPC QCF4 glyphs).
protocol MushafStore: AnyObject {
    var surahs: [SurahInfo] { get }
    var juz: [JuzInfo] { get }
    /// Start pages of the 240 quarter-hizb marks (index 0 = rub 1); may be empty.
    var rubStartPages: [Int] { get }
    func surahName(_ surah: Int) -> String?
    /// Lines for `page`, or nil when the pack has no data for it.
    func page(_ page: Int) -> PageLayout?
    /// Font to draw `page`'s `LayoutWord.glyph` strings with.
    func fontName(forPage page: Int) -> String?
    /// Uthmani words of `ayah`, without its number, for copy/share.
    func ayahWords(_ ayah: AyahRef) -> [String]
    /// Full-text search (FTS4 query from `QuranSearch.ftsQuery`): total count and the first `limit` hits
    /// in mushaf order. Nil when the pack has no search index (an older pack version).
    func search(fts: String, limit: Int) -> (count: Int, hits: [SearchHit])?
    /// Page where `ayah` starts, when known.
    func page(of ayah: AyahRef) -> Int?
    /// The glyph (and its font) the pack gives for a surah-name or basmalah line of a loaded page,
    /// `line` 1-based; nil when the reader draws its own (Hafs).
    func lineGlyph(page: Int, line: Int) -> (fontName: String, glyph: String)?
}

extension MushafStore {
    /// Juz containing the start of `page` (nil if the pack has no juz data).
    func juz(forPage page: Int) -> Int? {
        juz.last { $0.startPage <= page }?.number
    }

    /// Surah shown at the top of `page`: the surah of the page's first line,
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
}

/// The data pack for each riwayah (dev packs for now).
enum Mushaf {
    static func store(for riwayah: Riwayah) -> MushafStore? {
        switch riwayah {
        case .hafs: return hafs
        case .warsh: return warsh
        }
    }

    private static let lock = NSRecursiveLock()
    private static var hafsCache: LayoutStore??
    private static var warshCache: LayoutStore??

    static var hafs: LayoutStore? {
        lock.lock(); defer { lock.unlock() }
        if let hafsCache { return hafsCache }
        let store = LayoutStore.openBest()
        hafsCache = .some(store)
        return store
    }

    static var warsh: LayoutStore? {
        lock.lock(); defer { lock.unlock() }
        if let warshCache { return warshCache }
        let store = LayoutStore.openWarsh()
        warshCache = .some(store)
        return store
    }

    /// Reopen the stores (after packs are installed or removed).
    static func invalidate() {
        lock.lock()
        hafsCache = nil
        warshCache = nil
        lock.unlock()
        PageFontLoader.invalidate()
    }
}

/// Fills the lines that have no words with surah headers and basmalah lines.
enum PageLines {
    /// Empty lines right above a line that starts a surah become header (then
    /// basmalah when the surah has one); empty lines at the bottom belong to the
    /// surah that starts on the next page.
    static func fill(_ byLine: [Int: [LayoutWord]], count: Int,
                     hasBasmalah: (Int) -> Bool, name: (Int) -> String) -> [LayoutLine] {
        var lines = [LayoutLine?](repeating: nil, count: count)
        for (line, words) in byLine where line <= count { lines[line - 1] = .words(words) }

        for (line, words) in byLine where line <= count {
            guard let first = words.first, first.ayah == 1, first.wordIndex == 1 else { continue }
            var above = [LayoutLine]()
            if hasBasmalah(first.surah) { above.append(.basmalah) }
            above.append(.surahHeader(surah: first.surah, name: name(first.surah)))
            var i = line - 2
            for item in above where i >= 0 && lines[i] == nil {
                lines[i] = item
                i -= 1
            }
        }
        if let lastSurah = byLine.values.joined().map(\.surah).max(), lastSurah < 114 {
            let next = lastSurah + 1
            var trailing: [LayoutLine] = [.surahHeader(surah: next, name: name(next))]
            if hasBasmalah(next) { trailing.append(.basmalah) }
            let firstEmpty = (lines.lastIndex { $0 != nil } ?? -1) + 1
            for (offset, item) in trailing.enumerated() where firstEmpty + offset < count {
                lines[firstEmpty + offset] = item
            }
        }
        return lines.map { $0 ?? .basmalah }
    }
}

import SQLite3
/// SQLITE_TRANSIENT for sqlite3_bind_text (SQLite copies the string).
let SQLITE_TRANSIENT_ = unsafeBitCast(-1, to: sqlite3_destructor_type.self)
