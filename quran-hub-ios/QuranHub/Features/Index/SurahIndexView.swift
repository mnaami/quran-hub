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
                .listSectionSeparator(.hidden, edges: .top)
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

/// One surah: its title in the mushaf's surah-header calligraphy (sura_names.ttf),
/// the number in an eight-point star, and the start page at the end.
private struct SurahRow: View {
    let surah: SurahInfo
    @Environment(\.locale) private var locale

    var body: some View {
        let arabic = locale.isArabicUI
        HStack(spacing: 12) {
            StarBadge(number: surah.number)
            if arabic {
                // Arabic UI: only the Arabic name.
                VStack(alignment: .leading, spacing: 0) {
                    calligraphy
                    details
                }
                Spacer(minLength: 8)
                if let page = surah.startPage {
                    Text(verbatim: Digits.format(page, locale: locale))
                        .font(.subheadline.monospacedDigit())
                        .foregroundStyle(.secondary)
                        .accessibilityLabel(Text("Page \(page)"))
                }
            } else {
                // Other languages: the transliterated name on the left, the Arabic on the right.
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: surah.nameSimple)
                        .font(.body.weight(.semibold))
                        .foregroundStyle(.primary)
                        .lineLimit(1)
                    details
                }
                Spacer(minLength: 8)
                VStack(alignment: .trailing, spacing: 0) {
                    calligraphy
                    if let page = surah.startPage {
                        Text("Page \(page)")
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(.secondary)
                    }
                }
            }
        }
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }

    /// The font turns "001"..."114" into that surah's calligraphic title.
    @ViewBuilder private var calligraphy: some View {
        if let font = PageFontLoader.surahNamesFont() {
            Text(verbatim: String(format: "%03d", surah.number))
                .font(.custom(font, fixedSize: 34))
                .foregroundStyle(.primary)
                .frame(height: 38)
                .accessibilityLabel(Text(verbatim: surah.nameArabic))
        } else {
            Text(verbatim: surah.nameArabic)
                .font(.title3.weight(.semibold))
                .foregroundStyle(.primary)
        }
    }

    private var details: some View {
        (Text(surah.isMadani ? "Madani" : "Makki")
            + Text(verbatim: " · ")
            + Text("\(surah.versesCount) ayat"))
            .font(.caption)
            .foregroundStyle(.secondary)
            .lineLimit(1)
    }
}

private struct JuzRow: View {
    @Environment(\.locale) private var locale
    let juz: JuzInfo
    let surahName: SurahInfo?

    var body: some View {
        HStack(spacing: 12) {
            StarBadge(number: juz.number)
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
            Text(verbatim: Digits.format(juz.startPage, locale: locale))
                .font(.subheadline.monospacedDigit())
                .foregroundStyle(.secondary)
                .accessibilityLabel(Text("Page \(juz.startPage)"))
        }
        .padding(.vertical, 4)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}

/// The number inside an eight-point star (two overlapping squares), as on mushaf index pages.
private struct StarBadge: View {
    let number: Int
    @Environment(\.locale) private var locale

    var body: some View {
        ZStack {
            ForEach([0.0, 45.0], id: \.self) { angle in
                RoundedRectangle(cornerRadius: 2)
                    .strokeBorder(Color.indexStar, lineWidth: 1.2)
                    .frame(width: 24, height: 24)
                    .rotationEffect(.degrees(angle))
            }
            Text(verbatim: Digits.format(number, locale: locale))
                .font(.caption.monospacedDigit().weight(.semibold))
                .foregroundStyle(.primary)
        }
        .frame(width: 36, height: 36)
    }
}

private extension Color {
    /// Muted gold, lighter in dark mode.
    static let indexStar = Color(UIColor { $0.userInterfaceStyle == .dark
        ? UIColor(red: 0.82, green: 0.70, blue: 0.47, alpha: 1)
        : UIColor(red: 0.54, green: 0.42, blue: 0.18, alpha: 1) })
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
