import SwiftData
import SwiftUI
import UIKit

/// One mushaf page.
///
/// - `.text`: lines and word glyph codes for `pageNumber` come from the layout DB
///   and are drawn with the page's QPC font (see `PageGeometry` for the layout).
///   Long-pressing a word selects its ayah. Falls back to a placeholder when
///   there is no data for the page.
/// - `.image`: planned. Draw the page image and overlay ayah / word boxes from the
///   coordinates DB for highlighting and long-press.
struct MushafPageView: View {
    let pageNumber: Int
    let riwayah: Riwayah
    let mode: MushafMode
    /// Ayah to highlight on this page (selection or a brief flash).
    var highlight: AyahRef?
    var onLongPressAyah: (AyahRef) -> Void = { _ in }

    @Query private var bookmarks: [Bookmark]

    init(pageNumber: Int, riwayah: Riwayah, mode: MushafMode,
         highlight: AyahRef? = nil, onLongPressAyah: @escaping (AyahRef) -> Void = { _ in }) {
        self.pageNumber = pageNumber
        self.riwayah = riwayah
        self.mode = mode
        self.highlight = highlight
        self.onLongPressAyah = onLongPressAyah
        let key = riwayah.rawValue
        _bookmarks = Query(filter: #Predicate<Bookmark> { $0.page == pageNumber && $0.riwayah == key })
    }

    var body: some View {
        Group {
            if mode == .text, riwayah == .hafs,
               let store = LayoutStore.hafsDevPack,
               let layout = store.page(pageNumber),
               let fontName = PageFontLoader.postScriptName(forPage: pageNumber) {
                MushafTextPage(layout: layout, fontName: fontName,
                               basmalah: store.basmalahGlyphs,
                               highlight: highlight,
                               bookmarked: Set(bookmarks.map(\.ayahRef)),
                               onLongPressAyah: onLongPressAyah)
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

/// Draws a page from `PageGeometry` in one Canvas: highlights, glyphs, surah
/// headers, basmalah lines and bookmark markers.
private struct MushafTextPage: View {
    let layout: PageLayout
    let fontName: String
    let basmalah: [String]
    let highlight: AyahRef?
    let bookmarked: Set<AyahRef>
    let onLongPressAyah: (AyahRef) -> Void

    private let unitWidths: [[CGFloat]]

    init(layout: PageLayout, fontName: String, basmalah: [String], highlight: AyahRef?,
         bookmarked: Set<AyahRef>, onLongPressAyah: @escaping (AyahRef) -> Void) {
        self.layout = layout
        self.fontName = fontName
        self.basmalah = basmalah
        self.highlight = highlight
        self.bookmarked = bookmarked
        self.onLongPressAyah = onLongPressAyah
        unitWidths = GlyphMeasurer.unitWidths(for: layout, fontName: fontName)
    }

    var body: some View {
        GeometryReader { proxy in
            let geometry = PageGeometry(layout: layout, unitWidths: unitWidths, size: proxy.size)
            ZStack(alignment: .bottom) {
                Canvas { context, _ in draw(geometry, in: &context) }
                PageNumber(page: layout.page)
            }
            .overlay {
                LongPressCatcher { point in
                    if let ayah = geometry.ayah(at: point) { onLongPressAyah(ayah) }
                }
            }
        }
    }

    private func draw(_ geometry: PageGeometry, in context: inout GraphicsContext) {
        let fontSize = geometry.fontSize

        if let highlight {
            for rect in geometry.highlightRects(for: highlight) {
                let box = rect.insetBy(dx: -4, dy: geometry.lineHeight * 0.06)
                context.fill(Path(roundedRect: box, cornerRadius: 8),
                             with: .color(.accentColor.opacity(0.22)))
            }
        }

        let glyphFont = Font.custom(fontName, fixedSize: fontSize)
        for placed in geometry.placedWords {
            let text = context.resolve(Text(verbatim: placed.word.glyph).font(glyphFont).foregroundStyle(.primary))
            context.draw(text, at: CGPoint(x: placed.frame.midX, y: placed.frame.midY), anchor: .center)
        }

        for (rect, row) in zip(geometry.rowRects, geometry.rows) {
            switch row {
            case .surahHeader(let surah):
                drawSurahHeader(surah, in: rect, fontSize: fontSize, context: &context)
            case .basmalah:
                drawBasmalah(in: rect, fontSize: fontSize, context: &context)
            case .words:
                break
            }
        }

        for ayah in bookmarked {
            guard let row = geometry.markerRow(for: ayah) else { continue }
            let marker = CGRect(x: row.maxX + 4, y: row.midY - 7, width: 8, height: 14)
            context.fill(BookmarkRibbon().path(in: marker), with: .color(.accentColor))
        }
    }

    private func drawSurahHeader(_ surah: Int, in rect: CGRect, fontSize: CGFloat, context: inout GraphicsContext) {
        let height = min(rect.height * 0.92, fontSize * 1.6)
        let frame = CGRect(x: rect.minX, y: rect.midY - height / 2, width: rect.width, height: height)
        let ornament = SurahHeaderFrame()
        context.fill(ornament.path(in: frame), with: .color(.accentColor.opacity(0.07)))
        context.stroke(ornament.path(in: frame), with: .color(.secondary.opacity(0.7)), lineWidth: 1.2)
        context.stroke(ornament.path(in: frame.insetBy(dx: 5, dy: 4)), with: .color(.secondary.opacity(0.45)), lineWidth: 0.6)
        for x in [frame.minX + height * 0.55, frame.maxX - height * 0.55] {
            let d = height * 0.16
            var diamond = Path()
            diamond.move(to: CGPoint(x: x, y: frame.midY - d))
            diamond.addLine(to: CGPoint(x: x + d, y: frame.midY))
            diamond.addLine(to: CGPoint(x: x, y: frame.midY + d))
            diamond.addLine(to: CGPoint(x: x - d, y: frame.midY))
            diamond.closeSubpath()
            context.fill(diamond, with: .color(.secondary.opacity(0.6)))
        }

        let label: Text
        if let nameFont = PageFontLoader.surahNamesFont() {
            // The name ligature is short and wide, so it needs a large point size.
            let size = min(height * 1.25, frame.width * 0.22)
            label = Text(verbatim: String(format: "%03d", surah))
                .font(.custom(nameFont, fixedSize: size))
        } else {
            label = Text(verbatim: "سورة \(LayoutStore.hafsDevPack?.surahName(surah) ?? "")")
                .font(.system(size: height * 0.45, weight: .semibold))
        }
        context.draw(context.resolve(label.foregroundStyle(.primary)),
                     at: CGPoint(x: frame.midX, y: frame.midY), anchor: .center)
    }

    private func drawBasmalah(in rect: CGRect, fontSize: CGFloat, context: inout GraphicsContext) {
        guard !basmalah.isEmpty, let page1Font = PageFontLoader.postScriptName(forPage: 1) else {
            let text = Text(verbatim: "بِسْمِ ٱللَّهِ ٱلرَّحْمَـٰنِ ٱلرَّحِيمِ").font(.system(size: fontSize * 0.62))
            context.draw(context.resolve(text.foregroundStyle(.primary)), at: CGPoint(x: rect.midX, y: rect.midY))
            return
        }
        let size = fontSize * 0.9
        let widths = GlyphMeasurer.widths(of: basmalah, fontName: page1Font, size: size)
        let gap = size * 0.18
        let total = widths.reduce(0, +) + gap * CGFloat(widths.count - 1)
        var x = rect.midX + total / 2
        for (glyph, width) in zip(basmalah, widths) {
            let text = Text(verbatim: glyph).font(.custom(page1Font, fixedSize: size)).foregroundStyle(.primary)
            context.draw(context.resolve(text), at: CGPoint(x: x - width / 2, y: rect.midY), anchor: .center)
            x -= width + gap
        }
    }
}

/// UIKit long press that reports where it happened. It sits over the page
/// without stealing touches: taps (chrome toggle) and paging still work.
private struct LongPressCatcher: UIViewRepresentable {
    let onLongPress: (CGPoint) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(onLongPress: onLongPress) }

    func makeUIView(context: Context) -> UIView {
        let view = UIView()
        view.backgroundColor = .clear
        let recognizer = UILongPressGestureRecognizer(target: context.coordinator,
                                                      action: #selector(Coordinator.handle(_:)))
        recognizer.minimumPressDuration = 0.35
        recognizer.cancelsTouchesInView = false
        recognizer.delegate = context.coordinator
        view.addGestureRecognizer(recognizer)
        return view
    }

    func updateUIView(_ uiView: UIView, context: Context) {
        context.coordinator.onLongPress = onLongPress
    }

    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        var onLongPress: (CGPoint) -> Void
        init(onLongPress: @escaping (CGPoint) -> Void) { self.onLongPress = onLongPress }

        @objc func handle(_ recognizer: UILongPressGestureRecognizer) {
            guard recognizer.state == .began else { return }
            onLongPress(recognizer.location(in: recognizer.view))
        }

        func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer,
                               shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool { true }
    }
}

/// Rounded frame with pointed ends, used around surah names.
private struct SurahHeaderFrame: Shape {
    func path(in rect: CGRect) -> Path {
        let point = rect.height * 0.35
        var path = Path()
        path.move(to: CGPoint(x: rect.minX + point, y: rect.minY))
        path.addLine(to: CGPoint(x: rect.maxX - point, y: rect.minY))
        path.addQuadCurve(to: CGPoint(x: rect.maxX, y: rect.midY), control: CGPoint(x: rect.maxX - point * 0.15, y: rect.minY))
        path.addQuadCurve(to: CGPoint(x: rect.maxX - point, y: rect.maxY), control: CGPoint(x: rect.maxX - point * 0.15, y: rect.maxY))
        path.addLine(to: CGPoint(x: rect.minX + point, y: rect.maxY))
        path.addQuadCurve(to: CGPoint(x: rect.minX, y: rect.midY), control: CGPoint(x: rect.minX + point * 0.15, y: rect.maxY))
        path.addQuadCurve(to: CGPoint(x: rect.minX + point, y: rect.minY), control: CGPoint(x: rect.minX + point * 0.15, y: rect.minY))
        path.closeSubpath()
        return path
    }
}

/// Small bookmark ribbon drawn in the page margin.
struct BookmarkRibbon: Shape {
    func path(in rect: CGRect) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: rect.minX, y: rect.minY))
        path.addLine(to: CGPoint(x: rect.maxX, y: rect.minY))
        path.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY))
        path.addLine(to: CGPoint(x: rect.midX, y: rect.maxY - rect.width * 0.5))
        path.addLine(to: CGPoint(x: rect.minX, y: rect.maxY))
        path.closeSubpath()
        return path
    }
}

