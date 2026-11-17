import SwiftUI
import UIKit

/// One mushaf page.
///
/// - `.text`: lines and word glyph codes for `pageNumber` come from the layout DB
///   and are drawn with the page's QPC font, one line per row, justified.
///   Falls back to a placeholder when there is no data for the page.
/// - `.image`: planned. Draw the page image and overlay ayah / word boxes from the
///   coordinates DB for highlighting and long-press.
struct MushafPageView: View {
    let pageNumber: Int
    let riwayah: Riwayah
    let mode: MushafMode

    var body: some View {
        Group {
            if mode == .text, riwayah == .hafs,
               let layout = LayoutStore.hafsDevPack?.page(pageNumber),
               let fontName = PageFontLoader.postScriptName(forPage: pageNumber) {
                MushafTextPage(layout: layout, fontName: fontName)
            } else {
                placeholder
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        // Page content itself is laid out in its natural direction.
        .environment(\.layoutDirection, .leftToRight)
        .accessibilityElement(children: .combine)
        .accessibilityLabel(Text("Page \(pageNumber)"))
    }

    private var placeholder: some View {
        VStack(spacing: 12) {
            Spacer()
            Image(systemName: mode == .text ? "textformat" : "photo")
                .font(.system(size: 40, weight: .light))
                .foregroundStyle(.secondary)
            Text(riwayah.localizedName)
                .font(.title2.weight(.semibold))
            Text(mode.localizedName)
                .foregroundStyle(.secondary)
            Spacer()
            PageNumber(page: pageNumber)
        }
    }
}

private struct PageNumber: View {
    let page: Int

    var body: some View {
        Text(page, format: .number)
            .font(.footnote.monospacedDigit())
            .foregroundStyle(.secondary)
            .padding(.bottom, 24)
    }
}

/// Draws a page from its layout with the page's glyph font.
///
/// All word lines share one font size: the largest that lets the widest line fit.
/// On regular pages every word line is then justified to the full width, as in
/// the printed Madinah mushaf; the short opening pages (1 and 2) are centered.
private struct MushafTextPage: View {
    let layout: PageLayout
    let fontName: String

    /// Minimum gap between words, as a fraction of the font size.
    private static let wordGap: CGFloat = 0.12
    /// Width of each glyph at font size 1, by line index.
    private let unitWidths: [[CGFloat]]

    init(layout: PageLayout, fontName: String) {
        self.layout = layout
        self.fontName = fontName
        unitWidths = Self.measure(layout, fontName: fontName)
    }

    /// Glyph measurements per page, kept so swiping back and forth (and parent
    /// re-renders) don't measure the same page again.
    private static let widthCache: NSCache<NSNumber, Box> = {
        let cache = NSCache<NSNumber, Box>()
        cache.countLimit = 40
        return cache
    }()

    private final class Box {
        let value: [[CGFloat]]
        init(_ value: [[CGFloat]]) { self.value = value }
    }

    private static func measure(_ layout: PageLayout, fontName: String) -> [[CGFloat]] {
        let key = NSNumber(value: layout.page)
        if let cached = widthCache.object(forKey: key) { return cached.value }
        let reference: CGFloat = 100
        let font = UIFont(name: fontName, size: reference) ?? .systemFont(ofSize: reference)
        let widths = layout.lines.map { line -> [CGFloat] in
            guard case .words(let words) = line else { return [] }
            return words.map { ($0.glyph as NSString).size(withAttributes: [.font: font]).width / reference }
        }
        widthCache.setObject(Box(widths), forKey: key)
        return widths
    }

    private var isOpeningPage: Bool { layout.page <= 2 }

    var body: some View {
        GeometryReader { geo in
            let width = geo.size.width - 32
            let rows = CGFloat(isOpeningPage ? layout.lines.count + 4 : LayoutStore.linesPerPage)
            let lineHeight = (geo.size.height - 24) / rows
            let size = fontSize(width: width, lineHeight: lineHeight)

            VStack(spacing: 0) {
                Spacer(minLength: 0)
                ForEach(Array(layout.lines.enumerated()), id: \.offset) { index, line in
                    row(line, index: index, width: width, fontSize: size)
                        .frame(width: width, height: lineHeight)
                }
                Spacer(minLength: 0)
                PageNumber(page: layout.page)
            }
            .frame(width: geo.size.width, height: geo.size.height)
        }
        .padding(.top, 44)
    }

    private func fontSize(width: CGFloat, lineHeight: CGFloat) -> CGFloat {
        let fits = unitWidths.filter { !$0.isEmpty }.map { widths in
            width / (widths.reduce(0, +) + Self.wordGap * CGFloat(widths.count - 1))
        }
        let byWidth = fits.min() ?? lineHeight
        // QPC glyphs are tall; keep them inside their row.
        return min(byWidth, lineHeight * 0.62)
    }

    @ViewBuilder
    private func row(_ line: LayoutLine, index: Int, width: CGFloat, fontSize: CGFloat) -> some View {
        switch line {
        case .words(let words):
            let widths = unitWidths[index].map { $0 * fontSize }
            let natural = widths.reduce(0, +)
            let gaps = CGFloat(max(words.count - 1, 1))
            let spacing = isOpeningPage
                ? fontSize * Self.wordGap
                : max((width - natural) / gaps, fontSize * Self.wordGap)
            HStack(spacing: spacing) {
                ForEach(words, id: \.self) { word in
                    Text(verbatim: word.glyph)
                        .font(.custom(fontName, fixedSize: fontSize))
                        .fixedSize()
                }
            }
            .foregroundStyle(.primary)
            .environment(\.layoutDirection, .rightToLeft)
        case .surahHeader(_, let name):
            SurahHeader(name: name, height: fontSize * 1.25)
        case .basmalah:
            Text(verbatim: Self.basmalah)
                .font(.system(size: fontSize * 0.62))
                .foregroundStyle(.primary)
                .environment(\.layoutDirection, .rightToLeft)
        }
    }

    /// Al-Fatiha 1:1 (Uthmani), drawn in the system font: QPC V2 keeps the
    /// basmalah glyph in a separate font that the dev pack does not include.
    private static let basmalah = "بِسْمِ ٱللَّهِ ٱلرَّحْمَـٰنِ ٱلرَّحِيمِ"
}

private struct SurahHeader: View {
    let name: String
    let height: CGFloat

    var body: some View {
        ZStack {
            Capsule()
                .strokeBorder(.secondary.opacity(0.6), lineWidth: 1)
                .background(Capsule().fill(.secondary.opacity(0.08)))
            Text(verbatim: "سورة \(name)")
                .font(.system(size: height * 0.5, weight: .semibold))
                .foregroundStyle(.primary)
                .environment(\.layoutDirection, .rightToLeft)
        }
        .frame(height: height)
    }
}

#Preview {
    MushafPageView(pageNumber: 3, riwayah: .hafs, mode: .text)
}
