import SwiftData
import SwiftUI
import UIKit

@main
struct QuranHubApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @State private var settings = AppSettings()
    @State private var packs = PackManager.shared

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(settings)
                .environment(packs)
                // Numbers follow Settings › Numbers (the language stays the same).
                .environment(\.locale, settings.digitStyle.locale(base: .current, uiLanguage: DigitStyle.uiLanguage))
        }
        .modelContainer(for: Bookmark.self)
    }
}

/// Lets pack downloads finish while the app is in the background.
final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        // Reattach to recitation downloads that kept running while the app was closed.
        MainActor.assumeIsolated { _ = AudioDownloads.shared }
        return true
    }

    func application(_ application: UIApplication, supportedInterfaceOrientationsFor window: UIWindow?) -> UIInterfaceOrientationMask {
        OrientationLock.mask
    }

    func application(_ application: UIApplication, handleEventsForBackgroundURLSession identifier: String,
                     completionHandler: @escaping () -> Void) {
        MainActor.assumeIsolated {
            switch identifier {
            case PackManager.sessionIdentifier: PackManager.shared.backgroundCompletion = completionHandler
            case AudioDownloads.sessionIdentifier: AudioDownloads.shared.backgroundCompletion = completionHandler
            default: completionHandler()
            }
        }
    }
}
