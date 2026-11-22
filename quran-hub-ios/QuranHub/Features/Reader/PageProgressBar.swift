import SwiftUI
import UIKit

/// How the reader chrome shows and scrubs the page position.
enum PageProgressStyle: String, CaseIterable, Identifiable {
    /// A: Apple Books-like track with a preview bubble.
    case books
    /// B: track split into the 30 juz, with surah dots and juz snapping.
    case mushafMap
    /// C: strip of mini page thumbnails.
    case filmstrip

    var id: String { rawValue }

    var localizedName: LocalizedStringResource {
        switch self {
        case .books: return "Books"
        case .mushafMap: return "Mushaf map"
        case .filmstrip: return "Filmstrip"
        }
    }

    /// Debug launch argument value: A, B or C.
    init?(letter: String) {
        switch letter.uppercased() {
        case "A": self = .books
        case "B": self = .mushafMap
        case "C": self = .filmstrip
        default: return nil
        }
    }
}

/// Bottom chrome page progress in the chosen style. Right to left: page 1 is
/// on the right. Reports scrubbing so the chrome stays open meanwhile.
struct PageProgressBar: View {
    let style: PageProgressStyle
    var riwayah: Riwayah = .hafs
    @Binding var page: Int
    let pageCount: Int
    var onScrubbing: (Bool) -> Void = { _ in }
    /// Debug/screenshot only: show the scrub bubble as if dragging to this page.
    var previewPage: Int?
    /// The page under the finger while scrubbing the slider, nil once released.
    var onScrubPage: (Int?) -> Void = { _ in }
    /// The small surah bubble above the thumb; off when the quick index follows the slider.
    var showsBubble = true

    var body: some View {
        let store = Mushaf.store(for: riwayah)
        let progress = store.map { PageProgress(store: $0, pageCount: pageCount) }
            ?? PageProgress(pageCount: pageCount, juzStarts: [])
        Group {
            switch style {
            case .books:
                BooksProgress(page: $page, progress: progress, onScrubbing: onScrubbing, previewPage: previewPage,
                              onScrubPage: onScrubPage, showsBubble: showsBubble)
            case .mushafMap:
                MushafMapProgress(page: $page, progress: progress, onScrubbing: onScrubbing, previewPage: previewPage,
                                  onScrubPage: onScrubPage, showsBubble: showsBubble)
            case .filmstrip:
                FilmstripProgress(page: $page, progress: progress, riwayah: riwayah, onScrubbing: onScrubbing)
            }
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 12)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 26, style: .continuous))
        // Touches anywhere on the bar stay here instead of paging the mushaf behind it.
        .contentShape(RoundedRectangle(cornerRadius: 26, style: .continuous))
        .shadow(color: .black.opacity(0.12), radius: 12, y: 4)
        .padding(.horizontal, 12)
        .padding(.bottom, 8)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text("Page"))
        .accessibilityValue(Text("Page \(page) of \(pageCount)"))
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment: page = progress.clamp(page + 1)
            case .decrement: page = progress.clamp(page - 1)
            @unknown default: break
            }
        }
    }
}

// MARK: - Shared pieces

/// Floating preview while scrubbing: the current surah (title calligraphy, juz and page)
/// with the previous and next surahs beside it, smaller and dimmed, in reading order
/// (previous on the leading side). Neighbours jump to their first page.
private struct ScrubBubble: View {
    let page: Int
    let progress: PageProgress
    var showsHizb = false
    var onJump: (Int) -> Void = { _ in }
    @Environment(\.layoutDirection) private var direction

    var body: some View {
        let around = progress.neighborhood(forPage: page)
        let key = around?.current.first?.surah ?? 0
        HStack(spacing: 6) {
            neighbour(around?.previous, from: direction == .rightToLeft ? .trailing : .leading)
            CurrentSurahBubble(page: page, progress: progress, showsHizb: showsHizb, surahs: around?.current ?? [],
                               isCurrent: true)
            neighbour(around?.next, from: direction == .rightToLeft ? .leading : .trailing)
        }
        .animation(.spring(duration: 0.3), value: key)
    }

