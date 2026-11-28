import SwiftData
import SwiftUI
import UIKit

/// Settings › Reading › Ayah long-press: how the sheet for a long-pressed ayah looks.
enum AyahSheetStyle: String, CaseIterable, Identifiable {
    /// One sheet: the ayah, play and three quiet actions, a tafsir preview that pulls up to the full text.
    case card
    /// Tafsir first: books as tabs, actions as a toolbar, swipe sideways between ayahs.
    case study
    /// A small menu beside the ayah with a one-line tafsir glance; the tafsir opens its own sheet.
    case lift

    var id: String { rawValue }
}

/// Where the last long press on a page went down, in window coordinates (for the Lift menu).
enum LongPressAnchor {
    @MainActor static var windowY: CGFloat?
}

/// The ayah a sheet shows, shared by the three styles.
@MainActor @Observable
final class AyahModel {
    let riwayah: Riwayah
    let pressedPage: Int
    let pressed: AyahRef
    private(set) var ayah: AyahRef
    var copied = false

    init(selection: AyahSelection, riwayah: Riwayah) {
        self.riwayah = riwayah
        pressedPage = selection.page
        pressed = selection.ayah
        ayah = selection.ayah
    }

    var store: MushafStore? { Mushaf.store(for: riwayah) }
    /// Page the shown ayah starts on (the long-pressed page for the long-pressed ayah).
    var page: Int { ayah == pressed ? pressedPage : store?.page(of: ayah) ?? pressedPage }
    /// Tafsir text is keyed by Hafs ayah numbers; Warsh numbering differs, so Warsh has none yet.
    var offersTafsir: Bool { riwayah == .hafs }

    func move(to target: AyahRef) {
        guard target != ayah else { return }
        ayah = target
        copied = false
    }

    func page(of ayah: AyahRef) -> Int { ayah == pressed ? pressedPage : store?.page(of: ayah) ?? pressedPage }

    func copyText(_ locale: Locale) -> String {
        AyahText.copyText(words: store?.ayahWords(ayah) ?? [], ayah: ayah, locale: locale)
    }

    func play() { Recitation.play(from: ayah, riwayah: riwayah) }
    var canPlay: Bool { Recitation.reciter(for: riwayah) != nil }
}

/// The ayah before or after `entry`'s group (or `ayah`), crossing into the next or previous surah.
func tafsirNext(store: MushafStore?, entry: TafsirEntry?, ayah: AyahRef, direction: Int) -> AyahRef? {
    let first = entry?.firstAyah ?? ayah.ayah
    let last = entry?.lastAyah ?? ayah.ayah
    let count = { (surah: Int) in store?.surahs.first { $0.number == surah }?.versesCount ?? 0 }
    if direction > 0 {
        if last < count(ayah.surah) { return AyahRef(surah: ayah.surah, ayah: last + 1) }
        return ayah.surah < 114 ? AyahRef(surah: ayah.surah + 1, ayah: 1) : nil
    }
    if first > 1 { return AyahRef(surah: ayah.surah, ayah: first - 1) }
    guard ayah.surah > 1 else { return nil }
    return AyahRef(surah: ayah.surah - 1, ayah: max(count(ayah.surah - 1), 1))
}

// MARK: - Shared pieces

/// An ayah's words and end-of-ayah medallion in its page's mushaf font.
struct AyahGlyphs {
    let fontName: String
    let words: String
    let end: String?

    /// Nil when the page or its font is missing, or the ayah runs onto another page.
    init?(store: MushafStore?, page: Int, ayah: AyahRef) {
        guard let store, let layout = store.page(page), let font = store.fontName(forPage: page) else { return nil }
        var words: [LayoutWord] = []
        for line in layout.lines { if case .words(let ws) = line { words += ws.filter { $0.ayahRef == ayah } } }
        guard let first = words.first, first.wordIndex <= 1, words.contains(where: \.isMarker) else { return nil }
        fontName = font
        self.words = words.map(\.glyph).joined(separator: " ")
        end = words.first(where: \.isMarker)?.glyph
    }
}

