import CoreGraphics
import Foundation

/// Where every word of a mushaf page sits, for drawing, hit testing and
/// highlighting. Pure geometry: glyph widths come in (measured at font size 1),
/// frames come out, so it can be unit-tested without a view.
///
/// All word lines share one font size: the largest that lets the widest line
/// fit. On regular pages every word line is justified to the full width, as in
/// the printed Madinah mushaf; the short opening pages (1 and 2) are centered.
struct PageGeometry {
    struct Metrics {
        var horizontalInset: CGFloat = 16
        /// Room for the juz / surah header under the status bar.
        var topInset: CGFloat = 80
        /// Space kept at the bottom for the page number.
        var bottomInset: CGFloat = 48
        /// Minimum gap between words, as a fraction of the font size.
        var wordGap: CGFloat = 0.12
        /// Largest font size as a fraction of the row height (QPC glyphs are tall).
        var maxFontToRow: CGFloat = 0.62
    }

    struct PlacedWord: Hashable {
        let word: LayoutWord
        /// The word's hit box: its glyph's horizontal extent, full row height.
        let frame: CGRect
    }

    enum Row {
        case words([PlacedWord])
        case surahHeader(surah: Int)
        case basmalah
    }

    let size: CGSize
    let fontSize: CGFloat
    let lineHeight: CGFloat
    /// One rect per layout line, top to bottom.
    let rowRects: [CGRect]
    let rows: [Row]
    /// Horizontal extent of the text block (inside the insets).
    let textRect: CGRect

    /// - Parameter unitWidths: per line, the width of each word's glyph at font size 1.
    init(layout: PageLayout, unitWidths: [[CGFloat]], size: CGSize, metrics: Metrics = Metrics()) {
        self.size = size
        let isOpening = layout.page <= 2
        let width = max(size.width - 2 * metrics.horizontalInset, 1)
        let available = max(size.height - metrics.topInset - metrics.bottomInset, 1)
        let rowCount = CGFloat(isOpening ? layout.lines.count + 4 : LayoutStore.linesPerPage)
        let lineHeight = available / rowCount
        self.lineHeight = lineHeight

        let fits = unitWidths.filter { !$0.isEmpty }.map { widths in
            width / (widths.reduce(0, +) + metrics.wordGap * CGFloat(widths.count - 1))
        }
        let fontSize = min(fits.min() ?? lineHeight, lineHeight * metrics.maxFontToRow)
        self.fontSize = fontSize

        let blockHeight = lineHeight * CGFloat(layout.lines.count)
        let top = metrics.topInset + (available - blockHeight) / 2
        let left = metrics.horizontalInset
        textRect = CGRect(x: left, y: top, width: width, height: blockHeight)

        var rowRects: [CGRect] = []
        var rows: [Row] = []
        for (index, line) in layout.lines.enumerated() {
            let rect = CGRect(x: left, y: top + CGFloat(index) * lineHeight, width: width, height: lineHeight)
            rowRects.append(rect)
            switch line {
            case .surahHeader(let surah, _):
                rows.append(.surahHeader(surah: surah))
            case .basmalah:
                rows.append(.basmalah)
            case .words(let words):
                let widths = (index < unitWidths.count ? unitWidths[index] : []).map { $0 * fontSize }
                guard widths.count == words.count else { rows.append(.words([])); continue }
                let natural = widths.reduce(0, +)
                let gaps = CGFloat(max(words.count - 1, 1))
                let minGap = fontSize * metrics.wordGap
                let spacing = isOpening ? minGap : max((width - natural) / gaps, minGap)
                let total = natural + spacing * CGFloat(words.count - 1)
                // Right to left: the first word starts at the right edge of the line.
                var x = rect.midX + total / 2
                var placed: [PlacedWord] = []
                for (word, w) in zip(words, widths) {
                    placed.append(PlacedWord(word: word,
                                             frame: CGRect(x: x - w, y: rect.minY, width: w, height: lineHeight)))
                    x -= w + spacing
                }
                rows.append(.words(placed))
            }
        }
        self.rowRects = rowRects
        self.rows = rows
    }

    var placedWords: [PlacedWord] {
        rows.flatMap { row -> [PlacedWord] in
            if case .words(let words) = row { return words }
            return []
        }
    }

    /// The word under `point`. Points in the gap between words snap to the
    /// nearest word on that line; headers, basmalah lines and margins return nil.
    func word(at point: CGPoint) -> LayoutWord? {
        guard let index = rowRects.firstIndex(where: { $0.minY <= point.y && point.y < $0.maxY }),
              case .words(let words) = rows[index], !words.isEmpty,
              point.x >= textRect.minX - 8, point.x <= textRect.maxX + 8
        else { return nil }
        if let hit = words.first(where: { $0.frame.minX <= point.x && point.x <= $0.frame.maxX }) {
            return hit.word
        }
        return words.min { distance($0.frame, point.x) < distance($1.frame, point.x) }?.word
    }

    func ayah(at point: CGPoint) -> AyahRef? { word(at: point)?.ayahRef }

    /// One rect per line covering `ayah`'s words on this page, for highlighting.
    func highlightRects(for ayah: AyahRef) -> [CGRect] {
        rows.compactMap { row -> CGRect? in
            guard case .words(let words) = row else { return nil }
            let frames = words.filter { $0.word.ayahRef == ayah }.map(\.frame)
            guard let first = frames.first else { return nil }
            return frames.dropFirst().reduce(first) { $0.union($1) }
        }
    }

    /// Row where `ayah` ends on this page (its number marker), else where it last appears.
    func markerRow(for ayah: AyahRef) -> CGRect? {
        var last: CGRect?
        for (rect, row) in zip(rowRects, rows) {
            guard case .words(let words) = row else { continue }
            if words.contains(where: { $0.word.ayahRef == ayah }) { last = rect }
        }
        return last
    }

    private func distance(_ frame: CGRect, _ x: CGFloat) -> CGFloat {
        x < frame.minX ? frame.minX - x : max(x - frame.maxX, 0)
    }
}
