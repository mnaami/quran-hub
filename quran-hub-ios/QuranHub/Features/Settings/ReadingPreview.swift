import SwiftUI

/// Settings › Reading: two tiny screens in the current paper that follow the choices below them.
/// Left: how the page turns (sideways or up), the page progress bar, and the keep-on / lock badges.
/// Right: what a long-press on an ayah opens.
struct ReadingPreview: View {
    @Environment(AppSettings.self) private var settings
    @Environment(\.colorScheme) private var colorScheme
    private var page: PageStyle { settings.pageTheme.resolved(colorScheme).style }

    var body: some View {
        HStack(spacing: 0) {
            VStack(spacing: 8) {
                TurnScreen(vertical: settings.verticalPages, progress: settings.progressStyle,
                           keepOn: settings.keepScreenOn, lock: settings.lockPortrait, page: page)
                Text(settings.verticalPages ? "Up and down" : "Sideways")
                    .font(.footnote).foregroundStyle(.secondary)
            }
            .frame(maxWidth: .infinity)
            VStack(spacing: 8) {
                LongPressScreen(style: settings.ayahSheetStyle, page: page)
                Text(sheetName).font(.footnote).foregroundStyle(.secondary)
            }
            .frame(maxWidth: .infinity)
        }
        .padding(.vertical, 10)
        .accessibilityHidden(true)
    }

    private var sheetName: LocalizedStringKey {
        switch settings.ayahSheetStyle {
        case .card: "Ayah card"
        case .study: "Study sheet"
        case .lift: "Inline menu"
        }
    }
}

private let screenSize = CGSize(width: 112, height: 196)

private struct MiniScreen<Content: View>: View {
    let page: PageStyle
    var size = screenSize
    @ViewBuilder let content: Content

    var body: some View {
        ZStack { content }
            .frame(width: size.width, height: size.height)
            .background(page.background)
            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(Color.secondary.opacity(0.3), lineWidth: 0.8))
            // Physical layout (offsets, right-hand badges); only the lines themselves run right to left.
            .environment(\.layoutDirection, .leftToRight)
    }
}

/// Text lines of a mini page with gold ayah markers; `highlightLine` (and the next) get the selection tint.
private struct PreviewLines: View {
    let page: PageStyle
    var highlightLine = -1
    var highlightOpacity: Double = 1
    private let widths: [CGFloat] = [1, 1, 0.94, 1, 1, 0.97, 1, 1, 0.9, 1, 0.6]

    var body: some View {
        VStack(alignment: .leading, spacing: 9) {
            ForEach(widths.indices, id: \.self) { i in
                GeometryReader { geo in
                    ZStack(alignment: .leading) {
                        if highlightLine >= 0, i == highlightLine || i == highlightLine + 1 {
                            RoundedRectangle(cornerRadius: 2).fill(page.highlight.opacity(highlightOpacity)).frame(height: 9)
                        }
                        HStack(spacing: 3) {
                            Capsule().fill(page.inkColor.opacity(0.5)).frame(height: 3)
                            if i == 2 || i == 7 {
                                Circle().fill(page.highlight.opacity(0.55)).overlay(Circle().strokeBorder(page.highlight, lineWidth: 0.8))
                                    .frame(width: 6, height: 6)
                                Capsule().fill(page.inkColor.opacity(0.5)).frame(width: 14, height: 3)
                            }
                        }
                        .frame(width: geo.size.width * widths[i])
                    }
                    .frame(maxHeight: .infinity)
                }
                .frame(height: 5)
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 16)
        .frame(width: screenSize.width, height: screenSize.height)
        // Mushaf lines run right to left whatever the app language.
        .environment(\.layoutDirection, .rightToLeft)
    }
}

private struct TurnScreen: View {
    let vertical: Bool
    /// nil draws the page alone, without the progress bar and badges.
    var progress: PageProgressStyle?
    var keepOn = false
    var lock = false
    var animate = true
    let page: PageStyle
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        MiniScreen(page: page) {
            // A slow loop: rest, half-turn to show where the next page comes from, back.
            // When still, it holds the half-turn so the direction stays readable.
            TimelineView(.animation(paused: reduceMotion || !animate)) { context in
                let peek = 34 * (!animate ? 1 : reduceMotion ? 0.5 : Self.turn(at: context.date))
                ZStack {
                    if vertical {
                        // The page slides up; the next one rises from below.
                        PreviewLines(page: page).offset(y: -peek)
                        nextPage(edge: .top).offset(y: screenSize.height - peek)
                    } else {
                        // Like a printed mushaf: the page moves right and the next one comes in from the left.
                        PreviewLines(page: page).offset(x: peek)
                        nextPage(edge: .trailing).offset(x: -screenSize.width + peek)
                    }
                }
            }
            if let progress {
                badges
                ProgressPreview(style: progress, page: page)
                    .frame(maxHeight: .infinity, alignment: .bottom)
            }
        }
    }