/// The ayah in the mushaf's own glyphs, or its Uthmani text when those are not available.
struct AyahVerse: View {
    let model: AyahModel
    var ayah: AyahRef? = nil
    var size: CGFloat = 23
    var lineLimit: Int? = nil

    var body: some View {
        let shown = ayah ?? model.ayah
        let glyphs = AyahGlyphs(store: model.store, page: model.page(of: shown), ayah: shown)
        Group {
            if let glyphs {
                Text(verbatim: glyphs.words).font(.custom(glyphs.fontName, size: size)).lineSpacing(size * 0.3)
            } else {
                Text(verbatim: model.store?.ayahWords(shown).joined(separator: " ") ?? "").font(.title2).lineSpacing(8)
            }
        }
        .multilineTextAlignment(.center)
        .lineLimit(lineLimit)
        .frame(maxWidth: .infinity)
        .environment(\.layoutDirection, .rightToLeft)
    }
}

private let gold = Color(UIColor { $0.userInterfaceStyle == .dark
    ? UIColor(red: 0.82, green: 0.68, blue: 0.41, alpha: 1) : UIColor(red: 0.66, green: 0.52, blue: 0.23, alpha: 1) })

/// The mushaf's end-of-ayah medallion, in gold.
struct AyahMedal: View {
    let model: AyahModel

    var body: some View {
        let glyphs = AyahGlyphs(store: model.store, page: model.page, ayah: model.ayah)
        if let glyphs, let end = glyphs.end {
            Text(verbatim: end).font(.custom(glyphs.fontName, size: 34)).foregroundStyle(gold).frame(minWidth: 44)
        } else {
            Text("\(model.ayah.ayah)").font(.subheadline.weight(.semibold)).foregroundStyle(gold)
                .frame(width: 36, height: 36).background(gold.opacity(0.15), in: Circle())
        }
    }
}

/// "Al-Baqarah · Ayah 148" over "Page 23 · Juz 2", the medallion before them.
private struct SheetHeader: View {
    let model: AyahModel
    let onClose: () -> Void
    @Environment(\.locale) private var locale

    var body: some View {
        HStack(spacing: 10) {
            AyahMedal(model: model)
            VStack(alignment: .leading, spacing: 2) {
                let name = model.store?.surahs.first { $0.number == model.ayah.surah }?.displayName(locale) ?? ""
                (Text(verbatim: name + " · ") + Text("Ayah \(model.ayah.ayah)"))
                    .font(.headline).lineLimit(1)
                    .contentTransition(.numericText())
                let juz = model.store?.juz(forPage: model.page)
                (Text("Page \(model.page)") + (juz.map { Text(verbatim: " · ") + Text("Juz \($0)") } ?? Text(verbatim: "")))
                    .font(.footnote).foregroundStyle(.secondary)
            }
            Spacer(minLength: 0)
            Button(action: onClose) {
                Image(systemName: "xmark").font(.footnote.weight(.bold)).foregroundStyle(.secondary)
                    .frame(width: 30, height: 30).background(Color(.tertiarySystemFill), in: Circle())
            }
            .accessibilityLabel(Text("Close"))
        }
    }
}

/// Previous / next ayah in the UI's reading direction: next is on the left in Arabic (as the mushaf turns)
/// and on the right in English, like every other forward control there.
private struct AyahNavBar: View {
    let model: AyahModel
    let entry: TafsirEntry?

    var body: some View {
        let next = tafsirNext(store: model.store, entry: entry, ayah: model.ayah, direction: 1)
        let previous = tafsirNext(store: model.store, entry: entry, ayah: model.ayah, direction: -1)
        HStack {
            Button { step(previous) } label: { Label("Previous ayah", systemImage: "chevron.backward") }
                .disabled(previous == nil)
            Spacer()
            Button { step(next) } label: {
                HStack(spacing: 4) { Text("Next ayah"); Image(systemName: "chevron.forward") }
            }
            .disabled(next == nil)
        }
        .font(.subheadline.weight(.medium))
        .padding(.horizontal, 20)
        .padding(.vertical, 12)
        .background(.bar)
    }

    private func step(_ target: AyahRef?) {
        guard let target else { return }
        UISelectionFeedbackGenerator().selectionChanged()
        withAnimation(.snappy) { model.move(to: target) }
    }
}

