import CoreGraphics
import Foundation

/// Mushaf position math shared by the page progress styles. Pure and testable.
///
/// Tracks run right to left like the mushaf: page 1 sits at the right end
/// (x = width), the last page at the left end (x = 0).
struct PageProgress {
    struct JuzSegment: Hashable {
        let juz: Int
        let startPage: Int
        let endPage: Int
    }

    struct HizbQuarter: Hashable {
        /// 1...60
        let hizb: Int
        /// 0 = start of the hizb, 1 = ¼, 2 = ½, 3 = ¾
        let quarter: Int

        /// "31 ¼", with the hizb number in `locale`'s digits.
        func label(locale: Locale) -> String { Digits.format(hizb, locale: locale) + ["", " ¼", " ½", " ¾"][quarter] }
    }

    let pageCount: Int
    /// Juz start pages in order (index 0 = juz 1).
    let juzStarts: [Int]
    /// Quarter-hizb start pages in order (index 0 = rub 1). May be empty.
    let rubStarts: [Int]
    /// (surah number, start page), in order.
    let surahStarts: [(surah: Int, page: Int)]
    /// Arabic surah name lookup (from the riwayah's store).
    var surahName: (Int) -> String? = { _ in nil }
    /// Surahs with text on a page, in order, when the layout is known (from the store).
    var surahsOnPage: (Int) -> [Int]? = { _ in nil }

    /// The surahs around a page, for the scrub preview.
    struct Neighborhood: Equatable {
        /// The surah before the first one on the page, with its start page.
        let previous: SurahStart?
        /// Surahs on the page (several on short-surah pages like 604).
        let current: [SurahStart]
        /// The surah after the last one on the page.
        let next: SurahStart?
    }

    struct SurahStart: Equatable, Hashable {
        let surah: Int
        let page: Int
    }

    init(pageCount: Int, juzStarts: [Int], rubStarts: [Int] = [], surahStarts: [(surah: Int, page: Int)] = []) {
        self.pageCount = max(pageCount, 1)
        self.juzStarts = juzStarts
        self.rubStarts = rubStarts
        self.surahStarts = surahStarts
    }

    init(store: MushafStore, pageCount: Int) {
        self.init(pageCount: pageCount,
                  juzStarts: store.juz.map(\.startPage),
                  rubStarts: store.rubStartPages,
                  surahStarts: store.surahs.compactMap { s in s.startPage.map { (s.number, $0) } })
        surahName = { [weak store] in store?.surahName($0) }
        surahsOnPage = { [weak store] page in
            guard let lines = store?.page(page)?.lines else { return nil }
            var out: [Int] = []
            for line in lines {
                let surah: Int?
                switch line {
                case .surahHeader(let s, _): surah = s
                case .words(let words): surah = words.first?.surah
                default: surah = nil
                }
                if let surah, out.last != surah { out.append(surah) }
            }
            return out.isEmpty ? nil : out
        }
    }

    // MARK: Position <-> page (right to left)

    func clamp(_ page: Int) -> Int { min(max(page, 1), pageCount) }

    /// Fraction of the track from the left edge: 1 for page 1, 0 for the last page.
    func fraction(forPage page: Int) -> CGFloat {
        guard pageCount > 1 else { return 1 }
        return 1 - CGFloat(clamp(page) - 1) / CGFloat(pageCount - 1)
    }

    func x(forPage page: Int, width: CGFloat) -> CGFloat { fraction(forPage: page) * width }

    /// Page under `x` on a track of `width`, clamped to the mushaf.
    func page(atX x: CGFloat, width: CGFloat) -> Int {
        guard width > 0, pageCount > 1 else { return 1 }
        let fraction = min(max(x / width, 0), 1)
        return clamp(Int(((1 - fraction) * CGFloat(pageCount - 1)).rounded()) + 1)
    }

    // MARK: Juz, hizb, surah

    var juzSegments: [JuzSegment] {
        juzStarts.enumerated().map { index, start in
            let end = index + 1 < juzStarts.count ? max(juzStarts[index + 1] - 1, start) : pageCount
            return JuzSegment(juz: index + 1, startPage: start, endPage: end)
        }
    }

    func juz(forPage page: Int) -> Int? {
        guard let index = juzStarts.lastIndex(where: { $0 <= page }) else { return nil }
        return index + 1
    }

    /// Hizb quarter in effect at the top of `page` (the last mark on or before it).
    func hizbQuarter(forPage page: Int) -> HizbQuarter? {
        guard let index = rubStarts.lastIndex(where: { $0 <= page }) else { return nil }
        return HizbQuarter(hizb: index / 4 + 1, quarter: index % 4)
    }

    func surah(forPage page: Int) -> Int? {
        surahStarts.last { $0.page <= page }?.surah
    }

    func startPage(ofSurah surah: Int) -> Int? { surahStarts.first { $0.surah == surah }?.page }

    func neighborhood(forPage page: Int) -> Neighborhood? {
        let page = clamp(page)
        var onPage = surahsOnPage(page) ?? []
        if onPage.isEmpty {
            // Without layout data: the surah in effect plus any that start on this page.
            let starting = surahStarts.filter { $0.page == page }.map(\.surah)
            if let top = surahStarts.last(where: { $0.page < page })?.surah { onPage.append(top) }
            onPage += starting.filter { !onPage.contains($0) }
        }
        guard let first = onPage.first, let last = onPage.last else { return nil }
        func start(_ surah: Int) -> SurahStart? { startPage(ofSurah: surah).map { SurahStart(surah: surah, page: $0) } }
        return Neighborhood(previous: first > 1 ? start(first - 1) : nil,
                            current: onPage.compactMap(start),
                            next: last < 114 ? start(last + 1) : nil)
    }

    /// Full pages after `page` before the next surah begins (0 when the next
    /// surah starts on this page or the next one).
    func pagesLeftInSurah(fromPage page: Int) -> Int? {
        guard let index = surahStarts.lastIndex(where: { $0.page <= page }) else { return nil }
        let nextStart = index + 1 < surahStarts.count ? surahStarts[index + 1].page : pageCount + 1
        return max(nextStart - 1 - page, 0)
    }

    /// Juz start nearest to `page` within `radius` pages, for snapping.
    func juzStart(near page: Int, radius: Int) -> Int? {
        juzStarts.min { abs($0 - page) < abs($1 - page) }.flatMap { abs($0 - page) <= radius ? $0 : nil }
    }
}