    private func nextPage(edge: Edge) -> some View {
        PreviewLines(page: page)
            .background(page.background)
            .overlay(alignment: edge == .top ? .top : .trailing) {
                Rectangle().fill(page.inkColor.opacity(0.15))
                    .frame(width: edge == .top ? nil : 0.8, height: edge == .top ? 0.8 : nil)
            }
    }

    /// 0 … 1 … 0 over 3.6 s, resting at 0 for the first 1.3 s.
    static func turn(at date: Date) -> CGFloat {
        let t = date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 3.6)
        func ease(_ x: Double) -> CGFloat { CGFloat(x * x * (3 - 2 * x)) }
        switch t {
        case ..<1.3: return 0
        case ..<1.9: return ease((t - 1.3) / 0.6)
        case ..<2.7: return 1
        case ..<3.3: return 1 - ease((t - 2.7) / 0.6)
        default: return 0
        }
    }

    /// Sun = keep screen on; portrait lock = lock portrait. They fade with the switches.
    private var badges: some View {
        HStack(spacing: 2) {
            Image(systemName: "lock.rotation").opacity(lock ? 1 : 0)
            Image(systemName: "sun.max").opacity(keepOn ? 1 : 0)
        }
        .font(.system(size: 8, weight: .semibold))
        .foregroundStyle(page.secondary)
        .padding(.horizontal, 2).padding(.vertical, 1)
        .background(page.background.opacity(keepOn || lock ? 0.92 : 0), in: RoundedRectangle(cornerRadius: 5))
        .padding(.top, 3).padding(.trailing, 4)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
        .animation(.easeInOut(duration: 0.2), value: keepOn)
        .animation(.easeInOut(duration: 0.2), value: lock)
    }
}

/// A mini screen at half size, for the option rows.
private struct Thumb<Content: View>: View {
    @ViewBuilder let content: Content

    var body: some View {
        content
            .scaleEffect(0.5)
            .frame(width: screenSize.width / 2, height: screenSize.height / 2)
            .accessibilityHidden(true)
    }
}

/// Page-turning option: only the chosen direction moves.
struct PageTurnThumb: View {
    let vertical: Bool
    let selected: Bool
    @Environment(AppSettings.self) private var settings
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        Thumb { TurnScreen(vertical: vertical, animate: selected, page: settings.pageTheme.resolved(colorScheme).style) }
    }
}

struct AyahSheetThumb: View {
    let style: AyahSheetStyle
    @Environment(AppSettings.self) private var settings
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        Thumb { LongPressScreen(style: style, page: settings.pageTheme.resolved(colorScheme).style) }
    }
}

/// Progress option: that bar across a strip of the current paper.
struct ProgressStrip: View {
    let style: PageProgressStyle
    @Environment(AppSettings.self) private var settings
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let page = settings.pageTheme.resolved(colorScheme).style
        let zoom: CGFloat = 1.6
        GeometryReader { geo in
            ProgressPreview(style: style, page: page, hairline: false)
                .frame(width: geo.size.width / zoom)
                .scaleEffect(zoom)
                .frame(width: geo.size.width, height: geo.size.height)
        }
        .frame(height: 44)
        .background(page.background)
        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
        .environment(\.layoutDirection, .leftToRight)
        .accessibilityHidden(true)
    }
}