/// The paragraphs of an entry, lazily (Ibn Kathir runs to 100,000 characters for an ayah).
private struct TafsirParagraphs: View {
    let book: TafsirBook
    let entry: TafsirEntry
    @Environment(\.locale) private var locale

    var body: some View {
        LazyVStack(alignment: .leading, spacing: 10) {
            if entry.isGroup {
                Text("Ayahs \(entry.firstAyah)–\(entry.lastAyah), explained together")
                    .font(.footnote).foregroundStyle(.secondary)
                    .padding(.horizontal, 10).padding(.vertical, 5)
                    .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 8))
            }
            ForEach(Array(entry.paragraphs.enumerated()), id: \.offset) { _, paragraph in
                Text(TafsirEntry.attributed(paragraph, quote: quoteStyle))
                    .font(.system(size: 18)).lineSpacing(8)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .textSelection(.enabled)
            }
            Text(verbatim: "\(book.name) · \(book.author)").font(.caption).foregroundStyle(.tertiary).padding(.top, 4)
        }
        .environment(\.layoutDirection, .rightToLeft)
    }
}

var quoteStyle: AttributeContainer {
    var style = AttributeContainer()
    style.font = .system(size: 18, weight: .semibold)
    style.foregroundColor = .accentColor
    return style
}

/// First paragraph that says something (As-Sa'di opens by quoting the ayah again).
private func previewParagraph(_ entry: TafsirEntry) -> String {
    let paragraphs = entry.paragraphs
    return paragraphs.first { p in
        let t = p.trimmingCharacters(in: .whitespaces)
        return !(t.hasPrefix("﴿") && t.trimmingCharacters(in: CharacterSet(charactersIn: ". ")).hasSuffix("﴾"))
    } ?? paragraphs.first ?? ""
}

/// Bookmark state for the shown ayah.
private struct BookmarkState {
    var isOn = false
    @MainActor mutating func refresh(_ model: AyahModel, _ context: ModelContext) {
        isOn = BookmarkStore(context: context).isBookmarked(model.ayah, riwayah: model.riwayah)
    }
    @MainActor mutating func toggle(_ model: AyahModel, _ context: ModelContext) {
        if let result = try? BookmarkStore(context: context).toggle(model.ayah, page: model.page, riwayah: model.riwayah) {
            UIImpactFeedbackGenerator(style: .light).impactOccurred()
            isOn = result
        }
    }
}

// MARK: - A: Ayah Card

struct AyahCardSheet: View {
    @State private var model: AyahModel
    @State private var detent: PresentationDetent
    @State private var bookmark = BookmarkState()
    @AppStorage("tafsir.book") private var bookID = TafsirBook.all[0].id
    @State private var packs = PackManager.shared
    @Environment(\.modelContext) private var modelContext
    @Environment(\.dismiss) private var dismiss
    @Environment(\.locale) private var locale

    private static let peek = PresentationDetent.fraction(0.66)

    init(model: AyahModel, startOnTafsir: Bool) {
        _model = State(initialValue: model)
        _detent = State(initialValue: startOnTafsir && model.offersTafsir ? .large : Self.peek)
    }

    private var expanded: Bool { detent == .large }
    private var book: TafsirBook { TafsirBook.book(bookID) }

