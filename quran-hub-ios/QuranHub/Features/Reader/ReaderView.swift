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

    var body: some View {
        let riwayah = settings.riwayah

        TabView(selection: $page) {
            ForEach(1...riwayah.pageCount, id: \.self) { number in
                MushafPageView(pageNumber: number, riwayah: riwayah, mode: settings.mode,
                               highlight: highlight(on: number),
                               onLongPressAyah: { ayah in select(ayah, page: number) })
                    .tag(number)
            }
        }
        .tabViewStyle(.page(indexDisplayMode: .never))
        // A mushaf always pages right to left.
        .environment(\.layoutDirection, .rightToLeft)
        .background(PaperBackground(theme: settings.theme))
        .ignoresSafeArea(edges: .top)
        .contentShape(Rectangle())
        .onTapGesture {
            guard Date.now.timeIntervalSince(lastLongPress) > 2 else { return }
            withAnimation(.easeInOut(duration: 0.2)) { showsChrome.toggle() }
        }
        .overlay(alignment: .top) {
            if showsChrome {
                ReaderTopBar(page: page, riwayah: riwayah)
                    .transition(.move(edge: .top).combined(with: .opacity))
            }
        }
        .overlay(alignment: .bottom) {
            if showsChrome {
                PageProgressBar(style: settings.progressStyle, page: $page,
                                pageCount: riwayah.pageCount,
                                onScrubbing: scrubbingChanged,
                                previewPage: debugScrubPreview)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .sheet(item: $selection) { selection in
            AyahActionsSheet(selection: selection, riwayah: riwayah)
                .presentationDetents([.height(300), .medium])
                .presentationDragIndicator(.visible)
        }
        .task(id: riwayah) {
            page = settings.currentPage(for: riwayah)
            if let request = router.pageRequest { apply(request) }
            #if DEBUG
            // Screenshot hooks: -debug.showChrome 1, -debug.scrubPreview <page>.
            if UserDefaults.standard.bool(forKey: "debug.showChrome") { showsChrome = true }
            let preview = UserDefaults.standard.integer(forKey: "debug.scrubPreview")
            if preview > 0 { debugScrubPreview = preview }
            #endif
        }
        .onChange(of: page) { _, newValue in
            settings.lastPage[riwayah] = newValue
        }
        .onChange(of: router.pageRequest) { _, request in
            if let request { apply(request) }
        }
        .toolbar(showsChrome ? .visible : .hidden, for: .tabBar)
        .statusBarHidden(!showsChrome)
    }

    /// Keep the chrome open while scrubbing; close it 2.5 s after release.
    private func scrubbingChanged(_ scrubbing: Bool) {
        autoHide?.cancel()
        guard !scrubbing else { return }
        autoHide = Task {
            try? await Task.sleep(for: .seconds(2.5))
            guard !Task.isCancelled else { return }
            withAnimation(.easeInOut(duration: 0.25)) { showsChrome = false }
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

    var body: some View {
        let store = riwayah == .hafs ? LayoutStore.hafsDevPack : nil
        HStack {
            if let surah = store?.surah(forPage: page) {
                Text(verbatim: surah.nameArabic)
                    .font(.headline)
                    .environment(\.layoutDirection, .rightToLeft)
            } else {
                Text(riwayah.localizedName).font(.headline)
            }
            Spacer()
            if let juz = store?.juz(forPage: page) {
                Text("Juz \(juz)")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 10)
        .background(.regularMaterial, in: Capsule())
        .padding(.horizontal, 16)
        .padding(.top, 4)
    }
}

struct PaperBackground: View {
    let theme: AppSettings.Theme
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        switch theme {
        case .sepia:
            Color(red: 0.98, green: 0.95, blue: 0.88).ignoresSafeArea()
        default:
            (colorScheme == .dark ? Color.black : Color(red: 1.0, green: 0.996, blue: 0.98))
                .ignoresSafeArea()
        }
    }
}

#Preview {
    ReaderView()
        .environment(AppSettings())
        .environment(Router())
        .modelContainer(for: Bookmark.self, inMemory: true)
}
