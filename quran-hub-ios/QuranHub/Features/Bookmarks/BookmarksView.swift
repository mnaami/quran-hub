import SwiftData
import SwiftUI

/// Bookmarked ayat, newest first. Tap opens the reader at the ayah; swipe deletes.
struct BookmarksView: View {
    @Environment(AppSettings.self) private var settings
    @Environment(Router.self) private var router
    @Environment(\.modelContext) private var modelContext
    @Query(sort: \Bookmark.createdAt, order: .reverse) private var bookmarks: [Bookmark]

    var body: some View {
        NavigationStack {
            Group {
                if bookmarks.isEmpty {
                    ContentUnavailableView(
                        "No bookmarks yet",
                        systemImage: "bookmark",
                        description: Text("Long-press an ayah in the reader to bookmark it."))
                } else {
                    List {
                        ForEach(bookmarks) { bookmark in
                            Button { open(bookmark) } label: { BookmarkRow(bookmark: bookmark) }
                        }
                        .onDelete(perform: delete)
                    }
                    .listStyle(.plain)
                }
            }
            .navigationTitle("Bookmarks")
        }
    }

    private func open(_ bookmark: Bookmark) {
        if let riwayah = Riwayah(rawValue: bookmark.riwayah), riwayah != settings.riwayah {
            settings.riwayah = riwayah
        }
        router.open(page: bookmark.page, highlight: bookmark.ayahRef)
    }

    private func delete(_ offsets: IndexSet) {
        for index in offsets { modelContext.delete(bookmarks[index]) }
        try? modelContext.save()
    }
}

private struct BookmarkRow: View {
    @Environment(\.locale) private var locale
    let bookmark: Bookmark

    var body: some View {
        let store = Riwayah(rawValue: bookmark.riwayah).flatMap(Mushaf.store(for:))
        let surah = store?.surahs.first { $0.number == bookmark.surah }
        HStack(spacing: 12) {
            BookmarkRibbon()
                .fill(Color.accentColor)
                .frame(width: 12, height: 18)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: "\(surah?.displayName(locale) ?? "") \(Digits.format(bookmark.surah, locale: locale)):\(Digits.format(bookmark.ayah, locale: locale))")
                    .font(.body.weight(.semibold))
                    .foregroundStyle(.primary)
                Text(bookmark.createdAt, format: .relative(presentation: .named))
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            Spacer(minLength: 8)
            VStack(alignment: .trailing, spacing: 2) {
                if !locale.isArabicUI {
                    Text(verbatim: surah?.nameArabic ?? "")
                        .font(.title3)
                        .foregroundStyle(.primary)
                }
                Text("Page \(bookmark.page)")
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(.secondary)
            }
        }
        .padding(.vertical, 2)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}

#Preview {
    BookmarksView()
        .environment(AppSettings())
        .environment(Router())
        .modelContainer(for: Bookmark.self, inMemory: true)
}