    var body: some View {
        let _ = packs.revision
        let entry = model.offersTafsir ? TafsirStore.shared.entry(book, ayah: model.ayah) : nil
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                SheetHeader(model: model) { dismiss() }
                AyahVerse(model: model, lineLimit: expanded ? nil : 3)
                actions
                if model.offersTafsir {
                    Divider().padding(.top, 2)
                    HStack {
                        Text("Tafsir").font(.subheadline.weight(.semibold)).foregroundStyle(.secondary)
                        Spacer()
                        BookMenu(bookID: $bookID)
                    }
                    if let entry {
                        if expanded {
                            TafsirParagraphs(book: book, entry: entry)
                        } else {
                            Text(TafsirEntry.attributed(previewParagraph(entry), quote: quoteStyle))
                                .font(.system(size: 18)).lineSpacing(8).lineLimit(3)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .environment(\.layoutDirection, .rightToLeft)
                                .mask(LinearGradient(stops: [.init(color: .black, location: 0.45), .init(color: .clear, location: 1)],
                                                     startPoint: .top, endPoint: .bottom))
                                .onTapGesture { withAnimation { detent = .large } }
                            Button { withAnimation { detent = .large } } label: {
                                HStack(spacing: 2) { Text("Read full tafsir"); Image(systemName: "chevron.forward") }
                                    .font(.subheadline.weight(.semibold))
                            }
                        }
                    } else {
                        // Short state: just the action, so it stays above the home indicator.
                        TafsirDownload(book: book, compact: !expanded).frame(maxWidth: .infinity).padding(.vertical, expanded ? 12 : 4)
                    }
                }
            }
            .padding(.horizontal, 20)
            .padding(.top, 22)
            .padding(.bottom, 24)
        }
        .scrollDisabled(!expanded)
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if expanded && model.offersTafsir { AyahNavBar(model: model, entry: entry) }
        }
        .presentationDetents([Self.peek, .large], selection: $detent)
        .presentationDragIndicator(.visible)
        .presentationContentInteraction(expanded ? .scrolls : .resizes)
        .onAppear { bookmark.refresh(model, modelContext) }
        .onChange(of: model.ayah) { _, _ in bookmark.refresh(model, modelContext) }
    }

    private var actions: some View {
        HStack(spacing: 10) {
            Button {
                model.play()
                dismiss()
            } label: {
                Label("Play from here", systemImage: "play.fill")
                    .font(.body.weight(.semibold)).lineLimit(1)
                    .frame(maxWidth: .infinity, minHeight: 48)
                    .foregroundStyle(.white)
                    .background(Color.accentColor, in: Capsule())
            }
            .buttonStyle(.plain)
            .disabled(!model.canPlay)
            RoundButton(systemImage: bookmark.isOn ? "bookmark.fill" : "bookmark", isOn: bookmark.isOn,
                        label: bookmark.isOn ? "Remove bookmark" : "Bookmark") { bookmark.toggle(model, modelContext) }
            RoundButton(systemImage: model.copied ? "checkmark" : "doc.on.doc", isOn: model.copied,
                        label: model.copied ? "Copied" : "Copy") {
                UIPasteboard.general.string = model.copyText(locale)
                UINotificationFeedbackGenerator().notificationOccurred(.success)
                withAnimation { model.copied = true }
            }
            ShareLink(item: model.copyText(locale)) {
                Image(systemName: "square.and.arrow.up").font(.title3)
                    .frame(width: 48, height: 48).background(Color(.tertiarySystemFill), in: Circle())
                    .foregroundStyle(.primary)
            }
            .accessibilityLabel(Text("Share"))
        }
    }
}

private struct RoundButton: View {
    let systemImage: String
    let isOn: Bool
    let label: LocalizedStringKey
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: systemImage).font(.title3)
                .frame(width: 48, height: 48)
                .foregroundStyle(isOn ? Color.accentColor : .primary)
                .background(isOn ? Color.accentColor.opacity(0.14) : Color(.tertiarySystemFill), in: Circle())
                .contentTransition(.symbolEffect(.replace))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text(label))
    }
}

/// The book's name with a chevron; opens the books.
private struct BookMenu: View {
    @Binding var bookID: String
    @Environment(\.locale) private var locale

    var body: some View {
        Menu {
            Picker("Tafsir", selection: $bookID) {
                ForEach(TafsirBook.all) { book in
                    Text(verbatim: book.displayName(locale)).tag(book.id)
                }
            }
        } label: {
            HStack(spacing: 4) {
                Text(verbatim: TafsirBook.book(bookID).displayName(locale))
                Image(systemName: "chevron.down").font(.caption.weight(.bold))
            }
            .font(.subheadline.weight(.semibold))
        }
        .onChange(of: bookID) { _, _ in UISelectionFeedbackGenerator().selectionChanged() }
    }
}

// MARK: - B: Study Sheet

