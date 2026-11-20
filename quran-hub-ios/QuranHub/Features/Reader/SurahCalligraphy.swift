import SwiftUI

/// A surah's name in the mushaf's surah-header calligraphy (sura_names.ttf: "%03d" is a
/// ligature), as in the page-scrub bubble and the index. Falls back to `name` in the system font
/// until the core pack is installed. VoiceOver reads `name`.
struct SurahCalligraphy: View {
    let surah: Int
    let name: String
    var size: CGFloat = 32

    var body: some View {
        Group {
            if let font = PageFontLoader.surahNamesFont() {
                Text(verbatim: String(format: "%03d", surah))
                    .font(.custom(font, fixedSize: size))
                    .frame(height: size * 0.85)
            } else {
                Text(verbatim: name).font(.headline)
            }
        }
        .lineLimit(1)
        .fixedSize()
        .accessibilityLabel(Text(verbatim: name))
    }
}