    @ViewBuilder
    private func neighbour(_ start: PageProgress.SurahStart?, from edge: Edge) -> some View {
        if let start {
            NeighbourBubble(start: start, progress: progress) { onJump(start.page) }
                .id(start.surah)
                .transition(.move(edge: edge).combined(with: .opacity))
        }
    }
}

/// A previous / next surah beside the scrub bubble: the same bubble as the current one,
/// for that surah's first page.
private struct NeighbourBubble: View {
    let start: PageProgress.SurahStart
    let progress: PageProgress
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            CurrentSurahBubble(page: start.page, progress: progress, surahs: [start])
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text(verbatim: progress.surahName(start.surah) ?? ""))
    }
}

/// The current surah bubble (unchanged look); pages with several surahs list them.
private struct CurrentSurahBubble: View {
    @Environment(\.locale) private var locale
    let page: Int
    let progress: PageProgress
    var showsHizb = false
    let surahs: [PageProgress.SurahStart]
    /// The page under the finger: marked with a thin accent outline.
    var isCurrent = false

    var body: some View {
        VStack(spacing: 2) {
            if surahs.count > 1 {
                Text(verbatim: surahs.compactMap { progress.surahName($0.surah) }.joined(separator: " · "))
                    .font(.headline)
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
                    .frame(height: 30)
            } else if let surah = progress.surah(forPage: page) {
                if let font = PageFontLoader.surahNamesFont() {
                    Text(verbatim: String(format: "%03d", surah))
                        .font(.custom(font, fixedSize: 34))
                        .frame(height: 30)
                } else {
                    Text(verbatim: progress.surahName(surah) ?? "")
                        .font(.headline)
                }
            }
            HStack(spacing: 4) {
                if let juz = progress.juz(forPage: page) { Text("Juz \(juz)") }
                if showsHizb, let hizb = progress.hizbQuarter(forPage: page) {
                    Text(verbatim: "·")
                    Text("Hizb \(hizb.label(locale: locale))")
                }
                Text(verbatim: "·")
                Text("Page \(page)").monospacedDigit()
            }
            .font(.caption.weight(.medium))
            .foregroundStyle(.secondary)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 8)
        .background(.thickMaterial, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay {
            if isCurrent {
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .strokeBorder(Color.accentColor.opacity(0.55), lineWidth: 1.5)
            }
        }
        .shadow(color: .black.opacity(0.18), radius: 10, y: 4)
        .fixedSize()
    }
}

private struct Caption: View {
    @Environment(\.locale) private var locale
    let page: Int
    let progress: PageProgress
    var showsHizb = false

    var body: some View {
        HStack(spacing: 6) {
            Text("Page \(page) of \(progress.pageCount)").monospacedDigit()
            if let juz = progress.juz(forPage: page) {
                Text(verbatim: "·")
                Text("Juz \(juz)")
            }
            if showsHizb, let hizb = progress.hizbQuarter(forPage: page) {
                Text(verbatim: "·")
                Text("Hizb \(hizb.label(locale: locale))")
            }
            Spacer(minLength: 8)
            if !showsHizb, let left = progress.pagesLeftInSurah(fromPage: page) {
                Text(left == 0 ? "Last page of surah" : "\(left) pages left in surah")
                    .foregroundStyle(.secondary)
            }
        }
        .font(.footnote)
        .lineLimit(1)
        .minimumScaleFactor(0.8)
    }
}

/// Drag-to-scrub over a right-to-left track of `width`.
private struct ScrubGesture {
    static func make(width: CGFloat, progress: PageProgress,
                     snap: @escaping (Int) -> Int = { $0 },
                     changed: @escaping (Int) -> Void,
                     ended: @escaping (Int, _ isTap: Bool) -> Void) -> some Gesture {
        DragGesture(minimumDistance: 0)
            .onChanged { value in changed(snap(progress.page(atX: value.location.x, width: width))) }
            .onEnded { value in
                let isTap = abs(value.translation.width) < 4 && abs(value.translation.height) < 4
                ended(snap(progress.page(atX: value.location.x, width: width)), isTap)
            }
    }
}

// MARK: - A. Books

private struct BooksProgress: View {
    @Binding var page: Int
    let progress: PageProgress
    let onScrubbing: (Bool) -> Void
    let previewPage: Int?
    var onScrubPage: (Int?) -> Void = { _ in }
    var showsBubble = true

