import SwiftUI

/// First launch: pick a riwayah and download its mushaf. Shown once, while
/// nothing is downloaded; "Later" keeps the offline sample pages.
struct WelcomeDownloadView: View {
    @Environment(PackManager.self) private var packs
    @Environment(AppSettings.self) private var settings
    @Environment(\.dismiss) private var dismiss
    @State private var choice: Riwayah = .hafs

    var body: some View {
        VStack(spacing: 24) {
            VStack(spacing: 10) {
                Image(systemName: "book.closed.fill")
                    .font(.system(size: 44))
                    .foregroundStyle(Color.accentColor)
                Text("Welcome to Quran Hub")
                    .font(.title2.weight(.bold))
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
                    .font(.footnote)
                    .foregroundStyle(.orange)
                    .multilineTextAlignment(.center)
            }

            Spacer(minLength: 0)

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
        }
        .padding(.horizontal, 24)
        .padding(.bottom, 16)
        .task { if packs.manifest == nil { await packs.loadManifest() } }
        .interactiveDismissDisabled(packs.manifest != nil)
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
                    Text(riwayah.localizedName).font(.headline)
                    Text(riwayah == .hafs ? "Madinah mushaf, read in most of the world" : "Madinah mushaf, read in North and West Africa")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.leading)
                }
                Spacer()
                if size > 0 {
                    Text(ByteCountFormatter.string(fromByteCount: Int64(size), countStyle: .file))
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
    }
}
