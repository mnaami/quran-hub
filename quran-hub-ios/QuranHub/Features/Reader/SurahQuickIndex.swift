import SwiftUI

/// Quick surah index under the reader's top bar (tap the surah name, or touch the page slider):
/// the surah list opened at the current surah, and a live preview of the chosen surah's first
/// page; "Open" jumps there. Tapping outside closes it.
///
/// With `followPage` (the page under the finger on the slider) the index follows the slider:
/// the surah of that page is highlighted and scrolled to the middle of the list, and the preview
/// shows that very page. Tapping a surah in the list takes over until the slider moves again.
struct SurahQuickIndex: View {
    let riwayah: Riwayah
    let currentSurah: Int
    let onOpen: (Int) -> Void
    let onDismiss: () -> Void
    var followPage: Int?
    /// The finger is still on the slider: the dimming steps back so the page stays visible.
    var dragging = false
    /// Any touch on the card (so a lingering card stays open).
    var onTouch: () -> Void = {}

    @Environment(AppSettings.self) private var settings
    @Environment(\.locale) private var locale
    @Environment(\.pageStyle) private var pageStyle
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var chosen: Int?
    /// A page picked on the slider; nil when a surah was picked in the list.
    @State private var pickedPage: Int?
    /// Trails the target a little while scrubbing fast (a page is costly to lay out).
    @State private var previewPage: Int?
    /// The last tapped row, to recognise a double tap.
    @State private var lastTap: (surah: Int, time: TimeInterval)?

    var body: some View {
        let store = Mushaf.store(for: riwayah)
        let surahs = store?.surahs ?? []
        let followed = followPage.flatMap { store?.surah(forPage: $0)?.number }
        let selected = chosen ?? followed ?? currentSurah
        let startPage = pickedPage ?? (chosen == nil ? followPage : nil)
            ?? surahs.first { $0.number == selected }?.startPage
            ?? store?.page(of: AyahRef(surah: selected, ayah: 1))

        ZStack(alignment: .top) {
            Color.black.opacity(dragging ? 0.06 : 0.18).ignoresSafeArea()
                .animation(.easeOut(duration: 0.2), value: dragging)
                .contentShape(Rectangle())
                .onTapGesture(perform: onDismiss)
            HStack(alignment: .top, spacing: 10) {
                ScrollViewReader { proxy in
                    ScrollView {
                        LazyVStack(spacing: 2) {
                            ForEach(surahs, id: \.number) { surah in
                                row(surah, selected: surah.number == selected, store: store)
                                    .id(surah.number)
                            }
                        }
                    }
                    .onAppear { proxy.scrollTo(selected, anchor: .center) }
                    .onChange(of: followPage) { _, page in
                        guard let page, let surah = store?.surah(forPage: page)?.number else { return }
                        pickedPage = page
                        guard surah != selected else { return }
                        // Glide a step of 1-2 surahs; on a bigger jump, snap so the list never lags.
                        let glides = abs(surah - selected) <= 2 && !reduceMotion
                        chosen = surah
                        withAnimation(glides ? .snappy(duration: 0.25) : nil) { proxy.scrollTo(surah, anchor: .center) }
                    }
                    .modifier(TouchOnScroll(onTouch: onTouch))
                }
                VStack(spacing: 8) {
                    if let shown = previewPage ?? startPage {
                        // Laid out at phone size, then scaled down, so it looks like the real page.
                        MushafPageView(pageNumber: shown, riwayah: riwayah, mode: settings.mode)
                            .id(shown)
                            .transition(.opacity)
                            .frame(width: 390, height: 632)
                            .scaleEffect(120 / 390)
                            .frame(width: 120, height: 194)
                            .background(pageStyle.background)
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                            .overlay(RoundedRectangle(cornerRadius: 8).stroke(.separator))
                            .allowsHitTesting(false)
                    }
                    Button { onTouch(); if let startPage { onOpen(startPage) } } label: {
                        Text("Open p. \(startPage ?? 1)").frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.bordered)
                    .disabled(startPage == nil)
                }
                .frame(width: 120)
                .animation(.easeOut(duration: 0.14), value: previewPage)
                .task(id: startPage) {
                    guard startPage != previewPage else { return }
                    if previewPage != nil { try? await Task.sleep(for: .milliseconds(45)) }
                    guard !Task.isCancelled else { return }
                    previewPage = startPage
                }
            }
            .padding(10)
            .frame(maxWidth: 520, maxHeight: 380)
            .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 24))
            .shadow(color: .black.opacity(0.15), radius: 16, y: 6)
            .padding(.horizontal, 12)
            .padding(.top, 64)
        }
    }

    private func row(_ surah: SurahInfo, selected: Bool, store: MushafStore?) -> some View {
        Button {
            onTouch()
            // One tap previews at once; a second tap on the same row opens the surah.
            let now = ProcessInfo.processInfo.systemUptime
            let isDouble = lastTap.map { $0.surah == surah.number && now - $0.time < 0.35 } ?? false
            lastTap = (surah.number, now)
            chosen = surah.number
            pickedPage = nil
            if isDouble, let page = surah.startPage ?? store?.page(of: AyahRef(surah: surah.number, ayah: 1)) {
                onOpen(page)
            }
        } label: {
            HStack(spacing: 8) {
                Text(surah.number, format: .number).font(.caption).foregroundStyle(Color(uiColor: .secondaryLabel)).frame(width: 26)
                VStack(alignment: .leading, spacing: 0) {
                    SurahCalligraphy(surah: surah.number, name: surah.nameArabic, size: 26)
                    if !locale.isArabicUI {
                        Text(verbatim: surah.nameSimple).font(.caption2).foregroundStyle(Color(uiColor: .secondaryLabel)).lineLimit(1)
                    }
                }
                Spacer(minLength: 4)
                if let page = surah.startPage ?? store?.page(of: AyahRef(surah: surah.number, ayah: 1)) {
                    Text(page, format: .number).font(.caption).foregroundStyle(Color(uiColor: .secondaryLabel))
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 4)
            .background(selected ? Color.accentColor.opacity(0.12) : .clear, in: RoundedRectangle(cornerRadius: 12))
            .animation(.easeOut(duration: 0.18), value: selected)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// A drag on the surah list counts as a touch (iOS 18+; on 17 only taps do).
private struct TouchOnScroll: ViewModifier {
    let onTouch: () -> Void
    func body(content: Content) -> some View {
        if #available(iOS 18.0, *) {
            content.onScrollPhaseChange { _, phase in if phase == .interacting { onTouch() } }
        } else {
            content
        }
    }
}
