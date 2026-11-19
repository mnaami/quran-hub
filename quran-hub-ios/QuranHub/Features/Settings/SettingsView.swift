import SwiftUI

struct SettingsView: View {
    @Environment(AppSettings.self) private var settings
    /// `-debug.openDownloads 1` (screenshots / UI checks) opens Settings › Downloads.
    @State private var path: [String] = UserDefaults.standard.bool(forKey: "debug.openDownloads") ? ["downloads"] : []

    var body: some View {
        @Bindable var settings = settings

        NavigationStack(path: $path) {
            Form {
                Section {
                    Picker("Riwayah", selection: $settings.riwayah) {
                        ForEach(Riwayah.allCases) { Text($0.localizedName).tag($0) }
                    }
                    Picker("Display", selection: $settings.mode) {
                        ForEach(MushafMode.allCases) { Text($0.localizedName).tag($0) }
                    }
                } header: {
                    Text("Mushaf")
                } footer: {
                    if settings.riwayah == .warsh { KFGQPCCredit() }
                }
                Section {
                    NavigationLink(value: "downloads") {
                        Label("Downloads", systemImage: "arrow.down.circle")
                    }
                }
                Section {
                    Toggle("Keep screen on while reading", isOn: $settings.keepScreenOn)
                    Toggle("Lock portrait", isOn: $settings.lockPortrait)
                } header: {
                    Text("Reading")
                } footer: {
                    Text("The screen stays on in the reader. After 20 minutes without a touch it may sleep again, unless a recitation is playing.")
                }
                Section {
                    Toggle("Follow page when I swipe", isOn: $settings.audioFollowsSwipes)
                } header: {
                    Text("Audio")
                } footer: {
                    Text("While reciting, turning to another page starts from that page's first ayah.")
                }
                Section("Appearance") {
                    Picker("Appearance", selection: $settings.theme) {
                        ForEach(AppSettings.Theme.allCases) { Text($0.localizedName).tag($0) }
                    }
                    VStack(alignment: .leading, spacing: 10) {
                        Text("Page")
                        PageThemePicker(selection: $settings.pageTheme)
                    }
                    .padding(.vertical, 4)
                    Picker("Numbers", selection: $settings.digitStyle) {
                        ForEach(DigitStyle.allCases) { Text($0.localizedName).tag($0) }
                    }
                    Picker("Page progress style", selection: $settings.progressStyle) {
                        ForEach(PageProgressStyle.allCases) { Text($0.localizedName).tag($0) }
                    }
                }
                Section {
                    Button("Change app language") {
                        if let url = URL(string: UIApplication.openSettingsURLString) {
                            UIApplication.shared.open(url)
                        }
                    }
                } footer: {
                    Text("Quran Hub is available in Arabic and English.")
                }
                Section {
                    NavigationLink(value: "sources") {
                        Label("Sources", systemImage: "info.circle")
                    }
                }
            }
            .navigationTitle("Settings")
            .navigationDestination(for: String.self) { route in
                if route == "sources" { SourcesView() } else { DownloadsView() }
            }
        }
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