/// Leading tile of a Reading switch; the same icons as the preview's badges.
struct ReadingToggleIcon: View {
    let systemName: String

    var body: some View {
        Image(systemName: systemName)
            .font(.system(size: 15, weight: .medium))
            .foregroundStyle(Color.accentColor)
            .frame(width: 29, height: 29)
            .background(Color.accentColor.opacity(0.12), in: RoundedRectangle(cornerRadius: 7, style: .continuous))
            .accessibilityHidden(true)
    }
}

private struct ProgressPreview: View {
    let style: PageProgressStyle
    let page: PageStyle
    var hairline = true
    private var track: Color { page.inkColor.opacity(0.18) }

    var body: some View {
        ZStack {
            switch style {
            case .books:
                GeometryReader { geo in
                    ZStack(alignment: .leading) {
                        Capsule().fill(track).frame(height: 2.5)
                        Capsule().fill(Color.accentColor).frame(width: geo.size.width * 0.38, height: 2.5)
                        Circle().fill(.white).shadow(color: .black.opacity(0.25), radius: 1)
                            .frame(width: 8, height: 8).offset(x: geo.size.width * 0.38 - 4)
                    }
                    .frame(maxHeight: .infinity)
                }
                .frame(height: 8)
            case .mushafMap:
                VStack(spacing: 2) {
                    HStack(spacing: 1) {
                        ForEach(0..<15, id: \.self) { i in
                            RoundedRectangle(cornerRadius: 1).fill(i == 5 ? Color.accentColor : track).frame(height: 5)
                        }
                    }
                    HStack {
                        ForEach(0..<6, id: \.self) { i in
                            if i > 0 { Spacer(minLength: 0) }
                            Circle().fill(page.secondary.opacity(0.6)).frame(width: 2, height: 2)
                        }
                    }
                }
            case .filmstrip:
                HStack(spacing: 0) {
                    ForEach(0..<7, id: \.self) { i in
                        if i > 0 { Spacer(minLength: 0) }
                        let current = i == 3
                        RoundedRectangle(cornerRadius: 1.5).fill(page.background)
                            .overlay(RoundedRectangle(cornerRadius: 1.5)
                                .strokeBorder(current ? Color.accentColor : track, lineWidth: current ? 1.2 : 0.6))
                            .overlay(VStack(spacing: 1.5) { ForEach(0..<3, id: \.self) { _ in Rectangle().fill(track).frame(width: 5, height: 0.8) } })
                            .frame(width: current ? 10 : 8, height: current ? 15 : 12)
                    }
                }
            }
        }
        .transition(.opacity)
        .id(style)
        .padding(.horizontal, 9)
        .frame(height: 24)
        .frame(maxWidth: .infinity)
        .background(page.background)
        .overlay(alignment: .top) {
            if hairline { Rectangle().fill(page.inkColor.opacity(0.12)).frame(height: 0.5) }
        }
        .animation(.easeInOut(duration: 0.25), value: style)
    }
}

private struct LongPressScreen: View {
    let style: AyahSheetStyle
    let page: PageStyle
    private let sheet = Color(uiColor: .secondarySystemGroupedBackground)
    private let line = Color.primary.opacity(0.45)
    private let faint = Color.primary.opacity(0.2)

