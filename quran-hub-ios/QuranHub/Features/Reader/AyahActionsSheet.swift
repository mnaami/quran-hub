import SwiftData
import SwiftUI
import UIKit

/// Bottom sheet for a long-pressed ayah: copy, share, bookmark.
struct AyahActionsSheet: View {
    let selection: AyahSelection
    let riwayah: Riwayah

    @Environment(\.modelContext) private var modelContext
    @State private var isBookmarked = false
    @State private var copied = false
    @Environment(\.dismiss) private var dismiss

    private var store: MushafStore? { Mushaf.store(for: riwayah) }
    private var ayah: AyahRef { selection.ayah }
    @Environment(\.locale) private var locale
    private var text: String { AyahText.copyText(words: store?.ayahWords(ayah) ?? [], ayah: ayah, locale: locale) }

    var body: some View {
        VStack(spacing: 16) {
            VStack(spacing: 4) {
                Text(verbatim: "سورة \(store?.surahName(ayah.surah) ?? "")")
                    .font(.title3.weight(.semibold))
                Text("Ayah \(ayah.ayah)")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            .padding(.top, 20)

            Text(verbatim: store?.ayahWords(ayah).joined(separator: " ") ?? "")
                .font(.title3)
                .multilineTextAlignment(.center)
                .lineLimit(3)
                .environment(\.layoutDirection, .rightToLeft)
                .padding(.horizontal)

            HStack(spacing: 12) {
                ActionButton(title: "Play from here", systemImage: "play.fill") {
                    Recitation.play(from: ayah, riwayah: riwayah)
                    dismiss()
                }
                .disabled(Recitation.reciter(for: riwayah) == nil)
                ActionButton(title: copied ? "Copied" : "Copy",
                             systemImage: copied ? "checkmark" : "doc.on.doc") {
                    UIPasteboard.general.string = text
                    UINotificationFeedbackGenerator().notificationOccurred(.success)
                    withAnimation { copied = true }
                }
                ShareLink(item: text) {
                    ActionLabel(title: "Share", systemImage: "square.and.arrow.up")
                }
                .buttonStyle(.plain)
                ActionButton(title: isBookmarked ? "Remove bookmark" : "Bookmark",
                             systemImage: isBookmarked ? "bookmark.fill" : "bookmark") {
                    let bookmarks = BookmarkStore(context: modelContext)
                    if let result = try? bookmarks.toggle(ayah, page: selection.page, riwayah: riwayah) {
                        UIImpactFeedbackGenerator(style: .light).impactOccurred()
                        withAnimation { isBookmarked = result }
                    }
                }
            }
            .padding(.horizontal)
            Spacer(minLength: 0)
        }
        .onAppear {
            isBookmarked = BookmarkStore(context: modelContext).isBookmarked(ayah, riwayah: riwayah)
        }
    }
}

private struct ActionButton: View {
    let title: LocalizedStringKey
    let systemImage: String
    let action: () -> Void

    var body: some View {
        Button(action: action) { ActionLabel(title: title, systemImage: systemImage) }
            .buttonStyle(.plain)
    }
}

private struct ActionLabel: View {
    let title: LocalizedStringKey
    let systemImage: String

    var body: some View {
        VStack(spacing: 6) {
            Image(systemName: systemImage).font(.title3)
            Text(title).font(.footnote).lineLimit(1).minimumScaleFactor(0.8)
        }
        .frame(maxWidth: .infinity, minHeight: 64)
        .background(.quaternary.opacity(0.6), in: RoundedRectangle(cornerRadius: 14))
        .contentShape(RoundedRectangle(cornerRadius: 14))
    }
}
