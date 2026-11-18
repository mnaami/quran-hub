import SwiftUI

struct SettingsView: View {
    @Environment(AppSettings.self) private var settings
    /// `-debug.openDownloads 1` (screenshots / UI checks) opens Settings › Downloads.
    @State private var path: [String] = UserDefaults.standard.bool(forKey: "debug.openDownloads") ? ["downloads"] : []

    var body: some View {
        @Bindable var settings = settings

        NavigationStack(path: $path) {
            Form {
                Section("Mushaf") {
                    Picker("Riwayah", selection: $settings.riwayah) {
                        ForEach(Riwayah.allCases) { Text($0.localizedName).tag($0) }
                    }
                    Picker("Display", selection: $settings.mode) {
                        ForEach(MushafMode.allCases) { Text($0.localizedName).tag($0) }
                    }
                }
                Section {
                    NavigationLink(value: "downloads") {
                        Label("Downloads", systemImage: "arrow.down.circle")
                    }
                }
                Section {
                    Toggle("Keep screen on while reading", isOn: $settings.keepScreenOn)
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
                    Picker("Theme", selection: $settings.theme) {
                        ForEach(AppSettings.Theme.allCases) { Text($0.localizedName).tag($0) }
                    }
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
            }
            .navigationTitle("Settings")
            .navigationDestination(for: String.self) { _ in DownloadsView() }
        }
    }
}

#Preview {
    SettingsView().environment(AppSettings()).environment(PackManager.shared)
}