    var body: some View {
        MiniScreen(page: page) {
            // The tall study sheet would cover a mid-page ayah.
            PreviewLines(page: page, highlightLine: style == .study ? 0 : 3)
            Color.black.opacity(style == .lift ? 0.08 : 0.22)
            Group {
                switch style {
                case .card:
                    sheetBox(height: 88) {
                        bar(line, 1); bar(line, 0.7)
                        HStack(spacing: 5) {
                            Circle().fill(Color.accentColor).frame(width: 13, height: 13)
                            ForEach(0..<3, id: \.self) { _ in Circle().fill(faint).frame(width: 13, height: 13) }
                        }
                        .padding(.vertical, 3)
                        bar(faint, 1); bar(faint, 0.85)
                    }
                case .study:
                    sheetBox(height: 152) {
                        bar(line, 0.5, height: 4).padding(.bottom, 3)
                        ForEach(0..<8, id: \.self) { i in bar(faint, i % 3 == 2 ? 0.8 : 1) }
                        HStack(spacing: 4) {
                            ForEach(0..<3, id: \.self) { i in Circle().fill(i == 1 ? line : faint).frame(width: 4, height: 4) }
                        }
                        .frame(maxWidth: .infinity).padding(.top, 4)
                    }
                case .lift:
                    VStack(alignment: .leading, spacing: 6) {
                        ForEach(0..<4, id: \.self) { i in
                            HStack(spacing: 4) {
                                Circle().fill(i == 0 ? Color.accentColor : line).frame(width: 6, height: 6)
                                Capsule().fill(faint).frame(height: 2.5)
                            }
                        }
                    }
                    .padding(.horizontal, 7).padding(.vertical, 6)
                    .frame(width: 64)
                    .background(sheet, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                    .shadow(color: .black.opacity(0.2), radius: 5, y: 2)
                    .padding(.top, 84).padding(.trailing, 12)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                }
            }
            .id(style)
            .transition(.opacity)
        }
        .animation(.easeInOut(duration: 0.25), value: style)
    }

    private func sheetBox<C: View>(height: CGFloat, @ViewBuilder content: () -> C) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            Capsule().fill(Color.gray.opacity(0.5)).frame(width: 18, height: 2.5)
                .frame(maxWidth: .infinity).padding(.top, 5).padding(.bottom, 2)
            content()
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 10)
        .frame(maxWidth: .infinity)
        .frame(height: height)
        .background(sheet, in: UnevenRoundedRectangle(topLeadingRadius: 12, topTrailingRadius: 12, style: .continuous))
        .shadow(color: .black.opacity(0.18), radius: 4, y: -1)
        .frame(maxHeight: .infinity, alignment: .bottom)
    }

    private func bar(_ color: Color, _ fraction: CGFloat, height: CGFloat = 3) -> some View {
        GeometryReader { geo in Capsule().fill(color).frame(width: geo.size.width * fraction, height: height) }
            .frame(height: height)
    }
}

// MARK: - Other topics

/// Settings › Mushaf: the first page as the reader draws it, in the chosen riwayah, display and paper.
struct MushafPreview: View {
    @Environment(AppSettings.self) private var settings
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let page = settings.pageTheme.resolved(colorScheme).style
        VStack(spacing: 8) {
            MiniScreen(page: page, size: CGSize(width: 132, height: 214)) {
                // Laid out at phone size, then scaled down, so it looks like the real page.
                MushafPageView(pageNumber: 1, riwayah: settings.riwayah, mode: settings.mode)
                    .id("\(settings.riwayah.rawValue)-\(settings.mode.rawValue)")
                    .transition(.opacity)
                    .frame(width: 390, height: 632)
                    .scaleEffect(132 / 390)
                    .frame(width: 132, height: 214)
                    .environment(\.pageStyle, page)
                    .allowsHitTesting(false)
            }
            .animation(.easeInOut(duration: 0.25), value: settings.riwayah)
            .animation(.easeInOut(duration: 0.25), value: settings.mode)
            Text(settings.riwayah == .hafs ? "Hafs from ʿĀṣim" : "Warsh from Nāfiʿ")
                .font(.footnote).foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 10)
        .accessibilityHidden(true)
    }
}

