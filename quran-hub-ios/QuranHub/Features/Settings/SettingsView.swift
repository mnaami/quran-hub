import SwiftUI

/// Settings: a short index of topics, each showing its current value; details are one level down.
struct SettingsView: View {
    @Environment(AppSettings.self) private var settings
    @Environment(\.locale) private var locale
    /// Bumped when the root shows again, so the reciter value is re-read after the picker.
    @State private var visits = 0
    /// `-debug.openDownloads 1` (screenshots / UI checks) opens Settings › Downloads;
    /// `-debug.settingsPage <page>` opens another topic.
    @State private var path: [SettingsPage] = {
        if UserDefaults.standard.bool(forKey: "debug.openDownloads") { return [.downloads] }
        if let raw = UserDefaults.standard.string(forKey: "debug.settingsPage"), let page = SettingsPage(rawValue: raw) { return [page] }
        return []
    }()

    var body: some View {
        NavigationStack(path: $path) {
            List {
                let _ = visits
                Section {
                    row(.mushaf, value: Text(settings.riwayah.localizedName))
                    row(.appearance, value: appearanceValue)
                    // Each value is the choice a person looks for on that page, or nothing.
                    row(.reading, value: Text(settings.verticalPages ? "Up and down" : "Sideways"))
                    row(.recitation, value: Recitation.reciter(for: settings.riwayah).map { Text(verbatim: $0.title(locale).name) })
                    row(.numbers, value: numbersValue)
                }
                Section {
                    row(.downloads, value: nil)
                    Button {
                        if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                    } label: {
                        TopicLabel(page: .language, value: Text(verbatim: languageName), showsChevron: true)
                    }
                    .foregroundStyle(.primary)
                    row(.about, value: nil)
                } footer: {
                    Text("Quran Hub is available in Arabic and English.")
                }
            }
            .navigationTitle("Settings")
            .onAppear { visits += 1 }
            .navigationDestination(for: SettingsPage.self) { page in
                switch page {
                case .mushaf: MushafSettingsView()
                case .appearance: AppearanceSettingsView()
                case .reading: ReadingSettingsView()
                case .recitation: RecitationSettingsView()
                case .numbers: NumbersSettingsView()
                case .downloads: DownloadsView()
                case .language: EmptyView() // opens the system Settings app instead
                case .about: AboutView()
                case .sources: SourcesView()
                }
            }
        }
    }

    private func row(_ page: SettingsPage, value: Text?) -> some View {
        NavigationLink(value: page) { TopicLabel(page: page, value: value, showsChevron: false) }
    }

    /// The paper, plus the app appearance when it doesn't follow the system ("Sepia · Dark").
    private var appearanceValue: Text {
        let paper = Text(settings.pageTheme.localizedName)
        return settings.theme == .system ? paper : Text("\(paper) · \(Text(settings.theme.localizedName))")
    }

    private var numbersValue: Text {
        switch settings.digitStyle {
        case .automatic: return Text("Automatic")
        case .arabicIndic: return Text(verbatim: "١٢٣")
        case .western: return Text(verbatim: "123")
        }
    }

    /// The UI language in its own words: "English", "العربية".
    private var languageName: String {
        let code = DigitStyle.uiLanguage
        return Locale(identifier: code).localizedString(forLanguageCode: code)?.localizedCapitalized ?? code
    }
}

enum SettingsPage: String, Hashable {
    case mushaf, appearance, reading, recitation, numbers, downloads, language, about, sources

    var title: LocalizedStringKey {
        switch self {
        case .mushaf: "Mushaf"
        case .appearance: "Appearance"
        case .reading: "Reading"
        case .recitation: "Recitation"
        case .numbers: "Numbers"
        case .downloads: "Downloads"
        case .language: "Language"
        case .about: "About"
        case .sources: "Sources"
        }
    }

    var symbol: String {
        switch self {
        case .mushaf: "book"
        case .appearance: "circle.lefthalf.filled"
        case .reading: "doc.plaintext"
        case .recitation: "waveform"
        case .numbers: "number"
        case .downloads: "arrow.down"
        case .language: "globe"
        case .about: "info"
        case .sources: "books.vertical"
        }
    }