struct StudySheet: View {
    @State private var model: AyahModel
    @State private var position: Int?
    @State private var bookmark = BookmarkState()
    @AppStorage("tafsir.book") private var bookID = TafsirBook.all[0].id
    @Environment(\.modelContext) private var modelContext
    @Environment(\.dismiss) private var dismiss
    @Environment(\.locale) private var locale
    /// Every ayah of the mushaf is a page of the pager, so a swipe moves one ayah.
    private let ayahs: [AyahRef]

    init(model: AyahModel) {
        _model = State(initialValue: model)
        let ayahs = (model.store?.surahs ?? []).flatMap { s in (1...max(s.versesCount, 1)).map { AyahRef(surah: s.number, ayah: $0) } }
        self.ayahs = ayahs
        _position = State(initialValue: ayahs.firstIndex(of: model.ayah))
    }

    var body: some View {
        VStack(spacing: 0) {
            header.padding(.top, 20).padding(.horizontal, 20)
            if model.offersTafsir { BookTabs(bookID: $bookID).padding(.top, 6) }
            Divider()
            pager
            Divider()
            stepper
        }
        .presentationDetents([.fraction(0.78), .large])
        .presentationDragIndicator(.visible)
        .presentationContentInteraction(.scrolls)
        .onAppear { bookmark.refresh(model, modelContext) }
        .onChange(of: model.ayah) { _, _ in bookmark.refresh(model, modelContext) }
        .onChange(of: position) { _, index in
            guard let index, ayahs.indices.contains(index) else { return }
            UISelectionFeedbackGenerator().selectionChanged()
            model.move(to: ayahs[index])
        }
    }

    private var header: some View {
        HStack(spacing: 2) {
            VStack(alignment: .leading, spacing: 2) {
                Text("Ayah \(model.ayah.ayah)").font(.headline).contentTransition(.numericText())
                let name = model.store?.surahs.first { $0.number == model.ayah.surah }?.displayName(locale) ?? ""
                (Text(verbatim: name + " · ") + Text("Page \(model.page)")).font(.footnote).foregroundStyle(.secondary)
            }
            Spacer()
            Group {
                Button { model.play(); dismiss() } label: { Image(systemName: "play.fill") }
                    .disabled(!model.canPlay).accessibilityLabel(Text("Play from here"))
                Button { bookmark.toggle(model, modelContext) } label: {
                    Image(systemName: bookmark.isOn ? "bookmark.fill" : "bookmark").contentTransition(.symbolEffect(.replace))
                }
                .accessibilityLabel(Text(bookmark.isOn ? "Remove bookmark" : "Bookmark"))
                Button {
                    UIPasteboard.general.string = model.copyText(locale)
                    UINotificationFeedbackGenerator().notificationOccurred(.success)
                    withAnimation { model.copied = true }
                } label: { Image(systemName: model.copied ? "checkmark" : "doc.on.doc").contentTransition(.symbolEffect(.replace)) }
                .accessibilityLabel(Text("Copy"))
                ShareLink(item: model.copyText(locale)) { Image(systemName: "square.and.arrow.up") }
                    .accessibilityLabel(Text("Share"))
            }
            .font(.title3)
            .frame(width: 40, height: 40)
            .tint(.accentColor)
        }
    }

    /// The next ayah waits on the left, as in the mushaf: drag the text to the right to read it.
    private var pager: some View {
        ScrollView(.horizontal) {
            LazyHStack(spacing: 0) {
                ForEach(ayahs.indices, id: \.self) { index in
                    StudyPage(model: model, ayah: ayahs[index], bookID: bookID)
                        .containerRelativeFrame(.horizontal)
                }
            }
            .scrollTargetLayout()
        }
        .scrollTargetBehavior(.paging)
        .scrollPosition(id: $position)
        .scrollIndicators(.hidden)
        .environment(\.layoutDirection, .rightToLeft)
    }

