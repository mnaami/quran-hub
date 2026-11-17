import SwiftData
import SwiftUI

@main
struct QuranHubApp: App {
    @State private var settings = AppSettings()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(settings)
                .preferredColorScheme(settings.theme.colorScheme)
        }
        .modelContainer(for: Bookmark.self)
    }
}