    @State private var scrubPage: Int?
    /// The bubble stays a moment after scrubbing so its neighbours can be tapped.
    @State private var lingerPage: Int?
    @State private var lingerTask: Task<Void, Never>?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.layoutDirection) private var uiDirection

    private func linger(_ page: Int) {
        lingerTask?.cancel()
        lingerPage = page
        lingerTask = Task {
            try? await Task.sleep(for: .seconds(2))
            guard !Task.isCancelled else { return }
            withAnimation(.easeOut(duration: 0.25)) { lingerPage = nil }
        }
    }

    private func jump(_ target: Int) {
        lingerTask?.cancel()
        page = target
        withAnimation(.easeOut(duration: 0.2)) { lingerPage = nil }
        onScrubbing(false)
    }

    var body: some View {
        let shown = scrubPage ?? previewPage ?? lingerPage ?? page
        let isScrubbing = scrubPage != nil || previewPage != nil || lingerPage != nil
        VStack(spacing: 10) {
            GeometryReader { geo in
                let width = geo.size.width
                let x = progress.x(forPage: shown, width: width)
                ZStack(alignment: .leading) {
                    Capsule().fill(.secondary.opacity(0.22)).frame(height: 4)
                    // Read part: from page 1 (right edge) to the thumb.
                    Capsule().fill(Color.accentColor)
                        .frame(width: max(width - x, 0), height: 4)
                        .offset(x: x)
                    Circle()
                        .fill(.white)
                        .overlay(Circle().strokeBorder(.black.opacity(0.08)))
                        .shadow(color: .black.opacity(0.25), radius: 3, y: 1)
                        .frame(width: isScrubbing ? 24 : 16, height: isScrubbing ? 24 : 16)
                        .offset(x: x - (isScrubbing ? 12 : 8))
                }
                .frame(maxHeight: .infinity)
                .overlay(alignment: .topLeading) {
                    if isScrubbing && showsBubble {
                        FittedScrubBubble(x: x, width: width, y: -36) {
                            ScrubBubble(page: shown, progress: progress, onJump: jump)
                                .environment(\.layoutDirection, uiDirection)
                        }
                            .transition(.opacity.combined(with: .scale(scale: 0.9, anchor: .bottom)))
                    }
                }
                .contentShape(Rectangle())
                .gesture(ScrubGesture.make(width: width, progress: progress, changed: { new in
                    if scrubPage == nil { onScrubbing(true) }
                    withAnimation(reduceMotion ? nil : .interactiveSpring) { scrubPage = new }
                    onScrubPage(new)
                }, ended: { new, _ in
                    page = new
                    if showsBubble { linger(new) }
                    withAnimation(reduceMotion ? nil : .spring(duration: 0.3)) { scrubPage = nil }
                    onScrubPage(nil)
                    onScrubbing(false)
                }))
            }
            .frame(height: 36)
            // Positions are computed right to left already; don't let an Arabic UI mirror them again.
            .environment(\.layoutDirection, .leftToRight)
            .sensoryFeedback(.selection, trigger: scrubPage.flatMap { progress.juz(forPage: $0) })
            .sensoryFeedback(.selection, trigger: scrubPage.flatMap { progress.neighborhood(forPage: $0)?.current.first?.surah })
            Caption(page: shown, progress: progress)
        }
    }
}

// MARK: - B. Mushaf map

private struct MushafMapProgress: View {
    @Binding var page: Int
    let progress: PageProgress
    let onScrubbing: (Bool) -> Void
    let previewPage: Int?
    var onScrubPage: (Int?) -> Void = { _ in }
    var showsBubble = true

