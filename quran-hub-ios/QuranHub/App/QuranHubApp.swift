import SwiftData
import SwiftUI

@main
struct QuranHubApp: App {
    @State private var settings = AppSettings()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(settings)
                // Numbers follow Settings › Numbers (the language stays the same).
                .environment(\.locale, settings.digitStyle.locale(base: .current, uiLanguage: DigitStyle.uiLanguage))
                .preferredColorScheme(settings.theme.colorScheme)
        }
        .modelContainer(for: Bookmark.self)
    }
}
