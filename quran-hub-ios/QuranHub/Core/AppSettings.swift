import SwiftUI
import Observation

/// User preferences, persisted in UserDefaults.
@Observable
final class AppSettings {
    /// App appearance: drives the chrome, sheets and lists.
    enum Theme: String, CaseIterable, Identifiable {
        case system, light, dark
        var id: String { rawValue }

        var colorScheme: ColorScheme? {
            switch self {
            case .system: return nil
            case .light: return .light
            case .dark: return .dark
            }
        }

        var localizedName: LocalizedStringResource {
            switch self {
            case .system: return "System"
            case .light: return "Light"
            case .dark: return "Dark"
            }
        }
    }

    private let defaults: UserDefaults

    var riwayah: Riwayah { didSet { defaults.set(riwayah.rawValue, forKey: Keys.riwayah) } }
    var mode: MushafMode { didSet { defaults.set(mode.rawValue, forKey: Keys.mode) } }
    var theme: Theme { didSet { defaults.set(theme.rawValue, forKey: Keys.theme) } }
    /// Mushaf page colours.
    var pageTheme: PageTheme { didSet { defaults.set(pageTheme.rawValue, forKey: Keys.pageTheme) } }

    /// Colour scheme in the reader: the app's for Automatic pages, else the page's own.
    var readerColorScheme: ColorScheme? {
        pageTheme == .automatic ? theme.colorScheme : (pageTheme.style.isDark ? .dark : .light)
    }
    /// The first-launch download prompt was shown (answered or postponed).
    var didShowWelcome: Bool { didSet { defaults.set(didShowWelcome, forKey: Keys.didShowWelcome) } }
    var digitStyle: DigitStyle { didSet { defaults.set(digitStyle.rawValue, forKey: Keys.digitStyle) } }
    var progressStyle: PageProgressStyle {
        didSet { defaults.set(progressStyle.rawValue, forKey: Keys.progressStyle) }
    }
    /// Keep the app in portrait (default off).
    var lockPortrait: Bool {
        didSet {
            defaults.set(lockPortrait, forKey: Keys.lockPortrait)
            MainActor.assumeIsolated { OrientationLock.apply(lockPortrait) }
        }
    }
    /// Keep the screen on while the reader is shown (default on).
    var keepScreenOn: Bool { didSet { defaults.set(keepScreenOn, forKey: Keys.keepScreenOn) } }
    /// Turning the page while reciting restarts from the new page (default on).
    var audioFollowsSwipes: Bool { didSet { defaults.set(audioFollowsSwipes, forKey: Keys.audioFollowsSwipes) } }
    /// Settings › Appearance › Surah headers.
    var surahBand: SurahBandStyle { didSet { defaults.set(surahBand.rawValue, forKey: Keys.surahBand) } }
    /// Settings › Reading › Ayah long-press: Card (default), Study or Lift.
    var ayahSheetStyle: AyahSheetStyle { didSet { defaults.set(ayahSheetStyle.rawValue, forKey: Keys.ayahSheetStyle) } }
    /// Pages turn up and down (swipe up for the next page) instead of sideways.
    var verticalPages: Bool { didSet { defaults.set(verticalPages, forKey: Keys.verticalPages) } }
    /// Auto-scroll reading speed, mushaf lines a minute.
    var autoScrollSpeed: Int { didSet { defaults.set(autoScrollSpeed, forKey: Keys.autoScrollSpeed) } }
    /// Last page read, per riwayah.
    var lastPage: [Riwayah: Int] { didSet { saveLastPage() } }

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        riwayah = Riwayah(rawValue: defaults.string(forKey: Keys.riwayah) ?? "") ?? .hafs
        mode = MushafMode(rawValue: defaults.string(forKey: Keys.mode) ?? "") ?? .text
        // Before page themes, "sepia" was an app theme: keep it as a light app with sepia pages.
        let storedTheme = defaults.string(forKey: Keys.theme) ?? ""
        theme = storedTheme == "sepia" ? .light : Theme(rawValue: storedTheme) ?? .system
        pageTheme = PageTheme(rawValue: defaults.string(forKey: Keys.pageTheme) ?? "")
            ?? (storedTheme == "sepia" ? .sepia : .automatic)
        didShowWelcome = defaults.bool(forKey: Keys.didShowWelcome)
        digitStyle = DigitStyle(rawValue: defaults.string(forKey: Keys.digitStyle) ?? "") ?? .automatic
        progressStyle = PageProgressStyle(rawValue: defaults.string(forKey: Keys.progressStyle) ?? "") ?? .books
        keepScreenOn = defaults.object(forKey: Keys.keepScreenOn) as? Bool ?? true
        lockPortrait = defaults.bool(forKey: Keys.lockPortrait)
        OrientationLock.isLocked = defaults.bool(forKey: Keys.lockPortrait)
        audioFollowsSwipes = defaults.object(forKey: Keys.audioFollowsSwipes) as? Bool ?? true
        verticalPages = defaults.bool(forKey: Keys.verticalPages)
        ayahSheetStyle = AyahSheetStyle(rawValue: defaults.string(forKey: Keys.ayahSheetStyle) ?? "") ?? .card
        surahBand = SurahBandStyle(rawValue: defaults.string(forKey: Keys.surahBand) ?? "") ?? .stars
        autoScrollSpeed = min(max(defaults.object(forKey: Keys.autoScrollSpeed) as? Int ?? AutoScroll.defaultSpeed,
                                  AutoScroll.minSpeed), AutoScroll.maxSpeed)
        let stored = defaults.dictionary(forKey: Keys.lastPage) as? [String: Int] ?? [:]
        lastPage = Dictionary(uniqueKeysWithValues: stored.compactMap { key, value in
            Riwayah(rawValue: key).map { ($0, value) }
        })
    }

    func currentPage(for riwayah: Riwayah) -> Int {
        min(max(lastPage[riwayah] ?? 1, 1), riwayah.pageCount)
    }

    private func saveLastPage() {
        let dict = Dictionary(uniqueKeysWithValues: lastPage.map { ($0.key.rawValue, $0.value) })
        defaults.set(dict, forKey: Keys.lastPage)
    }

    private enum Keys {
        static let riwayah = "settings.riwayah"
        static let mode = "settings.mode"
        static let theme = "settings.theme"
        static let pageTheme = "settings.pageTheme"
        static let progressStyle = "settings.progressStyle"
        static let digitStyle = "settings.digitStyle"
        static let didShowWelcome = "packs.didShowWelcome"
        static let lastPage = "reading.lastPage"
        static let audioFollowsSwipes = "audio.followsSwipes"
        static let keepScreenOn = "reading.keepScreenOn"
        static let lockPortrait = "reading.lockPortrait"
        static let autoScrollSpeed = "reading.autoScrollSpeed"
        static let verticalPages = "reading.verticalPages"
        static let ayahSheetStyle = "reading.ayahSheet"
        static let surahBand = "settings.surahBand"
    }
}
