import SwiftUI

/// Quran search: full text of the current riwayah (normalised, so harakat and
/// letter variants don't matter), plus quick jumps to surah:ayah, page, juz and
/// surahs. Results open the reader at the ayah with a brief highlight.
struct SearchView: View {
    @Environment(AppSettings.self) private var settings
    @Environment(Router.self) private var router
    @Environment(PackManager.self) private var packs
    @Environment(\.dismiss) private var dismiss
    @Environment(\.locale) private var locale
    @State private var query: String
    @State private var results: (count: Int, hits: [SearchHit])?
    @State private var jumps: [QuickJump] = []
    @State private var recents = RecentSearches.load()
    /// Starts with the search field active (iOS 17 has no searchFocused).
    @State private var searchActive = true

    static let limit = 200

    init(initialQuery: String = "") {
        _query = State(initialValue: initialQuery)
    }

    var body: some View {
        let store = Mushaf.store(for: settings.riwayah)
        NavigationStack {
            List {
                if query.trimmingCharacters(in: .whitespaces).isEmpty {
                    recentSection
                } else {
                    if !jumps.isEmpty {
                        Section("Go to") {
                            ForEach(jumps) { jump in
                                Button { open(jump) } label: { JumpRow(jump: jump, store: store) }
                            }
                        }
                    }
                    resultsSection
                }
            }
            .listStyle(.insetGrouped)
            .navigationTitle("Search")
            .navigationBarTitleDisplayMode(.inline)
            .searchable(text: $query, isPresented: $searchActive,
                        placement: .navigationBarDrawer(displayMode: .always), prompt: Text("Search the Quran"))
            .onSubmit(of: .search) { remember(query) }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { dismiss() }
                }
            }
            .task(id: "\(query)|\(settings.riwayah.rawValue)|\(packs.revision)") {
                try? await Task.sleep(for: .milliseconds(180)) // debounce typing
                guard !Task.isCancelled else { return }
                run(store: store)
            }
        }
    }

    @ViewBuilder
    private var recentSection: some View {
        if recents.isEmpty {
            Section {
                VStack(spacing: 8) {
                    Image(systemName: "text.magnifyingglass").font(.largeTitle).foregroundStyle(.secondary)
                    Text("Search words of the Quran, or go to 2:255, a page, a juz or a surah.")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 24)
                .listRowBackground(Color.clear)
            }
        } else {
            Section {
                ForEach(recents, id: \.self) { recent in
                    Button { query = recent } label: {
                        Label { Text(verbatim: recent).foregroundStyle(.primary) } icon: { Image(systemName: "clock") }
                    }
                }
                .onDelete { offsets in
                    recents.remove(atOffsets: offsets)
                    RecentSearches.save(recents)
                }
            } header: {
                HStack {
                    Text("Recent")
                    Spacer()
                    Button("Clear") { recents = []; RecentSearches.save([]) }
                        .font(.footnote)
                        .textCase(nil)
                }
            }
        }
    }

    @ViewBuilder
    private var resultsSection: some View {
        if let results {
            Section {
                if results.hits.isEmpty && jumps.isEmpty {
                    ContentUnavailableView.search(text: query)
                        .listRowBackground(Color.clear)
                }
                ForEach(results.hits) { hit in
                    Button { open(hit) } label: { ResultRow(hit: hit, query: query, store: Mushaf.store(for: settings.riwayah)) }
                }
                if results.count > results.hits.count {
                    Text("Showing the first \(results.hits.count) results. Add words to narrow the search.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            } header: {
                if results.count > 0 {
                    Text("\(results.count) results").textCase(nil)
                }
            }
        } else if QuranSearch.ftsQuery(query) != nil {
            Section {
                Text("Search isn't available for this mushaf yet. Update it in Settings › Downloads.")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
        }
    }

    private func run(store: MushafStore?) {
        guard let store else { results = nil; jumps = []; return }
        jumps = QuickJump.parse(query, store: store)
        if let fts = QuranSearch.ftsQuery(query) {
            results = store.search(fts: fts, limit: Self.limit)
        } else {
            results = (0, [])
        }
    }

    private func open(_ hit: SearchHit) {
        remember(query)
        router.open(page: hit.page, highlight: hit.ayah)
        dismiss()
    }

    private func open(_ jump: QuickJump) {
        guard let page = jump.targetPage else { return }
        remember(query)
        if case .ayah(let ayah, _) = jump {
            router.open(page: page, highlight: ayah)
        } else {
            router.open(page: page)
        }
        dismiss()
    }

    private func remember(_ text: String) {
        recents = RecentSearches.add(text, to: recents)
        RecentSearches.save(recents)
    }
}

private struct JumpRow: View {
    let jump: QuickJump
    let store: MushafStore?
    @Environment(\.locale) private var locale

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: icon)
                .foregroundStyle(Color.accentColor)
                .frame(width: 24)
            VStack(alignment: .leading, spacing: 2) {
                title.foregroundStyle(.primary)
                if let page = jump.targetPage {
                    Text("Page \(page)").font(.caption).foregroundStyle(.secondary)
                }
            }
            Spacer()
            if case .surah(let s) = jump, !locale.isArabicUI {
                Text(verbatim: s.nameArabic).font(.title3).foregroundStyle(.primary)
            }
        }
    }

    private var icon: String {
        switch jump {
        case .ayah: return "text.quote"
        case .page: return "doc.text"
        case .juz: return "square.stack"
        case .surah: return "book"
        }
    }

    private var title: Text {
        switch jump {
        case .ayah(let a, _):
            let name = store?.surahs.first { $0.number == a.surah }?.displayName(locale) ?? ""
            return Text(verbatim: "\(name) \(Digits.format(a.surah, locale: locale)):\(Digits.format(a.ayah, locale: locale))")
        case .page(let p): return Text("Page \(p)")
        case .juz(let j, _): return Text("Juz \(j)")
        case .surah(let s): return Text(verbatim: "\(Digits.format(s.number, locale: locale)). \(s.displayName(locale))")
        }
    }
}

