import SwiftUI

/// Top-level navigation. The reader is the home screen; everything else is one tap away.
struct RootView: View {
    @State private var router = Router()
    @Environment(AppSettings.self) private var settings
    @Environment(PackManager.self) private var packs
    @State private var showsWelcome = false

    var body: some View {
        @Bindable var router = router

        TabView(selection: $router.tab) {
            ReaderView()
                .tabItem { TabIcon(title: "Read", systemImage: "book") }
                .tag(Router.Tab.read)

            SurahIndexView()
                .tabItem { TabIcon(title: "Index", systemImage: "list.bullet") }
                .tag(Router.Tab.index)

            BookmarksView()
                .tabItem { TabIcon(title: "Bookmarks", systemImage: "bookmark") }
                .tag(Router.Tab.bookmarks)

            SettingsView()
                .tabItem { TabIcon(title: "Settings", systemImage: "gearshape") }
                .tag(Router.Tab.settings)
        }
        .environment(router)
        // App appearance; in the reader the bars take the page's light or dark look, so they
        // (and the status bar) stay readable on Night and Black pages.
        .preferredColorScheme(router.tab == .read ? settings.readerColorScheme : settings.theme.colorScheme)
        .sheet(isPresented: $router.showsSearch) {
            SearchView(initialQuery: UserDefaults.standard.string(forKey: "debug.search") ?? "")
                .environment(router) // sheets sit outside the TabView's .environment(router)
        }
        .sheet(isPresented: $showsWelcome) {
            WelcomeDownloadView()
                .presentationDetents([.large])
        }
        .task {
            // First launch, nothing downloaded yet: offer the riwayah download.
            if !settings.didShowWelcome && packs.storage.installed.isEmpty
                && !UserDefaults.standard.bool(forKey: "debug.skipWelcome") {
                showsWelcome = true
            }
        }
        #if DEBUG
        .task { applyDebugLaunchArguments() }
        #endif
    }

    #if DEBUG
    /// Screenshot / UI-check hooks, e.g. `-debug.tab index`, `-debug.openSurah 18`, `-debug.progressStyle B`.
    private func applyDebugLaunchArguments() {
        let defaults = UserDefaults.standard
        if let letter = defaults.string(forKey: "debug.progressStyle"),
           let style = PageProgressStyle(letter: letter) {
            settings.progressStyle = style
        }
        switch defaults.string(forKey: "debug.tab") {
        case "index": router.tab = .index
        case "settings": router.tab = .settings
        case "bookmarks": router.tab = .bookmarks
        case "search": router.showsSearch = true
        default: break
        }
        // -debug.reciter yassin_warsh picks the reciter (of its riwayah).
        if let reciter = Reciters.reciter(id: defaults.string(forKey: "debug.reciter")) { Recitation.setReciter(reciter) }
        // -debug.play 2:255 starts recitation there.
        if let parts = defaults.string(forKey: "debug.play")?.split(separator: ":").compactMap({ Int($0) }), parts.count == 2 {
            let ayah = AyahRef(surah: parts[0], ayah: parts[1])
            if let page = Mushaf.store(for: settings.riwayah)?.page(of: ayah) { router.open(page: page) }
            Recitation.play(from: ayah, riwayah: settings.riwayah)
            // -debug.repeatPage YES loops the page of that ayah.
            if defaults.bool(forKey: "debug.repeatPage"), let store = Mushaf.store(for: settings.riwayah),
               let page = store.page(of: ayah) {
                RecitationPlayer.shared.options.range = Recitation.pageRange(page, store: store)
                RecitationPlayer.shared.options.rangeTimes = RepeatOptions.forever
                RecitationPlayer.shared.options.rangeIsPage = true
            }
        }
        let surah = defaults.integer(forKey: "debug.openSurah")
        if surah > 0, let page = Mushaf.store(for: settings.riwayah)?.surahs.first(where: { $0.number == surah })?.startPage {
            router.open(page: page)
        }
    }
    #endif
}

#Preview {
    RootView()
        .environment(AppSettings())
        .modelContainer(for: Bookmark.self, inMemory: true)
}

/// Icon-only tab: no visible title, the title stays as the VoiceOver label.
/// Tab bars use the .fill symbol variant for the selected tab.
private struct TabIcon: View {
    let title: LocalizedStringKey
    let systemImage: String

    var body: some View {
        Image(systemName: systemImage)
            .accessibilityLabel(Text(title))
    }
}
