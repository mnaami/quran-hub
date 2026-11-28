import SwiftUI
import UIKit

/// Full-bleed mushaf reader. Pages turn right to left, like a printed mushaf,
/// whatever the UI language. A single tap shows or hides the chrome; a long
/// press on a word selects its ayah and opens the ayah actions sheet.
struct ReaderView: View {
    @Environment(AppSettings.self) private var settings
    @Environment(Router.self) private var router
    @State private var page: Int = 1
    @State private var showsChrome = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorScheme) private var colorScheme

    /// One motion for the whole chrome (top bar, progress card, tab bar, status bar, mini
    /// player): a no-bounce spring of about 0.35 s, or a short fade with Reduce Motion.
    private var pageStyle: PageStyle { settings.pageTheme.resolved(colorScheme).style }

    private var chromeAnimation: Animation { reduceMotion ? .easeInOut(duration: 0.2) : .spring(duration: 0.35, bounce: 0) }
    private func chromeTransition(_ edge: Edge) -> AnyTransition {
        reduceMotion ? .opacity : .move(edge: edge).combined(with: .opacity)
    }
    /// Ayah chosen by long press; drives the actions sheet.
    @State private var selection: AyahSelection?
    /// Ayah briefly highlighted after opening it from a bookmark.
    @State private var flash: AyahSelection?
    /// When the last long press began. The finger lifting after a long press
    /// also ends a tap, which must not toggle the chrome.
    @State private var lastLongPress = Date.distantPast
    /// Last router request applied, so a request made before the reader
    /// existed (e.g. from another tab at launch) is applied once on appear.
    @State private var handledRequestID: Int?
    /// Hides the chrome a moment after scrubbing ends.
    @State private var autoHide: Task<Void, Never>?
    @State private var debugScrubPreview: Int?
    /// False until the pager shows the restored page (see the riwayah task).
    @State private var isPositioned = false
    @State private var player = RecitationPlayer.shared
    /// Page the player is turning to while following the recitation (not a user swipe).
    @State private var autoTurnTarget: Int?
    @State private var swipeRestart: Task<Void, Never>?
    /// The user dragged the reader away from the recitation; cleared once it rests on the playing page.
    @State private var userDetached = false
    @State private var isVisible = false
    @State private var lastTouch = Date.now
    @Environment(\.scenePhase) private var scenePhase
    /// The page slider is being dragged (the progress card must not move then).
    @State private var isScrubbing = false
    /// Tab the ayah sheet opens on (debug hook only; long press opens the actions).
    @State private var sheetTab: AyahActionsSheet.Tab = .actions
    /// Auto-scroll mode: the strip covers the pager, which comes back on the strip's page.
    @State private var autoScrolling = false
    @State private var autoRunning = false
    @State private var autoStartPage = 1
    @State private var autoPage = 1
    /// A page is pinch-zoomed: the pager doesn't turn until it zooms back out.
    @State private var zoomedPage: Int?
    /// The quick surah index under the top bar is open.
    @State private var quickIndex = false
    /// Touching the page slider opens the quick index, which then follows the finger.
    @State private var sliderPage: Int?
    @State private var sliderDragging = false
    /// After the finger lifts, the index stays a moment, then closes unless it was touched.
    @State private var indexLinger: Task<Void, Never>?

    var body: some View {
        let riwayah = settings.riwayah

        // A lazy pager: only pages near the screen are built. (A page-style
        // TabView builds all 604 pages' content at launch.) Pages are laid out
        // left to right in reverse order, so page 1 is on the right and the
        // mushaf pages right to left whatever the UI language.
        // Settings › Reading › Page turning: up and down stacks the pages with page 1 at the top.
        ScrollView(settings.verticalPages ? .vertical : .horizontal) {
            if settings.verticalPages {
                LazyVStack(spacing: 0) {
                    ForEach(1...riwayah.pageCount, id: \.self) { number in pagerPage(number, riwayah: riwayah) }
                }
                .scrollTargetLayout()
            } else {
                LazyHStack(spacing: 0) {
                    ForEach(Array(stride(from: riwayah.pageCount, through: 1, by: -1)), id: \.self) { number in
                        pagerPage(number, riwayah: riwayah)
                    }
                }
                .scrollTargetLayout()
            }
        }
        .id(settings.verticalPages)
        .scrollTargetBehavior(.paging)
        .scrollDisabled(zoomedPage != nil)
        // Rotation changes the page width: snap back onto the current page.
        .onGeometryChange(for: CGSize.self) { $0.size } action: { _ in
            let current = page
            Task { @MainActor in
                page = current == 1 ? 2 : current - 1
                page = current
            }
        }
        .scrollIndicators(.hidden)
        .scrollPosition(id: Binding(get: { page }, set: { if let new = $0 { page = new } }))
        .simultaneousGesture(DragGesture(minimumDistance: 12).onChanged { value in
            if (abs(value.translation.width) > abs(value.translation.height)) != settings.verticalPages { userDetached = true }
        }.onEnded { _ in
            // A drag that ended back on the playing page re-attaches once the pager rests.
            Task {
                try? await Task.sleep(for: .milliseconds(450))
                if let ayah = player.highlightAyah, let store = Mushaf.store(for: settings.riwayah),
                   Recitation.page(page, of: store, contains: ayah) { userDetached = false }
            }
        })
        .environment(\.layoutDirection, .leftToRight)
        .opacity(isPositioned ? 1 : 0)
        .animation(.easeOut(duration: 0.15), value: isPositioned)
        .background(pageStyle.background.ignoresSafeArea())
        // Page colours for everything the mushaf draws; a quick crossfade when they change.
        .environment(\.pageStyle, pageStyle)
        .environment(\.surahBand, settings.surahBand)
        .animation(.easeInOut(duration: 0.25), value: settings.pageTheme.resolved(colorScheme))
        // All edges: the page keeps its size when the tab bar and status bar come and go, and
        // in landscape the pages are as wide as the paging (the notch insets are on the sides;
        // LandscapeFit keeps the text clear of them).
        .ignoresSafeArea()
        .contentShape(Rectangle())
        .onTapGesture {
            guard Date.now.timeIntervalSince(lastLongPress) > 2 else { return }
            withAnimation(chromeAnimation) { showsChrome.toggle() }
        }
        .overlay {
            if autoScrolling {
                AutoScrollReaderView(
                    startPage: autoStartPage, riwayah: riwayah, running: $autoRunning,
                    held: selection != nil,
                    bottomInset: player.isActive && player.riwayah == riwayah ? 72 : 0,
                    highlight: { number in
                        if let selection, selection.page == number { return selection.ayah }
                        return player.riwayah == riwayah ? player.highlightAyah : nil
                    },
                    onPageInView: { autoPage = $0; settings.lastPage[riwayah] = $0 },
                    onLongPressAyah: { number, ayah in selection = AyahSelection(page: number, ayah: ayah) },
                    onClose: exitAutoScroll)
                .background(pageStyle.background)
                .transition(.opacity)
            }
        }
        .overlay(alignment: .top) {
            if showsChrome {
                ReaderTopBar(page: page, riwayah: riwayah, onAutoScroll: enterAutoScroll,
                             onSurahTap: { sliderPage = nil; withAnimation(.easeOut(duration: 0.2)) { quickIndex = true } })
                    .transition(chromeTransition(.top))
            }
        }
        .overlay { quickIndexOverlay }
        .overlay(alignment: .bottom) {
            VStack(spacing: 8) {
                if player.isActive && player.riwayah == riwayah {
                    MiniPlayerView()
                        .padding(.bottom, showsChrome ? 0 : 8)
                        .transition(chromeTransition(.bottom))
                }
                if showsChrome {
                    PageProgressBar(style: settings.progressStyle, riwayah: riwayah, page: $page,
                                    pageCount: riwayah.pageCount,
                                    onScrubbing: scrubbingChanged,
                                    previewPage: debugScrubPreview,
                                    onScrubPage: sliderPageChanged,
                                    showsBubble: Mushaf.store(for: riwayah) == nil)
                        .swipeDownToDismiss(isLocked: isScrubbing) {
                            autoHide?.cancel()
                            withAnimation(chromeAnimation) { showsChrome = false }
                        }
                        .transition(chromeTransition(.bottom))
                }
            }
            .animation(.easeInOut(duration: 0.25), value: player.isActive)
        }
        // Settings › Reading › Ayah long-press: a sheet (Card, Study) or a menu beside the ayah (Lift).
        .sheet(item: Binding(get: { settings.ayahSheetStyle == .lift ? nil : selection },
                             set: { selection = $0 })) { selection in
            AyahActionsSheet(selection: selection, riwayah: riwayah, style: settings.ayahSheetStyle, initialTab: sheetTab)
        }
        .overlay {
            if settings.ayahSheetStyle == .lift, let selection {
                AyahLiftMenu(model: AyahModel(selection: selection, riwayah: riwayah), anchorY: LongPressAnchor.windowY,
                             startOnTafsir: sheetTab == .tafsir) { self.selection = nil; sheetTab = .actions }
                    .id(selection.id)
            }
        }
        .task(id: riwayah) {
            var target = settings.currentPage(for: riwayah)
            #if DEBUG
            // Screenshot hooks: -debug.page <n>, -debug.showChrome 1, -debug.scrubPreview <page>.
            let debugPage = UserDefaults.standard.integer(forKey: "debug.page")
            if debugPage > 0 { target = min(debugPage, riwayah.pageCount) }
            #endif
            // Hidden for one frame while the pager scrolls to the restored page,
            // so the first page doesn't flash.
            isPositioned = false
            if player.isActive && player.riwayah != riwayah { player.stop() }
            autoTurnTarget = target // the page the reader opens on is not a page turn
            page = target
            try? await Task.sleep(for: .milliseconds(60))
            isPositioned = true
            if let request = router.pageRequest { apply(request) }
            followRecitation(player.highlightAyah)
            #if DEBUG
            if UserDefaults.standard.bool(forKey: "debug.showChrome") { showsChrome = true }
            // -debug.autoScroll YES starts auto-scroll on the page shown.
            if UserDefaults.standard.bool(forKey: "debug.autoScroll") { enterAutoScroll() }
            let preview = UserDefaults.standard.integer(forKey: "debug.scrubPreview")
            if preview > 0 { debugScrubPreview = preview; sliderPage = preview; sliderDragging = true; quickIndex = true }
            // -debug.tafsir 2:255 opens that ayah's tafsir.
            if let ref = UserDefaults.standard.string(forKey: "debug.tafsir")?.split(separator: ":"),
               ref.count == 2, let surah = Int(ref[0]), let number = Int(ref[1]) {
                let ayah = AyahRef(surah: surah, ayah: number)
                if let store = Mushaf.store(for: riwayah), let target = store.page(of: ayah) {
                    page = target
                    sheetTab = .tafsir
                    selection = AyahSelection(page: target, ayah: ayah)
                }
            }
            // -debug.ayah 2:148 long-presses that ayah (its ayah sheet); -debug.ayahSheet study picks the style.
            if let style = UserDefaults.standard.string(forKey: "debug.ayahSheet").flatMap(AyahSheetStyle.init(rawValue:)) {
                settings.ayahSheetStyle = style
            }
            if let ref = UserDefaults.standard.string(forKey: "debug.ayah")?.split(separator: ":"),
               ref.count == 2, let surah = Int(ref[0]), let number = Int(ref[1]) {
                let ayah = AyahRef(surah: surah, ayah: number)
                if let store = Mushaf.store(for: riwayah), let target = store.page(of: ayah) {
                    page = target
                    selection = AyahSelection(page: target, ayah: ayah)
                }
            }
            #endif
        }
        .onChange(of: page) { _, newValue in
            settings.lastPage[riwayah] = newValue
        }
        .onChange(of: router.pageRequest) { _, request in
            if let request { apply(request) }
        }
        .onChange(of: player.highlightAyah) { _, ayah in followRecitation(ayah) }
        .onChange(of: page) { _, newPage in
            // Restart from the new page once the pager has settled (one jump for a fast multi-page swipe).
            swipeRestart?.cancel()
            swipeRestart = Task {
                try? await Task.sleep(for: .milliseconds(400))
                guard !Task.isCancelled else { return }
                restartFromSwipe(on: newPage)
            }
        }
        .onAppear {
            isVisible = true
            lastTouch = .now
            followRecitation(player.highlightAyah)
        }
        .onDisappear { isVisible = false; if autoScrolling { exitAutoScroll() }; updateKeepAwake() }
        // Keep the screen on while reading (Settings › Reading); re-checked every 30 s for the idle limit.
        .task(id: "\(isVisible)\(scenePhase)\(settings.keepScreenOn)\(player.isPlaying)\(autoScrolling && autoRunning)") {
            while !Task.isCancelled {
                updateKeepAwake()
                try? await Task.sleep(for: .seconds(30))
            }
        }
        .onChange(of: page) { lastTouch = .now }
        // While a recitation plays, the bars get out of the way: 3 s after playback starts (or
        // after the user shows them) the chrome hides and only the audio card stays.
        .task(id: autoHideKey) { await hideChromeWhileReciting() }
        .simultaneousGesture(TapGesture().onEnded { lastTouch = .now })
        // Back in the foreground (screen on again): catch up with the recitation.
        .onChange(of: scenePhase) { _, phase in if phase == .active { followRecitation(player.highlightAyah) } }
        .toolbar(showsChrome ? .visible : .hidden, for: .tabBar)
        .statusBarHidden(!showsChrome)
    }

    private func pagerPage(_ number: Int, riwayah: Riwayah) -> some View {
        LandscapeFit {
            ZoomablePage(isCurrent: number == page,
                         onZoomChange: { zoomedPage = $0 ? number : (zoomedPage == number ? nil : zoomedPage) }) {
                MushafPageView(pageNumber: number, riwayah: riwayah, mode: settings.mode,
                               highlight: highlight(on: number),
                               onLongPressAyah: { ayah in select(ayah, page: number) })
            }
        }
            // Keep the page's last line clear of the mini player.
            .padding(.bottom, player.isActive && player.riwayah == riwayah ? 64 : 0)
            .containerRelativeFrame([.horizontal, .vertical])
            .id(number)
    }

    private var autoHideKey: String {
        "\(player.isPlaying && player.riwayah == settings.riwayah)\(showsChrome)\(isScrubbing)\(selection?.id ?? "")\(quickIndex)"
    }

    private func hideChromeWhileReciting() async {
        guard player.isPlaying, player.riwayah == settings.riwayah, showsChrome, !isScrubbing, selection == nil, !quickIndex else { return }
        try? await Task.sleep(for: .seconds(3))
        guard !Task.isCancelled else { return }
        withAnimation(chromeAnimation) { showsChrome = false }
    }

    @ViewBuilder private var quickIndexOverlay: some View {
        if quickIndex {
            SurahQuickIndex(riwayah: settings.riwayah,
                            currentSurah: Mushaf.store(for: settings.riwayah)?.surah(forPage: page)?.number ?? 1,
                            onOpen: { target in
                                closeQuickIndex()
                                page = target
                            },
                            onDismiss: closeQuickIndex,
                            followPage: sliderPage, dragging: sliderDragging,
                            onTouch: { indexLinger?.cancel() })
                .transition(.opacity)
        }
    }

    private func enterAutoScroll() {
        autoStartPage = page
        autoPage = page
        autoRunning = true
        withAnimation(chromeAnimation) { showsChrome = false }
        withAnimation(.easeInOut(duration: 0.2)) { autoScrolling = true }
    }

    private func exitAutoScroll() {
        autoRunning = false
        autoTurnTarget = autoPage // coming back is not a page turn for the recitation
        page = autoPage
        withAnimation(.easeInOut(duration: 0.2)) { autoScrolling = false }
    }

    private func updateKeepAwake() {
        UIApplication.shared.isIdleTimerDisabled = KeepAwake.shouldKeepAwake(
            enabled: settings.keepScreenOn, readerVisible: isVisible, foreground: scenePhase == .active,
            audioPlaying: player.isPlaying || (autoScrolling && autoRunning), idleFor: Date.now.timeIntervalSince(lastTouch))
    }

    /// Unless the user dragged elsewhere: a user who swiped away is never pulled back.
    private func followRecitation(_ ayah: AyahRef?) {
        let riwayah = settings.riwayah
        guard let ayah, player.riwayah == riwayah, let store = Mushaf.store(for: riwayah),
              SwipeFollow.shouldFollow(pageShowsAyah: Recitation.page(page, of: store, contains: ayah),
                                       userDetached: userDetached, userScrolling: false),
              let target = store.page(of: ayah) else { return }
        autoTurnTarget = target
        withAnimation(.easeInOut(duration: 0.35)) { page = target }
    }

    /// The reader settled on `page`: restart the recitation there if the user turned to it.
    private func restartFromSwipe(on page: Int) {
        let autoTurn = autoTurnTarget == page
        autoTurnTarget = nil
        let riwayah = settings.riwayah
        guard player.isActive, player.riwayah == riwayah, let store = Mushaf.store(for: riwayah) else { return }
        if let playing = player.highlightAyah, Recitation.page(page, of: store, contains: playing) { userDetached = false }
        guard let ayah = SwipeFollow.restartAyah(onPage: Recitation.ayahs(onPage: page, store: store),
                                                 playing: player.highlightAyah,
                                                 enabled: settings.audioFollowsSwipes, autoTurn: autoTurn)
        else { return }
        player.jump(to: ayah)
        userDetached = false
    }

    private func closeQuickIndex() {
        indexLinger?.cancel()
        withAnimation(.easeOut(duration: 0.2)) { quickIndex = false }
        sliderPage = nil
        sliderDragging = false
    }

    /// The slider is touched: the quick index opens and follows the finger. Once released it
    /// shows the page the reader landed on, and closes after a moment unless it was touched.
    private func sliderPageChanged(_ scrubbed: Int?) {
        indexLinger?.cancel()
        if let scrubbed {
            sliderPage = scrubbed
            sliderDragging = true
            if !quickIndex { withAnimation(.easeOut(duration: 0.18)) { quickIndex = true } }
        } else {
            sliderPage = page
            sliderDragging = false
            indexLinger = Task {
                try? await Task.sleep(for: .seconds(2.2))
                guard !Task.isCancelled else { return }
                closeQuickIndex()
            }
        }
    }

    /// Keep the chrome open while scrubbing; close it 2.5 s after release.
    private func scrubbingChanged(_ scrubbing: Bool) {
        isScrubbing = scrubbing
        autoHide?.cancel()
        guard !scrubbing else { return }
        autoHide = Task {
            try? await Task.sleep(for: .seconds(2.5))
            guard !Task.isCancelled, !quickIndex else { return }
            withAnimation(chromeAnimation) { showsChrome = false }
        }
    }

    private func apply(_ request: Router.PageRequest) {
        guard request.id != handledRequestID else { return }
        handledRequestID = request.id
        let target = min(max(request.page, 1), settings.riwayah.pageCount)
        page = target
        if let ayah = request.highlight { flashHighlight(ayah, page: target) }
    }

    private func highlight(on page: Int) -> AyahRef? {
        if let selection, selection.page == page { return selection.ayah }
        if let flash, flash.page == page { return flash.ayah }
        if player.riwayah == settings.riwayah, let ayah = player.highlightAyah { return ayah }
        return nil
    }

    private func select(_ ayah: AyahRef, page: Int) {
        lastLongPress = .now
        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
        selection = AyahSelection(page: page, ayah: ayah)
    }

    private func flashHighlight(_ ayah: AyahRef, page: Int) {
        let flash = AyahSelection(page: page, ayah: ayah)
        withAnimation { self.flash = flash }
        Task {
            try? await Task.sleep(for: .seconds(1.8))
            withAnimation(.easeOut(duration: 0.4)) {
                if self.flash == flash { self.flash = nil }
            }
        }
    }
}

