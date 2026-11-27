import SwiftData
import SwiftUI
import UIKit

/// Sheet for a long-pressed ayah, in the style chosen in Settings › Reading › Ayah long-press
/// (the Lift style is an overlay in the reader instead; see `AyahLiftMenu`).
struct AyahActionsSheet: View {
    let selection: AyahSelection
    let riwayah: Riwayah
    var style: AyahSheetStyle = .card

    enum Tab: Hashable { case actions, tafsir }
    var initialTab: Tab = .actions

    var body: some View {
        let model = AyahModel(selection: selection, riwayah: riwayah)
        switch style {
        case .study: StudySheet(model: model)
        default: AyahCardSheet(model: model, startOnTafsir: initialTab == .tafsir)
        }
    }
}

/// The tafsir of the shown ayah: book chips, the text, previous / next ayah.
struct TafsirPanel: View {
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
        // In the UI's reading direction: next on the left in Arabic, on the right in English.
        HStack {
            Button { step(-1) } label: { Label("Previous ayah", systemImage: "chevron.backward") }
                .disabled(next(-1) == nil)
            Spacer()
            Button { step(+1) } label: {
                Label("Next ayah", systemImage: "chevron.forward").labelStyle(TrailingIconLabel())
            }
            .disabled(next(+1) == nil)
        }
        .font(.subheadline.weight(.medium))
        .padding(.horizontal, 20)
        .padding(.vertical, 12)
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
        // Scrolled to the chosen book, so a book far along the bar is in view.
        ScrollViewReader { proxy in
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
                    .id(book.id)
                }
            }
            .padding(.horizontal)
        }
        .onAppear { proxy.scrollTo(selected, anchor: .center) }
        .onChange(of: selected) { _, id in withAnimation { proxy.scrollTo(id, anchor: .center) } }
        }
        .environment(\.layoutDirection, .rightToLeft)
    }
}

/// Shown until the book's pack is installed.
struct TafsirDownload: View {
    let book: TafsirBook
    /// Inside the ayah card's short state: the book is already named by the menu above, so only the action shows.
    var compact = false
    @State private var packs = PackManager.shared
    @State private var network = NetworkMonitor.shared
    @Environment(\.locale) private var locale

    var body: some View {
        VStack(spacing: 12) {
            if !compact {
                Image(systemName: "book.closed")
                    .font(.largeTitle)
                    .foregroundStyle(.secondary)
                Text(verbatim: book.displayName(locale))
                    .font(.headline)
                Text(verbatim: locale.isArabicUI ? book.author : book.authorEn)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
            switch packs.state(of: book.packID) {
            case .queued where !network.isOnline, .downloading where !network.isOnline:
                Text("Waiting for internet. Will download automatically.")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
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