/// Settings › Recitation: a page with the playing ayah and the mini player. On a half-turn the
/// recitation moves to the next page's first ayah when "Follow page" is on, and stays put when off.
struct RecitationPreview: View {
    @Environment(AppSettings.self) private var settings
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        let page = settings.pageTheme.resolved(colorScheme).style
        let follows = settings.audioFollowsSwipes
        VStack(spacing: 8) {
            MiniScreen(page: page) {
                TimelineView(.animation(paused: reduceMotion)) { context in
                    let turn = reduceMotion ? 0.6 : Self.turn(at: context.date)
                    let peek = 52 * turn
                    ZStack {
                        PreviewLines(page: page, highlightLine: 5, highlightOpacity: follows ? 1 - turn : 1)
                            .offset(x: peek)
                        PreviewLines(page: page, highlightLine: follows ? 0 : -1, highlightOpacity: turn)
                            .background(page.background)
                            .overlay(alignment: .trailing) { Rectangle().fill(page.inkColor.opacity(0.15)).frame(width: 0.8) }
                            .offset(x: -screenSize.width + peek)
                    }
                }
                miniPlayer.frame(maxHeight: .infinity, alignment: .bottom)
            }
            Text(follows ? "Follows swipes" : "Off").font(.footnote).foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 10)
        .accessibilityHidden(true)
    }

    private var miniPlayer: some View {
        HStack(spacing: 5) {
            Circle().fill(Color.accentColor).frame(width: 13, height: 13)
                .overlay(HStack(spacing: 1.5) { ForEach(0..<2, id: \.self) { _ in Rectangle().fill(.white).frame(width: 1.5, height: 5) } })
            VStack(alignment: .leading, spacing: 3) {
                Capsule().fill(Color.primary.opacity(0.35)).frame(width: 52, height: 2.5)
                Capsule().fill(Color.primary.opacity(0.2)).frame(width: 32, height: 2)
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 6)
        .frame(height: 24)
        .background(Color(uiColor: .secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
        .shadow(color: .black.opacity(0.15), radius: 3, y: 1)
        .padding(6)
    }

    /// 0 … 1 … 0 over 4 s, resting at 0 for the first 1.3 s.
    static func turn(at date: Date) -> CGFloat {
        let t = date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 4)
        func ease(_ x: Double) -> CGFloat { CGFloat(x * x * (3 - 2 * x)) }
        switch t {
        case ..<1.3: return 0
        case ..<2.0: return ease((t - 1.3) / 0.7)
        case ..<3.0: return 1
        case ..<3.6: return 1 - ease((t - 3.0) / 0.6)
        default: return 0
        }
    }
}

/// Settings › Numbers: a page's juz and page number in the chosen digits.
struct NumbersPreview: View {
    @Environment(AppSettings.self) private var settings
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let page = settings.pageTheme.resolved(colorScheme).style
        let locale = settings.digitStyle.locale(base: Locale(identifier: "en"), uiLanguage: DigitStyle.uiLanguage)
        VStack(spacing: 8) {
            MiniScreen(page: page, size: CGSize(width: 228, height: 118)) {
                VStack(spacing: 0) {
                    HStack {
                        (Text("Juz") + Text(verbatim: " ") + Text(3, format: .number.locale(locale)))
                            .font(.system(size: 12)).foregroundStyle(page.secondary)
                        Spacer()
                        SurahCalligraphy(surah: 2, name: "البقرة", size: 18).foregroundStyle(page.inkColor)
                    }
                    VStack(alignment: .trailing, spacing: 8) {
                        ForEach(0..<3, id: \.self) { i in
                            GeometryReader { geo in
                                Capsule().fill(page.inkColor.opacity(0.45))
                                    .frame(width: geo.size.width * (i == 2 ? 0.7 : 1), height: 3)
                                    .frame(maxWidth: .infinity, alignment: .trailing)
                            }
                            .frame(height: 3)
                        }
                    }
                    .frame(maxHeight: .infinity)
                    Text(50, format: .number.locale(locale))
                        .font(.system(size: 14, weight: .medium)).foregroundStyle(page.inkColor)
                        .contentTransition(.numericText())
                }
                .padding(.horizontal, 12).padding(.vertical, 8)
            }
            .animation(.easeInOut(duration: 0.25), value: settings.digitStyle)
            Text(settings.digitStyle.localizedName).font(.footnote).foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 10)
        .accessibilityHidden(true)
    }
}
