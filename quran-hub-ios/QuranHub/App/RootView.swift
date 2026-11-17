import SwiftUI

/// Top-level navigation. The reader is the home screen; everything else is one tap away.
struct RootView: View {
    @State private var router = Router()

    var body: some View {
        @Bindable var router = router

        TabView(selection: $router.tab) {
            ReaderView()
                .tabItem { Label("Read", systemImage: "book") }
                .tag(Router.Tab.read)

            SurahIndexView()
                .tabItem { Label("Index", systemImage: "list.bullet") }
                .tag(Router.Tab.index)

            BookmarksView()
                .tabItem { Label("Bookmarks", systemImage: "bookmark") }
                .tag(Router.Tab.bookmarks)

            SettingsView()
                .tabItem { Label("Settings", systemImage: "gearshape") }
                .tag(Router.Tab.settings)
        }
        .environment(router)
        #if DEBUG
        .task { applyDebugLaunchArguments() }
        #endif
    }

    #if DEBUG
    /// Screenshot / UI-check hooks, e.g. `-debug.tab index` or `-debug.openSurah 18`.
    private func applyDebugLaunchArguments() {
        let defaults = UserDefaults.standard
        switch defaults.string(forKey: "debug.tab") {
        case "index": router.tab = .index
        case "settings": router.tab = .settings
        case "bookmarks": router.tab = .bookmarks
        default: break
        }
        let surah = defaults.integer(forKey: "debug.openSurah")
        if surah > 0, let page = LayoutStore.hafsDevPack?.surahs.first(where: { $0.number == surah })?.startPage {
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