    private var stepper: some View {
        let current = position ?? 0
        return HStack(spacing: 6) {
            // Natural direction: in Arabic the HStack mirrors, so next sits on the left.
            Button { go(current - 1) } label: { Image(systemName: "chevron.backward") }
                .disabled(current <= 0).accessibilityLabel(Text("Previous ayah"))
            HStack(spacing: 4) {
                ForEach([current - 1, current, current + 1], id: \.self) { index in
                    let isOn = index == current
                    Button { go(index) } label: {
                        Text(verbatim: ayahs.indices.contains(index) ? Digits.format(ayahs[index].ayah, locale: locale) : "")
                            .font(.subheadline.weight(.semibold)).monospacedDigit()
                            .frame(minWidth: 48, minHeight: 30)
                            .foregroundStyle(isOn ? .primary : .secondary)
                            .background(isOn ? Color(.systemBackground) : .clear, in: Capsule())
                    }
                    .buttonStyle(.plain)
                    .disabled(isOn || !ayahs.indices.contains(index))
                }
            }
            .padding(3)
            .background(Color(.tertiarySystemFill), in: Capsule())
            Button { go(current + 1) } label: { Image(systemName: "chevron.forward") }
                .disabled(current + 1 >= ayahs.count).accessibilityLabel(Text("Next ayah"))
        }
        .font(.body.weight(.semibold))
        .padding(.vertical, 10)
    }

    private func go(_ index: Int) {
        guard ayahs.indices.contains(index) else { return }
        withAnimation(.snappy) { position = index }
    }
}

private struct StudyPage: View {
    let model: AyahModel
    let ayah: AyahRef
    let bookID: String
    @State private var packs = PackManager.shared

    var body: some View {
        let _ = packs.revision
        let book = TafsirBook.book(bookID)
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                AyahVerse(model: model, ayah: ayah, size: 24)
                    .padding(14)
                    .background(Color(.secondarySystemFill).opacity(0.6), in: RoundedRectangle(cornerRadius: 16))
                if model.offersTafsir {
                    if let entry = TafsirStore.shared.entry(book, ayah: ayah) {
                        TafsirParagraphs(book: book, entry: entry)
                    } else {
                        TafsirDownload(book: book).frame(maxWidth: .infinity).padding(.vertical, 20)
                    }
                }
            }
            .padding(.horizontal, 18)
            .padding(.vertical, 14)
        }
        .environment(\.layoutDirection, .rightToLeft)
    }
}

/// Book names, underlined when chosen; the bar scrolls to the chosen book.
private struct BookTabs: View {
    @Binding var bookID: String
    @Environment(\.locale) private var locale

    var body: some View {
        ScrollViewReader { proxy in
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 22) {
                    ForEach(TafsirBook.all) { book in
                        let isOn = book.id == bookID
                        Button {
                            UISelectionFeedbackGenerator().selectionChanged()
                            withAnimation(.snappy) { bookID = book.id }
                        } label: {
                            VStack(spacing: 8) {
                                Text(verbatim: book.displayName(locale))
                                    .font(.subheadline.weight(isOn ? .semibold : .medium))
                                    .foregroundStyle(isOn ? .primary : .secondary)
                                Capsule().fill(isOn ? Color.accentColor : .clear).frame(width: 28, height: 2.5)
                            }
                            .padding(.top, 8)
                        }
                        .buttonStyle(.plain)
                        .id(book.id)
                    }
                }
                .padding(.horizontal, 20)
            }
            .onAppear { proxy.scrollTo(bookID, anchor: .center) }
            .onChange(of: bookID) { _, id in withAnimation { proxy.scrollTo(id, anchor: .center) } }
        }
    }
}

// MARK: - C: Inline Lift

/// A small menu beside the long-pressed ayah: below it in the upper part of the page, above it lower
/// down. The tafsir opens its own reading sheet.
struct AyahLiftMenu: View {
    let model: AyahModel
    let anchorY: CGFloat?
    let startOnTafsir: Bool
    let onDismiss: () -> Void

    @State private var reading = false
    @State private var shown = false
    @State private var bookmark = BookmarkState()
    @AppStorage("tafsir.book") private var bookID = TafsirBook.all[0].id
    @Environment(\.modelContext) private var modelContext
    @Environment(\.locale) private var locale

