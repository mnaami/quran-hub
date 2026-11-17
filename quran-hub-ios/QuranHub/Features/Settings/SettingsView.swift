import SwiftUI

struct SettingsView: View {
    @Environment(AppSettings.self) private var settings

    var body: some View {
        @Bindable var settings = settings

        NavigationStack {
            Form {
                Section("Mushaf") {
                    Picker("Riwayah", selection: $settings.riwayah) {
                        ForEach(Riwayah.allCases) { Text($0.localizedName).tag($0) }
                    }
                    Picker("Display", selection: $settings.mode) {
                        ForEach(MushafMode.allCases) { Text($0.localizedName).tag($0) }
                    }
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
        }
    }
}

#Preview {
    SettingsView().environment(AppSettings())
}
