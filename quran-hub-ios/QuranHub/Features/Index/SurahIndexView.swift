import SwiftUI

/// Surah / juz index for the Hafs mushaf. Tapping a row opens the reader at
/// its first page. Warsh shows a placeholder until its data is available.
struct SurahIndexView: View {
    @Environment(AppSettings.self) private var settings
    @Environment(Router.self) private var router

    var body: some View {
        NavigationStack {
            Group {
                if let store = Mushaf.store(for: settings.riwayah), !store.surahs.isEmpty {
                    MushafIndexList(store: store, riwayah: settings.riwayah)
                } else {
                    ContentUnavailableView(
                        "Index coming soon",
                        systemImage: "list.bullet",
                        description: Text("Surahs, juz and hizb will appear here once the Quran data is installed.")
                    )
                }
            }
            .navigationTitle("Index")
            .toolbar {
                ToolbarItem(placement: .primaryAction) {
                    Button { router.showsSearch = true } label: { Image(systemName: "magnifyingglass") }
                        .accessibilityLabel(Text("Search"))
                }
            }
        }
    }
}

private struct MushafIndexList: View {
    enum Section: Hashable { case surahs, juz }

    let store: MushafStore
    let riwayah: Riwayah
    @Environment(AppSettings.self) private var settings
    @Environment(Router.self) private var router
    @State private var section: Section = .surahs
    @State private var query = ""

    var body: some View {
        List {
            switch section {
            case .surahs:
                ForEach(filteredSurahs) { surah in
                    Button { open(surah.startPage) } label: { SurahRow(surah: surah) }
                        .disabled(surah.startPage == nil)
                }
            case .juz:
                ForEach(filteredJuz) { juz in
                    Button { open(juz.startPage) } label: {
                        JuzRow(juz: juz, surahName: store.surahs.first { $0.number == juz.start.surah })
                    }
                }
            }
        }
        .listStyle(.plain)
        .overlay {
            if section == .surahs && filteredSurahs.isEmpty {
                ContentUnavailableView.search(text: query)
            }
        }
        .safeAreaInset(edge: .top) {
            Picker("Index", selection: $section) {
                Text("Surahs").tag(Section.surahs)
                if !store.juz.isEmpty { Text("Juz").tag(Section.juz) }
            }
            .pickerStyle(.segmented)
            .padding(.horizontal)
            .padding(.bottom, 8)
            .background(.bar)
        }
        .searchable(text: $query, prompt: Text("Surah name or number"))
    }

    private var filteredSurahs: [SurahInfo] { SurahSearch.filter(store.surahs, query: query) }

    private var filteredJuz: [JuzInfo] {
        let q = SurahSearch.key(query)
        guard let number = Digits.parse(q) else { return store.juz }
        return store.juz.filter { $0.number == number }
    }

    private func open(_ page: Int?) {
        guard let page else { return }
        settings.lastPage[riwayah] = page
        router.open(page: page)
    }
}

private struct SurahRow: View {
    let surah: SurahInfo
    @Environment(\.locale) private var locale

    var body: some View {
        // Arabic UI: the Arabic name is the title; the transliteration and English meaning are hidden.
        let arabic = locale.isArabicUI
        HStack(spacing: 12) {
            NumberBadge(number: surah.number)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: arabic ? surah.nameArabic : surah.nameSimple)
                    .font(arabic ? .title3.weight(.semibold) : .body.weight(.semibold))
                    .foregroundStyle(.primary)
                Group {
                    if arabic {
                        Text(surah.isMadani ? "Madani" : "Makki")
                        + Text(verbatim: " · ")
                        + Text("\(surah.versesCount) ayat")
                    } else {
                        Text(verbatim: surah.translatedName)
                        + Text(verbatim: " · ")
                        + Text(surah.isMadani ? "Madani" : "Makki")
                        + Text(verbatim: " · ")
                        + Text("\(surah.versesCount) ayat")
                    }
                }
                .font(.caption)
                .foregroundStyle(.secondary)
            }
            Spacer(minLength: 8)
            VStack(alignment: .trailing, spacing: 2) {
                if !arabic {
                    Text(verbatim: surah.nameArabic)
                        .font(.title3)
                        .foregroundStyle(.primary)
                }
                if let page = surah.startPage {
                    Text("Page \(page)")
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(.secondary)
                }
            }
        }
        .padding(.vertical, 2)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}

private struct JuzRow: View {
    @Environment(\.locale) private var locale
    let juz: JuzInfo
    let surahName: SurahInfo?

    var body: some View {
        HStack(spacing: 12) {
            NumberBadge(number: juz.number)
            VStack(alignment: .leading, spacing: 2) {
                Text("Juz \(juz.number)")
                    .font(.body.weight(.semibold))
                    .foregroundStyle(.primary)
                if let surahName {
                    Text(verbatim: "\(surahName.displayName(locale)) \(Digits.format(juz.start.surah, locale: locale)):\(Digits.format(juz.start.ayah, locale: locale))")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }
            Spacer(minLength: 8)
            Text("Page \(juz.startPage)")
                .font(.caption.monospacedDigit())
                .foregroundStyle(.secondary)
        }
        .padding(.vertical, 2)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}

private struct NumberBadge: View {
    let number: Int

    var body: some View {
        Text(number, format: .number)
            .font(.footnote.monospacedDigit().weight(.medium))
            .foregroundStyle(.secondary)
            .frame(width: 36, height: 36)
            .background(Circle().strokeBorder(.secondary.opacity(0.4)))
    }
}

#Preview {
    SurahIndexView()
        .environment(AppSettings())
        .environment(Router())
}

/// Surah search by number or by Arabic, transliterated or English name.
enum SurahSearch {
    static func filter(_ surahs: [SurahInfo], query: String) -> [SurahInfo] {
        let q = key(query)
        guard !q.isEmpty else { return surahs }
        if let number = Digits.parse(q) { return surahs.filter { $0.number == number } }
        return surahs.filter { surah in
            [surah.nameArabic, surah.nameSimple, surah.translatedName].contains { key($0).contains(q) }
        }
    }

    /// Case-, diacritic- and punctuation-insensitive form for matching,
    /// so "al fatiha" finds "Al-Fatihah" and "الفاتحه" finds "الفاتحة".
    static func key(_ text: String) -> String {
        Digits.westernized(text).folding(options: [.caseInsensitive, .diacriticInsensitive, .widthInsensitive], locale: nil)
            .replacingOccurrences(of: "ة", with: "ه")
            .replacingOccurrences(of: "ٱ", with: "ا")
            .replacingOccurrences(of: "أ", with: "ا")
            .replacingOccurrences(of: "إ", with: "ا")
            .replacingOccurrences(of: "آ", with: "ا")
            .filter { $0.isLetter || $0.isNumber }
    }
}