    @State private var scrubPage: Int?
    /// The bubble stays a moment after scrubbing so its neighbours can be tapped.
    @State private var lingerPage: Int?
    @State private var lingerTask: Task<Void, Never>?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.layoutDirection) private var uiDirection

    private func linger(_ page: Int) {
        lingerTask?.cancel()
        lingerPage = page
        lingerTask = Task {
            try? await Task.sleep(for: .seconds(2))
            guard !Task.isCancelled else { return }
            withAnimation(.easeOut(duration: 0.25)) { lingerPage = nil }
        }
    }

    private func jump(_ target: Int) {
        lingerTask?.cancel()
        page = target
        withAnimation(.easeOut(duration: 0.2)) { lingerPage = nil }
        onScrubbing(false)
    }

    var body: some View {
        let shown = scrubPage ?? previewPage ?? lingerPage ?? page
        let isScrubbing = scrubPage != nil || previewPage != nil || lingerPage != nil
        let currentJuz = progress.juz(forPage: shown)
        VStack(spacing: 10) {
            GeometryReader { geo in
                let width = geo.size.width
                let x = progress.x(forPage: shown, width: width)
                Canvas { context, size in
                    let barTop: CGFloat = 8
                    let barHeight = size.height - barTop
                    for segment in progress.juzSegments {
                        let right = progress.x(forPage: segment.startPage, width: width)
                        let left = progress.x(forPage: segment.endPage, width: width)
                        let rect = CGRect(x: left, y: barTop, width: max(right - left, 1), height: barHeight)
                            .insetBy(dx: 0.75, dy: 0)
                        let style: Color = segment.juz == currentJuz
                            ? .accentColor.opacity(0.55)
                            : segment.endPage < shown ? .secondary.opacity(0.32) : .secondary.opacity(0.14)
                        context.fill(Path(roundedRect: rect, cornerRadius: 2.5), with: .color(style))
                    }
                    // Surah starts as tiny dots above the bar.
                    for start in progress.surahStarts {
                        let cx = progress.x(forPage: start.page, width: width)
                        context.fill(Path(ellipseIn: CGRect(x: cx - 0.8, y: 2, width: 1.6, height: 1.6)),
                                     with: .color(.secondary.opacity(0.35)))
                    }
                    // Position needle.
                    let needle = CGRect(x: x - 1.25, y: barTop - 5, width: 2.5, height: barHeight + 10)
                    context.fill(Path(roundedRect: needle, cornerRadius: 1.25), with: .color(.primary))
                }
                .overlay(alignment: .topLeading) {
                    if isScrubbing && showsBubble {
                        FittedScrubBubble(x: x, width: width, y: -38) {
                            ScrubBubble(page: shown, progress: progress, showsHizb: true, onJump: jump)
                                .environment(\.layoutDirection, uiDirection)
                        }
                            .transition(.opacity.combined(with: .scale(scale: 0.9, anchor: .bottom)))
                    }
                }
                .contentShape(Rectangle())
                .gesture(ScrubGesture.make(width: width, progress: progress, snap: { candidate in
                    progress.juzStart(near: candidate, radius: 3) ?? candidate
                }, changed: { new in
                    if scrubPage == nil { onScrubbing(true) }
                    withAnimation(reduceMotion ? nil : .interactiveSpring) { scrubPage = new }
                    onScrubPage(new)
                }, ended: { new, isTap in
                    // A tap jumps to the start of the juz under the finger.
                    if isTap, let juz = progress.juz(forPage: new) {
                        page = progress.juzStarts[juz - 1]
                    } else {
                        page = new
                        if showsBubble { linger(new) }
                    }
                    withAnimation(reduceMotion ? nil : .spring(duration: 0.3)) { scrubPage = nil }
                    onScrubPage(nil)
                    onScrubbing(false)
                }))
            }
            .frame(height: 32)
            .environment(\.layoutDirection, .leftToRight)
            .sensoryFeedback(.impact(weight: .light), trigger: scrubPage.flatMap { progress.juz(forPage: $0) })
            .sensoryFeedback(.selection, trigger: scrubPage.flatMap { progress.neighborhood(forPage: $0)?.current.first?.surah })
            Caption(page: shown, progress: progress, showsHizb: true)
        }
    }
}

