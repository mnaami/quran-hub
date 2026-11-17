import SwiftUI

/// One mushaf page. Placeholder until the page layout DB and fonts / images
/// are delivered by resource packs.
///
/// Planned implementation:
/// - `.text`: read lines and word glyph codes for `pageNumber` from the layout DB
///   and draw them with the page's QPC-style font, one line per row, justified.
/// - `.image`: draw the page image and overlay ayah / word boxes from the
///   coordinates DB for highlighting and long-press.
struct MushafPageView: View {
    let pageNumber: Int
    let riwayah: Riwayah
    let mode: MushafMode

    var body: some View {
        VStack(spacing: 12) {
            Spacer()
            Image(systemName: mode == .text ? "textformat" : "photo")
                .font(.system(size: 40, weight: .light))
                .foregroundStyle(.secondary)
            Text(riwayah.localizedName)
                .font(.title2.weight(.semibold))
            Text(mode.localizedName)
                .foregroundStyle(.secondary)
            Spacer()
            Text(pageNumber, format: .number)
                .font(.footnote.monospacedDigit())
                .foregroundStyle(.secondary)
                .padding(.bottom, 24)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        // Page content itself is laid out in its natural direction.
        .environment(\.layoutDirection, .leftToRight)
        .accessibilityElement(children: .combine)
        .accessibilityLabel(Text("Page \(pageNumber)"))
    }
}

#Preview {
    MushafPageView(pageNumber: 1, riwayah: .hafs, mode: .text)
}
