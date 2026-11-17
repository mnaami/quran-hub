import Foundation

/// How app-drawn numbers are written (Settings › Numbers). The mushaf glyphs,
/// ayah-end markers included, come from the fonts and are not affected.
enum DigitStyle: String, CaseIterable, Identifiable, Codable {
    /// Arabic-Indic (٠١٢) when the UI is Arabic, Western (012) otherwise.
    case automatic
    /// Always ٠١٢٣٤٥٦٧٨٩.
    case arabicIndic
    /// Always 0123456789.
    case western

    var id: String { rawValue }

    var localizedName: LocalizedStringResource {
        switch self {
        case .automatic: return "Automatic"
        case .arabicIndic: return "Arabic-Indic (١٢٣)"
        case .western: return "Western (123)"
        }
    }

    /// Unicode numbering system to use for a UI in `language` ("ar", "en", ...).
    func numberingSystem(uiLanguage language: String) -> String {
        switch self {
        case .arabicIndic: return "arab"
        case .western: return "latn"
        case .automatic: return language.hasPrefix("ar") ? "arab" : "latn"
        }
    }

    /// `base` with its numbering system set for this style. Put it in the SwiftUI
    /// environment so `Text("Page \(n)")` and `.number` formats follow it.
    func locale(base: Locale, uiLanguage: String) -> Locale {
        var components = Locale.Components(locale: base)
        components.numberingSystem = Locale.NumberingSystem(numberingSystem(uiLanguage: uiLanguage))
        return Locale(components: components)
    }

    /// The app's UI language (follows the per-app language setting).
    static var uiLanguage: String { Bundle.main.preferredLocalizations.first ?? "en" }
}

/// Number formatting and parsing shared by every screen.
enum Digits {
    private static let arabicIndic = Array("٠١٢٣٤٥٦٧٨٩")
    private static let extendedArabicIndic = Array("۰۱۲۳۴۵۶۷۸۹")

    /// `number` in the digits of `locale`'s numbering system, without grouping.
    static func format(_ number: Int, locale: Locale) -> String {
        let western = String(number)
        guard locale.numberingSystem.identifier == "arab" else { return western }
        return String(western.map { c in c.wholeNumberValue.map { arabicIndic[$0] } ?? c })
    }

    /// Text with Arabic-Indic and Persian digits turned into Western digits,
    /// so "١٨" and "۱۸" parse like "18".
    static func westernized(_ text: String) -> String {
        String(text.map { c in
            if let i = arabicIndic.firstIndex(of: c) { return Character(String(i)) }
            if let i = extendedArabicIndic.firstIndex(of: c) { return Character(String(i)) }
            return c
        })
    }

    /// An integer typed in any digit style.
    static func parse(_ text: String) -> Int? {
        Int(westernized(text).trimmingCharacters(in: .whitespaces))
    }
}