    /// Icon tiles in the app's greens and inks rather than a rainbow.
    var tint: Color {
        switch self {
        case .mushaf: Color(red: 0.114, green: 0.420, blue: 0.322)
        case .appearance: Color(red: 0.431, green: 0.353, blue: 0.235)
        case .reading: Color(red: 0.243, green: 0.431, blue: 0.549)
        case .recitation: Color(red: 0.541, green: 0.310, blue: 0.369)
        case .numbers: Color(red: 0.333, green: 0.376, blue: 0.357)
        case .downloads: Color(red: 0.184, green: 0.498, blue: 0.400)
        case .language: Color(red: 0.294, green: 0.373, blue: 0.541)
        case .about, .sources: Color(red: 0.420, green: 0.447, blue: 0.435)
        }
    }
}

/// Icon tile, topic name and its current value.
private struct TopicLabel: View {
    let page: SettingsPage
    let value: Text?
    let showsChevron: Bool

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: page.symbol)
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 29, height: 29)
                .background(page.tint, in: RoundedRectangle(cornerRadius: 7, style: .continuous))
                .accessibilityHidden(true)
            Text(page.title)
            Spacer(minLength: 8)
            if let value {
                value.foregroundStyle(.secondary).lineLimit(1)
            }
            if showsChevron {
                Image(systemName: "chevron.forward")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(.tertiary)
                    .accessibilityHidden(true)
            }
        }
    }
}

// MARK: - Topic pages

private struct MushafSettingsView: View {
    @Environment(AppSettings.self) private var settings

