import CoreText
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

    // Kept deliberately trivial. To build a lazy stack SwiftUI works out how
    // many views each page produces, evaluating bodies until it reaches a
    // primitive view; a body that branches on loaded data would make it load
    // all 604 pages at launch. `Color.clear.overlay` is a primitive single view,
    // so the content (and its data loading) is only built for visible pages.
    var body: some View {
        Color.clear
            .overlay {
                MushafPageContent(pageNumber: pageNumber, riwayah: riwayah, mode: mode,
                                  highlight: highlight, onLongPressAyah: onLongPressAyah)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            // Page content itself is laid out in its natural direction.
            .environment(\.layoutDirection, .leftToRight)
            .accessibilityElement(children: .combine)
            .accessibilityLabel(Text("Page \(pageNumber)"))
    }
}

private struct MushafPageContent: View {
    let pageNumber: Int
    let riwayah: Riwayah
    let mode: MushafMode
    let highlight: AyahRef?
    let onLongPressAyah: (AyahRef) -> Void

    @Query private var bookmarks: [Bookmark]

    init(pageNumber: Int, riwayah: Riwayah, mode: MushafMode,
         highlight: AyahRef?, onLongPressAyah: @escaping (AyahRef) -> Void) {
        self.pageNumber = pageNumber
        self.riwayah = riwayah
        self.mode = mode
        self.highlight = highlight
        self.onLongPressAyah = onLongPressAyah
        let key = riwayah.rawValue
        _bookmarks = Query(filter: #Predicate<Bookmark> { $0.page == pageNumber && $0.riwayah == key })
    }

    @Environment(PackManager.self) private var packs

    var body: some View {
        // Reading `packs.revision` re-renders the page when a pack is installed.
        let _ = packs.revision
        if mode == .text,
           let store = Mushaf.store(for: riwayah),
           let layout = store.page(pageNumber),
           let fontName = store.fontName(forPage: pageNumber) {
            MushafTextPage(layout: layout, fontName: fontName,
                           basmalah: LayoutStore.hafsDevPack?.basmalahGlyphs ?? [],
                           lineGlyph: { store.lineGlyph(page: pageNumber, line: $0) },
                           surahName: { store.surahName($0) ?? "" },
                           highlight: highlight,
                           bookmarked: Set(bookmarks.map(\.ayahRef)),
                           onLongPressAyah: onLongPressAyah)
            .overlay(alignment: .top) {
                PageHeader(juz: store.juz(forPage: pageNumber), surahName: store.surah(forPage: pageNumber)?.nameArabic)
            }
        } else if mode == .text {
            MissingPageView(page: pageNumber, riwayah: riwayah)
        } else {
            placeholder
        }
    }

    private var placeholder: some View {
        VStack(spacing: 12) {
            Spacer()
            Image(systemName: "photo")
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

/// Shown for a page whose data isn't downloaded yet: fetches the packs it
/// needs ahead of everything else and shows their progress.
private struct MissingPageView: View {
    let page: Int
    let riwayah: Riwayah
    @Environment(PackManager.self) private var packs

    var body: some View {
        let needed = packs.requiredPacks(page: page, riwayah: riwayah).filter { !packs.isInstalled($0.id) }
        let progress = needed.isEmpty ? nil : needed.map { fraction(packs.state(of: $0.id)) }.reduce(0, +) / Double(needed.count)
        let failed = needed.contains { if case .failed = packs.state(of: $0.id) { return true }; return false }
        VStack(spacing: 16) {
            Spacer()
            ZStack {
                Circle().stroke(.secondary.opacity(0.18), lineWidth: 4)
                Circle()
                    .trim(from: 0, to: progress ?? 0)
                    .stroke(Color.accentColor, style: StrokeStyle(lineWidth: 4, lineCap: .round))
                    .rotationEffect(.degrees(-90))
                    .animation(.easeOut(duration: 0.25), value: progress)
                Image(systemName: failed ? "exclamationmark.icloud" : "arrow.down")
                    .font(.title2.weight(.medium))
                    .foregroundStyle(failed ? Color.orange : Color.accentColor)
            }
            .frame(width: 64, height: 64)
            if packs.packs.isEmpty {
                Text("Mushaf data not downloaded")
                    .font(.headline)
                Text("Connect to the internet and open Settings › Downloads.")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
            } else {
                Text(failed ? "Download failed" : "Downloading this page…")
                    .font(.headline)
                if failed {
                    Button("Try again") { packs.ensure(page: page, riwayah: riwayah) }
                        .buttonStyle(.borderedProminent)
                }
            }
            Spacer()
            PageNumber(page: page)
        }
        .padding(.horizontal, 32)
        .task(id: packs.packs.count) {
            // The page is missing but the cached manifest has nothing left to fetch for it
            // (e.g. it predates the Warsh layout packs): refresh it.
            if packs.manifest == nil || packs.requiredPacks(page: page, riwayah: riwayah).allSatisfy({ packs.isInstalled($0.id) }) {
                await packs.loadManifest()
            }
            packs.ensure(page: page, riwayah: riwayah)
        }
    }

    private func fraction(_ state: PackManager.State) -> Double {
        switch state {
        case .downloading(let f): return f
        case .installing, .installed: return 1
        default: return 0
        }
    }
}

private struct PageNumber: View {
    let page: Int
    @Environment(\.pageStyle) private var pageStyle

    var body: some View {
        Text(page, format: .number)
            .font(.footnote.monospacedDigit())
            .foregroundStyle(pageStyle.inkColor.opacity(0.78))
            .padding(.horizontal, 18)
            .padding(.vertical, 2)
            .overlay(Capsule().stroke(pageStyle.secondary.opacity(0.55), lineWidth: 1))
            .padding(.bottom, 24)
    }
}

/// Juz (right) and surah name (left) above the text, as in a printed mushaf.
private struct PageHeader: View {
    let juz: Int?
    let surahName: String?
    @Environment(\.pageStyle) private var pageStyle

    var body: some View {
        HStack {
            if let juz { Text("Juz \(juz)") }
            Spacer()
            Text(verbatim: surahName ?? "")
        }
        .font(.subheadline.weight(.medium))
        .foregroundStyle(pageStyle.inkColor.opacity(0.78))
        .padding(.horizontal, 20)
        .padding(.top, 54)
        // The page is laid out right to left whatever the UI language.
        .environment(\.layoutDirection, .rightToLeft)
    }
}

/// Draws a page from `PageGeometry` in one Canvas: highlights, glyphs, surah
/// headers, basmalah lines and bookmark markers.
private struct MushafTextPage: View {
    let layout: PageLayout
    let fontName: String
    let basmalah: [String]
    /// The pack's own glyph for a surah-name / basmalah line (1-based), when it has one (Warsh).
    let lineGlyph: (Int) -> (fontName: String, glyph: String)?
    let surahName: (Int) -> String
    let highlight: AyahRef?
    let bookmarked: Set<AyahRef>
    let onLongPressAyah: (AyahRef) -> Void

    private let unitWidths: [[CGFloat]]
    @Environment(\.pageStyle) private var pageStyle

    init(layout: PageLayout, fontName: String, basmalah: [String],
         lineGlyph: @escaping (Int) -> (fontName: String, glyph: String)?, surahName: @escaping (Int) -> String,
         highlight: AyahRef?,
         bookmarked: Set<AyahRef>, onLongPressAyah: @escaping (AyahRef) -> Void) {
        self.layout = layout
        self.fontName = fontName
        self.basmalah = basmalah
        self.lineGlyph = lineGlyph
        self.surahName = surahName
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
                             with: .color(pageStyle.highlight))
            }
        }

        let textWords = geometry.placedWords
        if !textWords.isEmpty {
            let ctFont = CTFontCreateWithName(fontName as CFString, fontSize, nil)
            context.withCGContext { cg in
                prepareInk(cg, fontSize: fontSize)
                for placed in textWords {
                    // Ayah markers keep their fine line work.
                    drawGlyphs(placed.word.glyph, font: ctFont, center: CGPoint(x: placed.frame.midX, y: placed.frame.midY),
                               outlined: !placed.word.isMarker, in: cg)
                }
            }
        }

        for (index, (rect, row)) in zip(geometry.rowRects, geometry.rows).enumerated() {
            switch row {
            case .surahHeader(let surah):
                drawSurahHeader(surah, glyph: lineGlyph(index + 1), in: rect, fontSize: fontSize, context: &context)
            case .basmalah:
                if let glyph = lineGlyph(index + 1) {
                    drawLineGlyph(glyph, in: rect, height: fontSize * 1.25, context: &context)
                } else {
                    drawBasmalah(in: rect, fontSize: fontSize, context: &context)
                }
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

    /// Ink fill plus the page style's glyph outline (used with `.fillStroke`).
    private func prepareInk(_ cg: CGContext, fontSize: CGFloat) {
        let ink = pageStyle.ink.cgColor
        cg.setFillColor(ink)
        cg.setStrokeColor(ink)
        cg.setLineWidth(fontSize * pageStyle.glyphStroke)
        cg.setLineJoin(.round)
        cg.textMatrix = .identity
    }

    /// Draws a QPC glyph string centred on `center`, its line box centred like `drawShaped`.
    private func drawGlyphs(_ string: String, font: CTFont, center: CGPoint, outlined: Bool, in cg: CGContext) {
        let attributed = NSAttributedString(string: string, attributes: [
            .font: font, NSAttributedString.Key(kCTForegroundColorFromContextAttributeName as String): true,
        ])
        let line = CTLineCreateWithAttributedString(attributed)
        var ascent: CGFloat = 0, descent: CGFloat = 0, leading: CGFloat = 0
        let width = CGFloat(CTLineGetTypographicBounds(line, &ascent, &descent, &leading))
        cg.setTextDrawingMode(outlined ? .fillStroke : .fill)
        cg.saveGState()
        cg.translateBy(x: center.x - width / 2, y: center.y + (ascent - descent) / 2)
        cg.scaleBy(x: 1, y: -1)
        cg.textPosition = .zero
        if !outlined { fillMarker(inkBounds: CTLineGetImageBounds(line, cg), in: cg) }
        CTLineDraw(line, cg)
        cg.restoreGState()
    }

    /// Soft oval inside an ayah-number marker: its ink box trimmed to the inner ring
    /// (in glyph space, y up, baseline at 0).
    private func fillMarker(inkBounds: CGRect, in cg: CGContext) {
        guard !inkBounds.isEmpty, !inkBounds.isNull else { return }
        cg.saveGState()
        cg.setFillColor(pageStyle.markerFill)
        cg.fillEllipse(in: inkBounds.insetBy(dx: inkBounds.width * 0.11, dy: inkBounds.height * 0.17))
        cg.restoreGState()
    }

    /// Draws a one-glyph line from the pack (KFGQPC surah name or basmalah), centred and
    /// scaled so its ink is `height` tall at most and fits the row's width.
    private func drawLineGlyph(_ glyph: (fontName: String, glyph: String), in rect: CGRect, height: CGFloat,
                               maxWidth: CGFloat? = nil, context: inout GraphicsContext) {
        let reference: CGFloat = 100
        let line = CTLineCreateWithAttributedString(NSAttributedString(string: glyph.glyph, attributes: [
            .font: CTFontCreateWithName(glyph.fontName as CFString, reference, nil),
        ]))
        let ink = CTLineGetImageBounds(line, nil)
        guard ink.width > 0, ink.height > 0 else { return }
        let size = reference * min(height / ink.height, (maxWidth ?? rect.width * 0.94) / ink.width)
        let font = CTFontCreateWithName(glyph.fontName as CFString, size, nil)
        let scale = size / reference
        context.withCGContext { cg in
            prepareInk(cg, fontSize: size)
            cg.setTextDrawingMode(.fillStroke)
            let attributed = NSAttributedString(string: glyph.glyph, attributes: [
                .font: font, NSAttributedString.Key(kCTForegroundColorFromContextAttributeName as String): true,
            ])
            cg.saveGState()
            // Centre the ink box (glyph space is y-up from the baseline).
            cg.translateBy(x: rect.midX - (ink.midX * scale), y: rect.midY + (ink.midY * scale))
            cg.scaleBy(x: 1, y: -1)
            cg.textPosition = .zero
            CTLineDraw(CTLineCreateWithAttributedString(attributed), cg)
            cg.restoreGState()
        }
    }

    private func drawSurahHeader(_ surah: Int, glyph: (fontName: String, glyph: String)?, in rect: CGRect,
                                 fontSize: CGFloat, context: inout GraphicsContext) {
        let height = min(rect.height * 0.92, fontSize * 1.6)
        let frame = CGRect(x: rect.minX, y: rect.midY - height / 2, width: rect.width, height: height)
        let ornament = SurahHeaderFrame()
        context.fill(ornament.path(in: frame), with: .color(pageStyle.ornament))
        context.stroke(ornament.path(in: frame), with: .color(pageStyle.secondary.opacity(0.7)), lineWidth: 1.2)
        context.stroke(ornament.path(in: frame.insetBy(dx: 5, dy: 4)), with: .color(pageStyle.secondary.opacity(0.45)), lineWidth: 0.6)
        for x in [frame.minX + height * 0.55, frame.maxX - height * 0.55] {
            let d = height * 0.16
            var diamond = Path()
            diamond.move(to: CGPoint(x: x, y: frame.midY - d))
            diamond.addLine(to: CGPoint(x: x + d, y: frame.midY))
            diamond.addLine(to: CGPoint(x: x, y: frame.midY + d))
            diamond.addLine(to: CGPoint(x: x - d, y: frame.midY))
            diamond.closeSubpath()
            context.fill(diamond, with: .color(pageStyle.secondary.opacity(0.6)))
        }

        if let glyph {
            drawLineGlyph(glyph, in: frame, height: height * 0.78, maxWidth: frame.width * 0.55, context: &context)
            return
        }
        let label: Text
        if let nameFont = PageFontLoader.surahNamesFont() {
            // The name ligature is short and wide, so it needs a large point size.
            let size = min(height * 1.25, frame.width * 0.22)
            label = Text(verbatim: String(format: "%03d", surah))
                .font(.custom(nameFont, fixedSize: size))
        } else {
            label = Text(verbatim: "سورة \(surahName(surah))")
                .font(.system(size: height * 0.45, weight: .semibold))
        }
        context.draw(context.resolve(label.foregroundStyle(pageStyle.inkColor)),
                     at: CGPoint(x: frame.midX, y: frame.midY), anchor: .center)
    }

    private func drawBasmalah(in rect: CGRect, fontSize: CGFloat, context: inout GraphicsContext) {
        guard !basmalah.isEmpty, let page1Font = PageFontLoader.postScriptName(forPage: 1) else {
            let text = Text(verbatim: "بِسْمِ ٱللَّهِ ٱلرَّحْمَـٰنِ ٱلرَّحِيمِ").font(.system(size: fontSize * 0.62))
            context.draw(context.resolve(text.foregroundStyle(pageStyle.inkColor)), at: CGPoint(x: rect.midX, y: rect.midY))
            return
        }
        let size = fontSize * 0.9
        let widths = GlyphMeasurer.widths(of: basmalah, fontName: page1Font, size: size)
        let gap = size * 0.18
        let total = widths.reduce(0, +) + gap * CGFloat(widths.count - 1)
        var x = rect.midX + total / 2
        let ctFont = CTFontCreateWithName(page1Font as CFString, size, nil)
        context.withCGContext { cg in
            prepareInk(cg, fontSize: size)
            for (glyph, width) in zip(basmalah, widths) {
                drawGlyphs(glyph, font: ctFont, center: CGPoint(x: x - width / 2, y: rect.midY), outlined: true, in: cg)
                x -= width + gap
            }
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
    private static let cache: NSCache<NSString, Box> = {
        let cache = NSCache<NSString, Box>()
        cache.countLimit = 40
        return cache
    }()

    private final class Box {
        let value: [[CGFloat]]
        init(_ value: [[CGFloat]]) { self.value = value }
    }

    /// Per line, the width of each word's glyph at font size 1.
    static func unitWidths(for layout: PageLayout, fontName: String) -> [[CGFloat]] {
        let key = "\(fontName)-\(layout.page)" as NSString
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