/// A search hit: surah and ayah number, then the ayah with matched words highlighted.
private struct ResultRow: View {
    let hit: SearchHit
    let query: String
    let store: MushafStore?
    @Environment(\.locale) private var locale

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text(verbatim: store?.surahs.first { $0.number == hit.ayah.surah }?.displayName(locale) ?? "")
                    .font(.subheadline.weight(.semibold))
                Text(verbatim: "\(Digits.format(hit.ayah.surah, locale: locale)):\(Digits.format(hit.ayah.ayah, locale: locale))")
                    .font(.subheadline.monospacedDigit())
                    .foregroundStyle(.secondary)
                Spacer()
                Text("Page \(hit.page)").font(.caption).foregroundStyle(.secondary)
            }
            Text(highlighted)
                .font(.title3)
                .lineLimit(4)
                // Leading of a right-to-left line is the right edge, whatever the UI language.
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                .environment(\.layoutDirection, .rightToLeft)
        }
        // Not `.primary`: inside a button that is the tint, which turned the whole ayah green.
        .foregroundStyle(Color.primary)
        .padding(.vertical, 2)
    }

    private var highlighted: AttributedString {
        let words = hit.text.split(separator: " ").map(String.init)
        let matched = QuranSearch.matchedWords(in: hit.text, alt: hit.alt, query: query)
        var result = AttributedString()
        for (i, word) in words.enumerated() {
            var part = AttributedString(word)
            if matched.contains(i) {
                part.foregroundColor = .accentColor
                part.backgroundColor = Color.accentColor.opacity(0.14)
            }
            result += part
            if i < words.count - 1 { result += AttributedString(" ") }
        }
        return result
    }
}

/// The last searches, newest first, kept in UserDefaults.
enum RecentSearches {
    private static let key = "search.recent"
    static let max = 8

    static func load() -> [String] { UserDefaults.standard.stringArray(forKey: key) ?? [] }
    static func save(_ items: [String]) { UserDefaults.standard.set(items, forKey: key) }

    static func add(_ text: String, to items: [String]) -> [String] {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return items }
        return Array(([trimmed] + items.filter { $0 != trimmed }).prefix(max))
    }
}
