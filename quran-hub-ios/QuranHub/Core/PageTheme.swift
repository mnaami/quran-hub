import SwiftUI
import UIKit

/// Colours of the mushaf page (Settings › Appearance › Page). Automatic follows the
/// app appearance: Sepia in light mode, Night in dark mode.
enum PageTheme: String, CaseIterable, Identifiable {
    case automatic, white, sepia, night, black
    var id: String { rawValue }

    var localizedName: LocalizedStringResource {
        switch self {
        case .automatic: return "Automatic"
        case .white: return "White"
        case .sepia: return "Sepia"
        case .night: return "Night"
        case .black: return "Black"
        }
    }

    /// The theme actually drawn for `scheme`.
    func resolved(_ scheme: ColorScheme) -> PageTheme {
        self == .automatic ? (scheme == .dark ? .night : .sepia) : self
    }

    var style: PageStyle { PageStyle.of(self) }
}

/// Resolved page colours: everything the mushaf draws takes its colour from here.
struct PageStyle: Equatable {
    let background: Color
    /// Glyphs, basmalah, surah names.
    let ink: UIColor
    /// Page number, header frame lines.
    let secondary: Color
    /// Selected / playing / flashed ayah.
    let highlight: Color
    /// Surah header fill.
    let ornament: Color
    /// The page is dark (for chrome contrast).
    let isDark: Bool

    var inkColor: Color { Color(uiColor: ink) }

    /// Extra outline drawn around the mushaf glyphs, as a fraction of the font size.
    /// The QPC fonts are drawn thin; a light outline gives them the weight of a printed
    /// mushaf. Dark pages use less, since light-on-dark text already looks heavier.
    var glyphStroke: CGFloat { isDark ? 0.018 : 0.035 }

    /// Surah header band: frame lines (green) and the small star rosettes (rose).
    var headerFrame: Color { isDark ? Color(red: 0.435, green: 0.749, blue: 0.612) : Color(red: 0.118, green: 0.420, blue: 0.322) }
    var headerRose: Color { isDark ? Color(red: 0.851, green: 0.565, blue: 0.620).opacity(0.75) : Color(red: 0.769, green: 0.431, blue: 0.502) }

    /// Soft fill inside the ayah-number markers, so ayah ends stand out like a printed mushaf.
    var markerFill: CGColor { UIColor(highlight).withAlphaComponent(isDark ? 0.30 : 0.32).cgColor }

    static func of(_ theme: PageTheme) -> PageStyle {
        let green = Color(red: 0.13, green: 0.47, blue: 0.36)
        switch theme {
        case .white, .automatic:
            return PageStyle(background: .white, ink: UIColor(white: 0.02, alpha: 1),
                             secondary: Color(white: 0.42), highlight: green.opacity(0.18),
                             ornament: green.opacity(0.06), isDark: false)
        case .sepia:
            return PageStyle(background: Color(red: 1.0, green: 0.973, blue: 0.922),
                             ink: UIColor(red: 0.04, green: 0.03, blue: 0.02, alpha: 1),
                             secondary: Color(red: 0.48, green: 0.40, blue: 0.31),
                             highlight: Color(red: 0.75, green: 0.58, blue: 0.25).opacity(0.25),
                             ornament: Color(red: 0.75, green: 0.58, blue: 0.25).opacity(0.10), isDark: false)
        case .night:
            return PageStyle(background: Color(red: 0.12, green: 0.12, blue: 0.13),
                             ink: UIColor(red: 0.90, green: 0.88, blue: 0.84, alpha: 1),
                             secondary: Color(white: 0.60), highlight: Color(red: 0.36, green: 0.72, blue: 0.58).opacity(0.28),
                             ornament: Color(white: 1).opacity(0.05), isDark: true)
        case .black:
            return PageStyle(background: .black,
                             ink: UIColor(red: 0.74, green: 0.72, blue: 0.68, alpha: 1),
                             secondary: Color(white: 0.48), highlight: Color(red: 0.36, green: 0.72, blue: 0.58).opacity(0.26),
                             ornament: Color(white: 1).opacity(0.04), isDark: true)
        }
    }
}

private struct PageStyleKey: EnvironmentKey {
    static let defaultValue = PageStyle.of(.white)
}

extension EnvironmentValues {
    var pageStyle: PageStyle {
        get { self[PageStyleKey.self] }
        set { self[PageStyleKey.self] = newValue }
    }
}