/// Measures QPC glyphs with UIKit. Per-page results are cached so swiping back
/// and forth (and parent re-renders) don't measure the same page again.
enum GlyphMeasurer {
    private static let cache: NSCache<NSNumber, Box> = {
        let cache = NSCache<NSNumber, Box>()
        cache.countLimit = 40
        return cache
    }()

    private final class Box {
        let value: [[CGFloat]]
        init(_ value: [[CGFloat]]) { self.value = value }
    }

    /// Per line, the width of each word's glyph at font size 1.
    static func unitWidths(for layout: PageLayout, fontName: String) -> [[CGFloat]] {
        let key = NSNumber(value: layout.page)
        if let cached = cache.object(forKey: key) { return cached.value }
        let reference: CGFloat = 100
        let widths = layout.lines.map { line -> [CGFloat] in
            guard case .words(let words) = line else { return [] }
            return Self.widths(of: words.map(\.glyph), fontName: fontName, size: reference).map { $0 / reference }
        }
        cache.setObject(Box(widths), forKey: key)
        return widths
    }

    static func widths(of glyphs: [String], fontName: String, size: CGFloat) -> [CGFloat] {
        let font = UIFont(name: fontName, size: size) ?? .systemFont(ofSize: size)
        return glyphs.map { ($0 as NSString).size(withAttributes: [.font: font]).width }
    }
}

#Preview {
    MushafPageView(pageNumber: 3, riwayah: .hafs, mode: .text)
        .modelContainer(for: Bookmark.self, inMemory: true)
}