// MARK: - C. Filmstrip

private struct FilmstripProgress: View {
    @Binding var page: Int
    let progress: PageProgress
    let riwayah: Riwayah
    let onScrubbing: (Bool) -> Void

    @State private var scrollID: Int?
    @State private var isScrolling = false
    @State private var settleTask: Task<Void, Never>?
    @Environment(\.layoutDirection) private var uiDirection

    var body: some View {
        let shown = scrollID ?? page
        VStack(spacing: 8) {
            HStack {
                if let surah = progress.surah(forPage: shown),
                   let name = progress.surahName(surah) {
                    Text(verbatim: name).font(.subheadline.weight(.semibold))
                }
                Spacer()
                Text("Page \(shown) of \(progress.pageCount)")
                    .font(.footnote.monospacedDigit())
                    .foregroundStyle(.secondary)
            }
            .environment(\.layoutDirection, uiDirection)
            GeometryReader { geo in
                ScrollView(.horizontal, showsIndicators: false) {
                    // Laid out left to right with the pages reversed, so page 1
                    // ends up on the right. (A right-to-left lazy stack lays out
                    // unreliably during fast flings.)
                    LazyHStack(spacing: 8) {
                        ForEach(Array(stride(from: progress.pageCount, through: 1, by: -1)), id: \.self) { number in
                            PageThumbnail(page: number, riwayah: riwayah, isCurrent: number == shown)
                                .id(number)
                                .onTapGesture { withAnimation(.snappy) { scrollID = number } }
                        }
                    }
                    .scrollTargetLayout()
                    .frame(height: 64)
                }
                .contentMargins(.horizontal, geo.size.width / 2 - PageThumbnail.slot.width / 2, for: .scrollContent)
                .scrollTargetBehavior(.viewAligned(limitBehavior: .never))
                .scrollPosition(id: $scrollID, anchor: .center)
            }
            .frame(height: 64)
            .environment(\.layoutDirection, .leftToRight)
            .sensoryFeedback(.selection, trigger: scrollID)
        }
        .onAppear { scrollID = page }
        .onChange(of: page) { _, newValue in
            // Follow the reader, but never fight a scroll in progress.
            if !isScrolling, scrollID != newValue { scrollID = newValue }
        }
        .onChange(of: scrollID) { _, newValue in
            guard let newValue, newValue != page || isScrolling else { return }
            if !isScrolling { isScrolling = true; onScrubbing(true) }
            settleTask?.cancel()
            // Commit once the strip has been still for a moment.
            settleTask = Task {
                try? await Task.sleep(for: .milliseconds(500))
                guard !Task.isCancelled else { return }
                isScrolling = false
                page = newValue
                onScrubbing(false)
            }
        }
    }
}

/// Mini page: word boxes from the real page geometry, drawn as bars.
private struct PageThumbnail: View {
    let page: Int
    let riwayah: Riwayah
    let isCurrent: Bool

    /// Every cell takes the same slot so the strip's layout never shifts while
    /// scrolling; the current page only scales up visually.
    static let slot = CGSize(width: 30, height: 46)

    @State private var image: UIImage?

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 4, style: .continuous)
                .fill(Color(.systemBackground))
            if let image {
                Image(uiImage: image)
                    .resizable()
                    .renderingMode(.template)
                    .foregroundStyle(.primary.opacity(0.75))
                    .padding(2)
                    .transition(.opacity)
            }
        }
        .frame(width: Self.slot.width, height: Self.slot.height)
        .overlay(
            RoundedRectangle(cornerRadius: 4, style: .continuous)
                .strokeBorder(isCurrent ? Color.accentColor : .secondary.opacity(0.3), lineWidth: isCurrent ? 1.6 : 0.5))
        .shadow(color: .black.opacity(isCurrent ? 0.2 : 0), radius: 4, y: 2)
        .scaleEffect(isCurrent ? 1.32 : 1)
        .zIndex(isCurrent ? 1 : 0)
        .animation(.snappy(duration: 0.2), value: isCurrent)
        .task(id: page) {
            if let cached = ThumbnailCache.cached(page, riwayah: riwayah) { image = cached; return }
            let rendered = await ThumbnailCache.render(page, riwayah: riwayah)
            withAnimation(.easeOut(duration: 0.15)) { image = rendered }
        }
    }
}