    var body: some View {
        @Bindable var settings = settings
        Form {
            Section {
                MushafPreview()
            }
            Section {
                Picker("Riwayah", selection: $settings.riwayah) {
                    ForEach(Riwayah.allCases) { riwayah in
                        VStack(alignment: .leading, spacing: 2) {
                            Text(riwayah.localizedName)
                            Text(riwayah == .hafs ? "Hafs from ʿĀṣim" : "Warsh from Nāfiʿ")
                                .font(.footnote).foregroundStyle(.secondary)
                        }
                        .tag(riwayah)
                    }
                }
                .pickerStyle(.inline)
                .labelsHidden()
            } header: {
                Text("Riwayah")
            } footer: {
                if settings.riwayah == .warsh { KFGQPCCredit() }
            }
            Section("Display") {
                Picker("Display", selection: $settings.mode) {
                    ForEach(MushafMode.allCases) { Text($0.localizedName).tag($0) }
                }
                .pickerStyle(.inline)
                .labelsHidden()
            }
        }
        .navigationTitle("Mushaf")
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct AppearanceSettingsView: View {
    @Environment(AppSettings.self) private var settings
    @Environment(\.colorScheme) private var colorScheme
    private var pageStyle: PageStyle { settings.pageTheme.resolved(colorScheme).style }

    var body: some View {
        @Bindable var settings = settings
        Form {
            Section("App") {
                Picker("Appearance", selection: $settings.theme) {
                    ForEach(AppSettings.Theme.allCases) { Text($0.localizedName).tag($0) }
                }
                .pickerStyle(.inline)
                .labelsHidden()
            }
            Section("Paper") {
                PageThemePicker(selection: $settings.pageTheme)
                    .padding(.vertical, 6)
            }
            Section("Surah headers") {
                ForEach(SurahBandStyle.allCases) { design in
                    Button { settings.surahBand = design } label: {
                        HStack(spacing: 12) {
                            VStack(alignment: .leading, spacing: 6) {
                                SurahBandPreview(design: design, style: pageStyle)
                                Text(design.localizedName).font(.subheadline).foregroundStyle(.secondary)
                            }
                            Image(systemName: "checkmark").font(.body.weight(.semibold))
                                .foregroundStyle(Color.accentColor)
                                .opacity(settings.surahBand == design ? 1 : 0)
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(settings.surahBand == design ? .isSelected : [])
                }
            }
        }
        .navigationTitle("Appearance")
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct ReadingSettingsView: View {
    @Environment(AppSettings.self) private var settings

    var body: some View {
        @Bindable var settings = settings
        Form {
            // Each option below carries its own drawing, so no preview on top.
            Section {
                Toggle(isOn: $settings.keepScreenOn) {
                    HStack(spacing: 12) {
                        ReadingToggleIcon(systemName: "sun.max")
                        Text("Keep screen on while reading")
                    }
                }
                Toggle(isOn: $settings.lockPortrait) {
                    HStack(spacing: 12) {
                        ReadingToggleIcon(systemName: "lock.rotation")
                        Text("Lock portrait")
                    }
                }
            } footer: {
                Text("The screen stays on in the reader. After 20 minutes without a touch it may sleep again, unless a recitation is playing.")
            }
            Section("Page turning") {
                ThumbRow("Sideways", "Swipe left or right, like a printed mushaf", selected: !settings.verticalPages) {
                    settings.verticalPages = false
                } thumb: { PageTurnThumb(vertical: false, selected: !settings.verticalPages) }
                ThumbRow("Up and down", "Swipe up for the next page", selected: settings.verticalPages) {
                    settings.verticalPages = true
                } thumb: { PageTurnThumb(vertical: true, selected: settings.verticalPages) }
            }
            Section("Ayah long-press") {
                ThumbRow("Ayah card", "The ayah, play and quick actions, with the start of the tafsir",
                         selected: settings.ayahSheetStyle == .card) {
                    settings.ayahSheetStyle = .card
                } thumb: { AyahSheetThumb(style: .card) }
                ThumbRow("Study sheet", "Opens on the tafsir; swipe between ayahs",
                         selected: settings.ayahSheetStyle == .study) {
                    settings.ayahSheetStyle = .study
                } thumb: { AyahSheetThumb(style: .study) }
                ThumbRow("Inline menu", "A small menu beside the ayah; the tafsir opens on its own",
                         selected: settings.ayahSheetStyle == .lift) {
                    settings.ayahSheetStyle = .lift
                } thumb: { AyahSheetThumb(style: .lift) }
            }
            Section("Page progress style") {
                ForEach(PageProgressStyle.allCases) { style in
                    Button { settings.progressStyle = style } label: {
                        HStack(spacing: 12) {
                            VStack(alignment: .leading, spacing: 6) {
                                ProgressStrip(style: style)
                                Text(style.localizedName).font(.subheadline).foregroundStyle(.secondary)
                            }
                            Image(systemName: "checkmark").font(.body.weight(.semibold))
                                .foregroundStyle(Color.accentColor)
                                .opacity(settings.progressStyle == style ? 1 : 0)
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(settings.progressStyle == style ? .isSelected : [])
                }
            }
        }
        .navigationTitle("Reading")
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// A choice with a small drawing of the option at the start.
private struct ThumbRow<Thumb: View>: View {
    let title: LocalizedStringKey
    let subtitle: LocalizedStringKey
    let selected: Bool
    let action: () -> Void
    @ViewBuilder let thumb: Thumb

    init(_ title: LocalizedStringKey, _ subtitle: LocalizedStringKey, selected: Bool,
         action: @escaping () -> Void, @ViewBuilder thumb: () -> Thumb) {
        self.title = title
        self.subtitle = subtitle
        self.selected = selected
        self.action = action
        self.thumb = thumb()
    }

    var body: some View {
        Button(action: action) {
            HStack(spacing: 12) {
                thumb
                VStack(alignment: .leading, spacing: 2) {
                    Text(title)
                    Text(subtitle).font(.footnote).foregroundStyle(.secondary)
                }
                Spacer(minLength: 0)
                Image(systemName: "checkmark").font(.body.weight(.semibold))
                    .foregroundStyle(Color.accentColor)
                    .opacity(selected ? 1 : 0)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

private struct RecitationSettingsView: View {
    @Environment(AppSettings.self) private var settings
    @State private var pickerVisits = 0
    @State private var player = RecitationPlayer.shared
    @AppStorage(DownloadSettings.keepPlayedKey) private var keepPlayed = true

    var body: some View {
        @Bindable var settings = settings
        Form {
            Section {
                // Re-read when coming back from the picker.
                NavigationLink { ReciterPickerView(riwayah: settings.riwayah) } label: {
                    ReciterSummary(reciter: Recitation.reciter(for: settings.riwayah)).id(pickerVisits)
                }
                .onAppear { pickerVisits += 1 }
            } header: {
                Text("Reciter") + Text(verbatim: " · ") + Text(settings.riwayah.localizedName)
            }
            Section("Speed") {
                SpeedControl(rate: Binding(get: { player.rate }, set: { player.rate = $0 }))
            }
            Section {
                Toggle("Follow page when I swipe", isOn: $settings.audioFollowsSwipes)
                RecitationPreview()
            } footer: {
                Text("While reciting, turning to another page starts from that page's first ayah.")
            }
            Section {
                Toggle("Keep played audio", isOn: $keepPlayed)
            } footer: {
                Text("Ayat you listen to are saved on this phone for offline listening. You can delete them in Downloads.")
            }
        }
        .navigationTitle("Recitation")
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct NumbersSettingsView: View {
    @Environment(AppSettings.self) private var settings

    var body: some View {
        @Bindable var settings = settings
        Form {
            Section {
                NumbersPreview()
            }
            Section {
                Picker("Numbers", selection: $settings.digitStyle) {
                    ForEach(DigitStyle.allCases) { style in
                        VStack(alignment: .leading, spacing: 2) {
                            Text(style.localizedName)
                            if style == .automatic {
                                Text("Follows the app language").font(.footnote).foregroundStyle(.secondary)
                            }
                        }
                        .tag(style)
                    }
                }
                .pickerStyle(.inline)
                .labelsHidden()
            } footer: {
                Text("Numbers drawn by the app, such as page and juz. Ayah markers come from the Mushaf font.")
            }
        }
        .navigationTitle("Numbers")
        .navigationBarTitleDisplayMode(.inline)
    }
}

#Preview {
    SettingsView().environment(AppSettings()).environment(PackManager.shared)
}

/// Page theme swatches: each one a tiny page in its colours, with the name under it.
struct PageThemePicker: View {
    @Binding var selection: PageTheme
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        HStack(spacing: 10) {
            ForEach(PageTheme.allCases) { theme in
                let style = theme.resolved(colorScheme).style
                Button {
                    withAnimation(.easeInOut(duration: 0.2)) { selection = theme }
                } label: {
                    VStack(spacing: 6) {
                        ZStack {
                            RoundedRectangle(cornerRadius: 8, style: .continuous).fill(style.background)
                            VStack(spacing: 3) {
                                Text(verbatim: "بِسْمِ ٱللَّهِ").font(.system(size: 11, weight: .medium))
                                ForEach(0..<3, id: \.self) { _ in
                                    Capsule().fill(style.inkColor.opacity(0.55)).frame(height: 2)
                                }
                            }
                            .foregroundStyle(style.inkColor)
                            .padding(7)
                            if theme == .automatic {
                                // Half sepia, half night.
                                RoundedRectangle(cornerRadius: 8, style: .continuous)
                                    .fill(PageStyle.of(colorScheme == .dark ? .sepia : .night).background)
                                    .mask(alignment: .trailing) { Rectangle().frame(width: 23) }
                                    .opacity(0.9)
                            }
                        }
                        .frame(width: 46, height: 60)
                        .overlay {
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .strokeBorder(selection == theme ? Color.accentColor : Color.secondary.opacity(0.3),
                                              lineWidth: selection == theme ? 2.5 : 0.8)
                        }
                        Text(theme.localizedName)
                            .font(.caption2)
                            .foregroundStyle(selection == theme ? Color.accentColor : .secondary)
                            .lineLimit(1)
                            .minimumScaleFactor(0.7)
                    }
                    .frame(maxWidth: .infinity)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Text(theme.localizedName))
                .accessibilityAddTraits(selection == theme ? .isSelected : [])
            }
        }
    }
}
