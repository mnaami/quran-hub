import SwiftUI

/// First launch: pick a riwayah and download its mushaf. Shown once, while
/// nothing is downloaded; "Later" keeps the offline sample pages.
struct WelcomeDownloadView: View {
    @Environment(PackManager.self) private var packs
    @Environment(AppSettings.self) private var settings
    @Environment(\.dismiss) private var dismiss
    @State private var choice: Riwayah = .hafs

    @State private var network = NetworkMonitor.shared
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        // Scrolls when large text needs it; the buttons stay at the bottom.
        ScrollView {
            VStack(spacing: 24) {
                VStack(spacing: 10) {
                    Image("AboutIcon").resizable().scaledToFit().frame(width: 64, height: 64)
                        .clipShape(RoundedRectangle(cornerRadius: 15, style: .continuous))
                        .accessibilityHidden(true)
                    Text("Welcome to Quran Hub")
                        .font(.title2.weight(.bold))
                        .multilineTextAlignment(.center)
                    Text("Choose your mushaf. It downloads once and then works offline.")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                }
                .padding(.top, 28)

                VStack(spacing: 12) {
                    ForEach([Riwayah.hafs, .warsh]) { riwayah in
                        option(riwayah)
                    }
                }

                if packs.isLoadingManifest && packs.manifest == nil {
                    ProgressView()
                } else if packs.manifest == nil {
                    Text("Can't reach the download server. You can download later in Settings › Downloads.")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                    Button("Try again") { Task { await packs.loadManifest() } }
                } else if DownloadSettings.wifiOnly && network.isExpensive {
                    Text("You're on mobile data. Pages you open load now; the rest waits for Wi-Fi.")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                }
            }
            .padding(.horizontal, 24)
            .padding(.bottom, 16)
        }
        .scrollBounceBehavior(.basedOnSize)
        .safeAreaInset(edge: .bottom, spacing: 0) {
            VStack(spacing: 10) {
                Button {
                    settings.riwayah = choice
                    let wanted = packs.packs(for: choice) + packs.packs(for: nil)
                    // The first pages first, then the rest in mushaf order.
                    packs.ensure(page: settings.currentPage(for: choice), riwayah: choice)
                    packs.download(all: wanted)
                    settings.didShowWelcome = true
                    dismiss()
                } label: {
                    Text("Download")
                        .font(.headline)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                }
                .buttonStyle(.borderedProminent)
                .disabled(packs.manifest == nil)

                Button("Later") {
                    settings.didShowWelcome = true
                    dismiss()
                }
                .padding(.vertical, 4)
            }
            .padding(.horizontal, 24)
            .padding(.top, 8)
            .padding(.bottom, 16)
            .frame(maxWidth: .infinity)
            .background(.background)
        }
        .task(id: network.isOnline) { if packs.manifest == nil { await packs.loadManifest() } }
        .interactiveDismissDisabled()
    }

    private func option(_ riwayah: Riwayah) -> some View {
        let size = packs.bytes(for: packs.packs(for: riwayah) + packs.packs(for: nil))
        let selected = choice == riwayah
        return Button {
            withAnimation(.snappy(duration: 0.2)) { choice = riwayah }
        } label: {
            HStack(spacing: 14) {
                Image(systemName: selected ? "checkmark.circle.fill" : "circle")
                    .font(.title3)
                    .foregroundStyle(selected ? Color.accentColor : .secondary)
                VStack(alignment: .leading, spacing: 3) {
                    // Very large text: the size goes under the name instead of squeezing it.
                    Text(riwayah.localizedName).font(.headline)
                    Text(riwayah == .hafs ? "Madinah mushaf, read in most of the world" : "Madinah mushaf, read in North and West Africa")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.leading)
                        .fixedSize(horizontal: false, vertical: true)
                    if size > 0 && typeSize.isAccessibilitySize {
                        Text(FileSize.string(Int64(size))).font(.caption.monospacedDigit()).foregroundStyle(.secondary)
                    }
                }
                Spacer()
                if size > 0 && !typeSize.isAccessibilitySize {
                    Text(FileSize.string(Int64(size)))
                        .font(.subheadline.monospacedDigit())
                        .foregroundStyle(.secondary)
                }
            }
            .padding(16)
            .background(RoundedRectangle(cornerRadius: 16, style: .continuous)
                .fill(selected ? Color.accentColor.opacity(0.1) : Color.secondary.opacity(0.08)))
            .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(selected ? Color.accentColor : .clear, lineWidth: 1.5))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}