/// Renders and caches page thumbnails from `PageGeometry`.
enum ThumbnailCache {
    private static let cache: NSCache<NSString, UIImage> = {
        let cache = NSCache<NSString, UIImage>()
        cache.countLimit = 300
        return cache
    }()

    private static func key(_ page: Int, _ riwayah: Riwayah) -> NSString { "\(riwayah.rawValue)-\(page)" as NSString }

    static func cached(_ page: Int, riwayah: Riwayah) -> UIImage? { cache.object(forKey: key(page, riwayah)) }

    /// Renders off the main thread (layout, measuring and drawing are thread-safe here).
    static func render(_ page: Int, riwayah: Riwayah) async -> UIImage? {
        await Task.detached(priority: .userInitiated) { image(forPage: page, riwayah: riwayah) }.value
    }

    static func image(forPage page: Int, riwayah: Riwayah) -> UIImage? {
        let cacheKey = key(page, riwayah)
        if let image = cache.object(forKey: cacheKey) { return image }
        guard let store = Mushaf.store(for: riwayah),
              let layout = store.page(page),
              let font = store.fontName(forPage: page) else { return nil }
        let full = CGSize(width: 393, height: 700)
        let geometry = PageGeometry(layout: layout,
                                    unitWidths: GlyphMeasurer.unitWidths(for: layout, fontName: font),
                                    size: full,
                                    metrics: .init(horizontalInset: 16, topInset: 16, bottomInset: 16))
        // ~98x175 pt drawn at 2x is plenty for a 40 pt-wide thumbnail.
        let scale: CGFloat = 0.25
        let format = UIGraphicsImageRendererFormat()
        format.scale = 2
        format.opaque = false
        let image = UIGraphicsImageRenderer(size: CGSize(width: full.width * scale, height: full.height * scale),
                                            format: format).image { ctx in
            let cg = ctx.cgContext
            cg.scaleBy(x: scale, y: scale)
            UIColor.black.setFill()
            UIColor.black.setStroke()
            for (rect, row) in zip(geometry.rowRects, geometry.rows) {
                switch row {
                case .words(let words):
                    for word in words {
                        let bar = CGRect(x: word.frame.minX, y: word.frame.midY - rect.height * 0.14,
                                         width: word.frame.width, height: rect.height * 0.28)
                        UIBezierPath(roundedRect: bar, cornerRadius: 3).fill()
                    }
                case .surahHeader:
                    let frame = rect.insetBy(dx: 0, dy: rect.height * 0.18)
                    let path = UIBezierPath(roundedRect: frame, cornerRadius: frame.height / 2)
                    path.lineWidth = 5
                    path.stroke()
                case .basmalah:
                    UIBezierPath(roundedRect: CGRect(x: rect.midX - rect.width * 0.2, y: rect.midY - rect.height * 0.1,
                                                     width: rect.width * 0.4, height: rect.height * 0.2),
                                 cornerRadius: 3).fill()
                }
            }
        }.withRenderingMode(.alwaysTemplate)
        cache.setObject(image, forKey: cacheKey)
        return image
    }
}

/// Places the scrub bubble row over the thumb at `x`, inside a track of `width` (plus the
/// card's margins); when the three bubbles are wider than that they shrink together.
private struct FittedScrubBubble<Content: View>: View {
    let x: CGFloat
    let width: CGFloat
    let y: CGFloat
    @ViewBuilder let content: Content
    @State private var natural: CGFloat = 0

    var body: some View {
        let available = width + 36
        let scale = natural > available ? available / natural : 1
        let half = natural * scale / 2
        content
            .fixedSize()
            .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { natural = $0 }
            .scaleEffect(scale, anchor: .bottom)
            .position(x: half * 2 >= available ? width / 2 : min(max(x, half - 18), width + 18 - half), y: y)
    }
}
