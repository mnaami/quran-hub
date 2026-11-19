import SwiftData
import SwiftUI
import UIKit

/// Bottom sheet for a long-pressed ayah: actions (play, copy, share, bookmark)
/// and its tafsir, which pulls the sheet up to a tall reading sheet.
struct AyahActionsSheet: View {
    let selection: AyahSelection
    let riwayah: Riwayah

    enum Tab: Hashable { case actions, tafsir }

    @State private var tab: Tab = .actions
    @State private var detent: PresentationDetent = .height(300)
    /// The ayah shown; the tafsir's next / previous buttons move it.
    @State private var ayah: AyahRef

    init(selection: AyahSelection, riwayah: Riwayah, initialTab: Tab = .actions) {
        self.selection = selection
        self.riwayah = riwayah
        _ayah = State(initialValue: selection.ayah)
        _tab = State(initialValue: initialTab)
        _detent = State(initialValue: initialTab == .tafsir ? .large : .height(300))
    }

    private var store: MushafStore? { Mushaf.store(for: riwayah) }
    /// Tafsir text is keyed by Hafs ayah numbers; Warsh numbering differs, so Warsh has none yet.
    private var offersTafsir: Bool { riwayah == .hafs }

    var body: some View {
        VStack(spacing: 14) {
            VStack(spacing: 4) {
                Text(verbatim: "سورة \(store?.surahName(ayah.surah) ?? "")")
                    .font(.title3.weight(.semibold))
                Text("Ayah \(ayah.ayah)")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .contentTransition(.numericText())
            }
            .padding(.top, 20)

            if offersTafsir {
                Picker("View", selection: $tab) {
                    Text("Actions").tag(Tab.actions)
                    Text("Tafsir").tag(Tab.tafsir)
                }
                .pickerStyle(.segmented)
                .padding(.horizontal)
            }

            switch tab {
            case .actions:
                AyahActionsPanel(selection: AyahSelection(page: selection.page, ayah: ayah), riwayah: riwayah)
            case .tafsir:
                TafsirPanel(ayah: $ayah, store: store)
            }
        }
        .presentationDetents([.height(300), .medium, .large], selection: $detent)
        .presentationDragIndicator(.visible)
        .presentationContentInteraction(.scrolls)
        .onChange(of: tab) { _, tab in
            withAnimation { detent = tab == .tafsir ? .large : .height(300) }
        }
    }
}

/// Play, copy, share, bookmark.
private struct AyahActionsPanel: View {
    let selection: AyahSelection
    let riwayah: Riwayah

    @Environment(\.modelContext) private var modelContext
    @Environment(\.dismiss) private var dismiss
    @Environment(\.locale) private var locale
    @State private var isBookmarked = false
    @State private var copied = false

    private var store: MushafStore? { Mushaf.store(for: riwayah) }
    private var ayah: AyahRef { selection.ayah }
    private var text: String { AyahText.copyText(words: store?.ayahWords(ayah) ?? [], ayah: ayah, locale: locale) }

    var body: some View {
        VStack(spacing: 16) {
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
        .onAppear { refreshBookmark() }
        .onChange(of: ayah) { _, _ in copied = false; refreshBookmark() }
    }

    private func refreshBookmark() {
        isBookmarked = BookmarkStore(context: modelContext).isBookmarked(ayah, riwayah: riwayah)
    }
}

/// The tafsir of the shown ayah: book chips, the text, previous / next ayah.
private struct TafsirPanel: View {
    @Binding var ayah: AyahRef
    let store: MushafStore?

    @AppStorage("tafsir.book") private var bookID = TafsirBook.all[0].id
    @Environment(\.locale) private var locale
    @State private var packs = PackManager.shared

    private var book: TafsirBook { TafsirBook.book(bookID) }

    var body: some View {
        VStack(spacing: 0) {
            BookChips(selected: $bookID)
                .padding(.bottom, 10)
            Divider()
            content
            Divider()
            navigation
        }
    }

    @ViewBuilder private var content: some View {
        // Re-read when a pack finishes installing.
        let _ = packs.revision
        if let entry = TafsirStore.shared.entry(book, ayah: ayah) {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 10) {
                    if entry.isGroup {
                        Text("Ayahs \(entry.firstAyah)–\(entry.lastAyah), explained together")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                    ForEach(Array(entry.paragraphs.enumerated()), id: \.offset) { _, paragraph in
                        Text(TafsirEntry.attributed(paragraph, quote: quoteStyle))
                            .font(.system(.body))
                            .lineSpacing(7)
                            .multilineTextAlignment(.leading)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .textSelection(.enabled)
                    }
                    Text(verbatim: "\(book.name) · \(book.author)")
                        .font(.caption)
                        .foregroundStyle(.tertiary)
                        .padding(.top, 6)
                }
                .environment(\.layoutDirection, .rightToLeft)
                .padding(.horizontal, 20)
                .padding(.vertical, 14)
            }
            .id("\(book.id)-\(entry.surah):\(entry.firstAyah)")
        } else {
            TafsirDownload(book: book)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }

    private var quoteStyle: AttributeContainer {
        var style = AttributeContainer()
        style.font = .system(.body, weight: .semibold)
        style.foregroundColor = .accentColor
        return style
    }

    private var navigation: some View {
        HStack {
            // Right-to-left reading: the previous ayah sits on the right.
            Button { step(+1) } label: { Label("Next ayah", systemImage: "chevron.left") }
                .disabled(next(+1) == nil)
            Spacer()
            Button { step(-1) } label: {
                Label("Previous ayah", systemImage: "chevron.right").labelStyle(TrailingIconLabel())
            }
            .disabled(next(-1) == nil)
        }
        .font(.subheadline.weight(.medium))
        .padding(.horizontal, 20)
        .padding(.vertical, 12)
        // The mushaf reads right to left in every UI language: next is always on the left.
        .environment(\.layoutDirection, .leftToRight)
    }

    /// The ayah before or after the current group, crossing into the next or previous surah.
    private func next(_ direction: Int) -> AyahRef? {
        let entry = TafsirStore.shared.entry(book, ayah: ayah)
        let first = entry?.firstAyah ?? ayah.ayah
        let last = entry?.lastAyah ?? ayah.ayah
        let count = { (surah: Int) in store?.surahs.first { $0.number == surah }?.versesCount ?? 0 }
        if direction > 0 {
            if last < count(ayah.surah) { return AyahRef(surah: ayah.surah, ayah: last + 1) }
            return ayah.surah < 114 ? AyahRef(surah: ayah.surah + 1, ayah: 1) : nil
        }
        if first > 1 { return AyahRef(surah: ayah.surah, ayah: first - 1) }
        guard ayah.surah > 1 else { return nil }
        let previous = ayah.surah - 1
        return AyahRef(surah: previous, ayah: max(count(previous), 1))
    }

    private func step(_ direction: Int) {
        guard let target = next(direction) else { return }
        UISelectionFeedbackGenerator().selectionChanged()
        withAnimation(.snappy) { ayah = target }
    }
}

private struct TrailingIconLabel: LabelStyle {
    func makeBody(configuration: Configuration) -> some View {
        HStack(spacing: 4) { configuration.title; configuration.icon }
    }
}

/// One chip per book, Arabic names, right to left.
private struct BookChips: View {
    @Binding var selected: String

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(TafsirBook.all) { book in
                    let isOn = book.id == selected
                    Button {
                        UISelectionFeedbackGenerator().selectionChanged()
                        selected = book.id
                    } label: {
                        Text(verbatim: book.name)
                            .font(.subheadline.weight(.medium))
                            .padding(.horizontal, 14)
                            .padding(.vertical, 7)
                            .foregroundStyle(isOn ? Color(.systemBackground) : .primary)
                            .background(isOn ? Color.primary : Color(.tertiarySystemFill), in: Capsule())
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal)
        }
        .environment(\.layoutDirection, .rightToLeft)
    }
}

/// Shown until the book's pack is installed.
private struct TafsirDownload: View {
    let book: TafsirBook
    @State private var packs = PackManager.shared

    var body: some View {
        VStack(spacing: 12) {
            Image(systemName: "book.closed")
                .font(.largeTitle)
                .foregroundStyle(.secondary)
            Text(verbatim: "\(book.name)")
                .font(.headline)
            Text(verbatim: book.author)
                .font(.footnote)
                .foregroundStyle(.secondary)
            switch packs.state(of: book.packID) {
            case .queued, .installing:
                ProgressView()
            case .downloading(let progress):
                ProgressView(value: progress).frame(width: 160)
            case .failed(let message):
                Text(message).font(.footnote).foregroundStyle(.red).multilineTextAlignment(.center)
                downloadButton
            default:
                downloadButton
            }
        }
        .padding()
        .task {
            if packs.packs.first(where: { $0.id == book.packID }) == nil { await packs.loadManifest() }
        }
    }

    @ViewBuilder private var downloadButton: some View {
        if let pack = packs.packs.first(where: { $0.id == book.packID }) {
            Button {
                packs.download(pack.id, priority: true)
            } label: {
                Text("Download (\(ByteCountFormatter.string(fromByteCount: Int64(pack.size), countStyle: .file)))")
            }
            .buttonStyle(.borderedProminent)
        } else if packs.isLoadingManifest {
            ProgressView()
        } else {
            Text("Connect to the internet to download this tafsir.")
                .font(.footnote)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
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