struct AyahSelection: Identifiable, Hashable {
    let page: Int
    let ayah: AyahRef
    var id: String { "\(page)-\(ayah.surah):\(ayah.ayah)" }
}

/// Top chrome: surah name (Arabic) and juz of the current page.
private struct ReaderTopBar: View {
    let page: Int
    let riwayah: Riwayah
    let onAutoScroll: () -> Void
    let onSurahTap: () -> Void
    @Environment(\.pageStyle) private var pageStyle
    @Environment(Router.self) private var router
    @State private var player = RecitationPlayer.shared
    @Environment(\.locale) private var locale

    private var playing: Bool { player.isPlaying && player.riwayah == riwayah }

    /// Pause, resume, or start reciting from the first ayah of this page.
    private func playOrPause(store: MushafStore?) {
        if player.isActive && player.riwayah == riwayah {
            player.togglePlayPause()
        } else if let store, let ayah = Recitation.firstAyah(onPage: page, store: store) {
            Recitation.play(from: ayah, riwayah: riwayah)
        }
    }

    var body: some View {
        let store = Mushaf.store(for: riwayah)
        let surah = store?.surah(forPage: page)
        HStack {
            // Juz (and the English name in the English UI) at the start, the surah name in the
            // mushaf's calligraphy in the middle, actions at the end.
            VStack(alignment: .leading, spacing: 0) {
                if let surah, !locale.isArabicUI {
                    Text(verbatim: surah.nameSimple).font(.subheadline.weight(.semibold)).lineLimit(1)
                }
                // Same line as on Android: "Page 23 · Juz 2".
                (Text("Page \(page)") + (store?.juz(forPage: page).map { Text(verbatim: " · ") + Text("Juz \($0)") } ?? Text(verbatim: "")))
                    .font(.caption).foregroundStyle(.secondary).lineLimit(1).minimumScaleFactor(0.8)
            }
            .frame(minWidth: 64, alignment: .leading)
            Group {
                if let surah {
                    // Tap the name for the quick surah index.
                    Button(action: onSurahTap) {
                        SurahCalligraphy(surah: surah.number, name: surah.nameArabic, size: 36)
                    }
                    .buttonStyle(.plain)
                } else {
                    Text(riwayah.localizedName).font(.headline)
                }
            }
            .frame(maxWidth: .infinity)
            Button { playOrPause(store: store) } label: {
                Image(systemName: playing ? "pause.fill" : "play.fill").font(.body.weight(.medium))
                    .contentTransition(.symbolEffect(.replace))
            }
            .padding(.leading, 8)
            .accessibilityLabel(Text(playing ? "Pause" : "Play"))
            Button(action: onAutoScroll) {
                Image(systemName: "chevron.up.2").font(.body.weight(.medium))
            }
            .padding(.leading, 8)
            .accessibilityLabel(Text("Auto-scroll"))
            Button { router.showsSearch = true } label: {
                Image(systemName: "magnifyingglass").font(.body.weight(.medium))
            }
            .padding(.leading, 8)
            .accessibilityLabel(Text("Search"))
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 10)
        .background(.regularMaterial, in: Capsule())
        .frame(maxWidth: 640)
        .padding(.horizontal, 16)
        .padding(.top, 4)
        .padding(.bottom, 8)
        .frame(maxWidth: .infinity)
        // Paper behind the bar: no slices of the first lines through, above or under it.
        .background {
            LinearGradient(stops: [.init(color: pageStyle.background, location: 0), .init(color: pageStyle.background, location: 0.92),
                                   .init(color: pageStyle.background.opacity(0), location: 1)], startPoint: .top, endPoint: .bottom)
                .ignoresSafeArea(edges: .top)
        }
    }
}


#Preview {
    ReaderView()
        .environment(AppSettings())
        .environment(Router())
        .modelContainer(for: Bookmark.self, inMemory: true)
}

/// Portrait: the page fills the space. Landscape: the page is laid out at the full width with
/// its normal proportions (about 1 : 1.62) and scrolls vertically; pages still swipe sideways.
private struct LandscapeFit<Content: View>: View {
    @ViewBuilder let content: Content

    var body: some View {
        GeometryReader { geo in
            if geo.size.width > geo.size.height {
                let side = max(geo.safeAreaInsets.leading, geo.safeAreaInsets.trailing, 16)
                let width = geo.size.width - 2 * side
                ScrollView(.vertical, showsIndicators: false) {
                    content
                        .frame(width: width, height: width * 1.62)
                        .frame(maxWidth: .infinity)
                }
            } else {
                content
            }
        }
    }
}