    var body: some View {
        GeometryReader { geometry in
            let frame = geometry.frame(in: .global)
            let y = (anchorY ?? frame.minY + frame.height * 0.4) - frame.minY
            let below = y < frame.height * 0.55
            ZStack {
                Color.black.opacity(0.001).onTapGesture(perform: onDismiss)
                VStack(spacing: 8) {
                    if below { Spacer().frame(height: max(y + 30, 0)) } else { Spacer(minLength: 0) }
                    if !reading {
                        menu.scaleEffect(shown ? 1 : 0.92, anchor: below ? .top : .bottom).opacity(shown ? 1 : 0)
                    }
                    if below { Spacer(minLength: 0) } else { Spacer().frame(height: max(frame.height - y + 30, 0)) }
                }
                .padding(.horizontal, 14)
                .frame(maxWidth: 480)
            }
        }
        .ignoresSafeArea()
        .onAppear {
            bookmark.refresh(model, modelContext)
            if startOnTafsir && model.offersTafsir { reading = true }
            withAnimation(.spring(duration: 0.3, bounce: 0.15)) { shown = true }
        }
        .sheet(isPresented: $reading, onDismiss: onDismiss) {
            LiftReader(model: model) { reading = false }
        }
    }

    private var menu: some View {
        VStack(spacing: 8) {
            HStack(spacing: 0) {
                item("Play", "play.fill") { model.play(); onDismiss() }.disabled(!model.canPlay)
                if model.offersTafsir { item("Tafsir", "book") { reading = true } }
                item(bookmark.isOn ? "Remove bookmark" : "Bookmark", bookmark.isOn ? "bookmark.fill" : "bookmark") {
                    bookmark.toggle(model, modelContext)
                }
                item(model.copied ? "Copied" : "Copy", model.copied ? "checkmark" : "doc.on.doc") {
                    UIPasteboard.general.string = model.copyText(locale)
                    UINotificationFeedbackGenerator().notificationOccurred(.success)
                    withAnimation { model.copied = true }
                }
                ShareLink(item: model.copyText(locale)) { itemLabel("Share", "square.and.arrow.up") }.buttonStyle(.plain)
            }
            .padding(6)
            .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 18))
            .shadow(color: .black.opacity(0.18), radius: 18, y: 8)
            if model.offersTafsir { glance }
        }
    }

    private func item(_ title: LocalizedStringKey, _ image: String, action: @escaping () -> Void) -> some View {
        Button(action: action) { itemLabel(title, image) }.buttonStyle(.plain)
    }

    private func itemLabel(_ title: LocalizedStringKey, _ image: String) -> some View {
        VStack(spacing: 4) {
            Image(systemName: image).font(.title3).foregroundStyle(Color.accentColor).frame(height: 24)
                .contentTransition(.symbolEffect(.replace))
            Text(title).font(.caption2.weight(.medium)).lineLimit(1).minimumScaleFactor(0.8)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 8)
        .contentShape(Rectangle())
    }

    private var glance: some View {
        let book = TafsirBook.book(bookID)
        let entry = TafsirStore.shared.entry(book, ayah: model.ayah)
        return Button { reading = true } label: {
            HStack(spacing: 10) {
                VStack(alignment: .leading, spacing: 2) {
                    (Text("Tafsir") + Text(verbatim: " " + book.displayName(locale) + " · ") + Text("Ayah \(model.ayah.ayah)"))
                        .font(.caption.weight(.semibold)).foregroundStyle(.secondary).lineLimit(1)
                    Group {
                        if let entry { Text(verbatim: previewParagraph(entry)) } else { Text("Not downloaded yet") }
                    }
                    .font(.body).lineLimit(1)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .environment(\.layoutDirection, .rightToLeft)
                }
                Image(systemName: "chevron.forward").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
            }
            .padding(.horizontal, 14).padding(.vertical, 11)
            .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16))
            .shadow(color: .black.opacity(0.18), radius: 18, y: 8)
        }
        .buttonStyle(.plain)
    }
}

/// Full tafsir for the Lift style: header, book chips, the text, next / previous ayah.
private struct LiftReader: View {
    let model: AyahModel
    let onClose: () -> Void

    var body: some View {
        VStack(spacing: 10) {
            SheetHeader(model: model, onClose: onClose).padding(.horizontal, 20).padding(.top, 22)
            TafsirPanel(ayah: Binding(get: { model.ayah }, set: { model.move(to: $0) }), store: model.store)
        }
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .presentationContentInteraction(.scrolls)
    }
}
