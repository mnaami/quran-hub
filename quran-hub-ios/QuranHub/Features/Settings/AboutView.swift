import SwiftUI

/// Settings › About: the app, its version, what it does with your data, and where its texts and recitations come from.
struct AboutView: View {
    var body: some View {
        Form {
            Section {
                VStack(spacing: 10) {
                    Image("AboutIcon")
                        .resizable()
                        .scaledToFit()
                        .frame(width: 76, height: 76)
                        .clipShape(RoundedRectangle(cornerRadius: 17, style: .continuous))
                        .overlay {
                            RoundedRectangle(cornerRadius: 17, style: .continuous)
                                .strokeBorder(Color.primary.opacity(0.08), lineWidth: 0.5)
                        }
                        .accessibilityHidden(true)
                    Text(verbatim: Self.appName)
                        .font(.title2.weight(.semibold))
                    Text("Version \(Self.version) (\(Self.build))")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .textSelection(.enabled)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 8)
                .listRowBackground(Color.clear)
            } footer: {
                Text("A free Quran app in Hafs and Warsh, with no ads and no account.")
                    .frame(maxWidth: .infinity)
                    .multilineTextAlignment(.center)
            }
            Section {
                NavigationLink(value: SettingsPage.sources) {
                    Text("Sources and credits")
                }
            } footer: {
                Text("The mushaf texts and fonts, tafsir books and recitations, and who they come from.")
            }
            Section {
                Text("Quran Hub has no accounts, ads or tracking. Your bookmarks, reading position and settings stay on this device. Mushaf packs and recitations are downloaded only when you ask for them.")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .padding(.vertical, 2)
            } header: {
                Text("Privacy")
            }
        }
        .navigationTitle("About")
        .navigationBarTitleDisplayMode(.inline)
    }

    static var appName: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleDisplayName") as? String ?? "Quran Hub"
    }
    static var version: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "—"
    }
    static var build: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "—"
    }
}

#Preview {
    NavigationStack { AboutView() }
}
