import Foundation

/// A riwayah (transmission) of the Quran supported by the app.
enum Riwayah: String, CaseIterable, Identifiable, Codable {
    case hafs
    case warsh

    var id: String { rawValue }

    /// Pages in the bundled mushaf edition.
    /// Hafs: Madinah mushaf (604 pages).
    /// Warsh: placeholder until the Warsh edition and its layout data are chosen.
    var pageCount: Int {
        switch self {
        case .hafs: return 604
        case .warsh: return 604 // TODO: set from the chosen Warsh edition's layout DB
        }
    }

    var localizedName: LocalizedStringResource {
        switch self {
        case .hafs: return "Hafs"
        case .warsh: return "Warsh"
        }
    }
}

/// How the mushaf page is drawn.
enum MushafMode: String, CaseIterable, Identifiable, Codable {
    /// Per-page glyph fonts laid out from the page layout database.
    case text
    /// Scanned page images with ayah highlight overlays.
    case image

    var id: String { rawValue }

    var localizedName: LocalizedStringResource {
        switch self {
        case .text: return "Text"
        case .image: return "Image"
        }
    }
}

/// A stable address for an ayah, shared by both rendering modes.
struct AyahRef: Hashable, Codable, Comparable {
    let surah: Int
    let ayah: Int

    static func < (lhs: AyahRef, rhs: AyahRef) -> Bool {
        (lhs.surah, lhs.ayah) < (rhs.surah, rhs.ayah)
    }
}
