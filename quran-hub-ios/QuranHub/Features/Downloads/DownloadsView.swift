import SwiftUI

/// Settings › Downloads: per-pack size, progress, download / cancel / delete,
/// "download all" per riwayah, updates and storage used.
struct DownloadsView: View {
    @Environment(PackManager.self) private var packs
    @Environment(\.locale) private var locale
    @State private var showsFonts = false
    @State private var confirmDelete: Riwayah?

    var body: some View {
        @Bindable var packs = packs
        List {
            if let error = packs.manifestError, packs.manifest == nil {
                Section {
                    Label {
                        VStack(alignment: .leading, spacing: 4) {
                            Text("Can't reach the download server")
                            Text(verbatim: error).font(.caption).foregroundStyle(.secondary)
                        }
                    } icon: { Image(systemName: "wifi.exclamationmark").foregroundStyle(.orange) }
                    Button("Try again") { Task { await packs.loadManifest() } }
                }
            }

            if !packs.updatesAvailable.isEmpty {
                Section {
                    Button {
                        packs.download(all: packs.updatesAvailable)
                    } label: {
                        Label("Update all (\(byteString(packs.bytes(for: packs.updatesAvailable))))",
                              systemImage: "arrow.triangle.2.circlepath")
                    }
                }
            }

            ForEach([Riwayah.hafs, .warsh]) { riwayah in
                riwayahSection(riwayah)
            }

            ForEach([Riwayah.hafs, .warsh]) { riwayah in
                AudioDownloadsSection(riwayah: riwayah)
            }

            if let core = packs.packs.first(where: { $0.kind == "core" }) {
                Section {
                    PackRow(pack: core)
                } header: { Text("Shared") }
            }

            Section {
                LabeledContent("Used", value: byteString(packs.storage.usedBytes))
                #if DEBUG
                TextField("Manifest URL", text: $packs.manifestURL)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .keyboardType(.URL)
                    .font(.footnote.monospaced())
                    .onSubmit { Task { await packs.loadManifest() } }
                #endif
            } header: {
                Text("Storage")
            } footer: {
                Text("Pages 1-3 are always available offline. Downloads continue in the background.")
            }
        }
        .navigationTitle("Downloads")
        .refreshable { await packs.loadManifest() }
        .task { await packs.loadManifest() }
        .confirmationDialog("Delete downloaded pages?", isPresented: Binding(
            get: { confirmDelete != nil }, set: { if !$0 { confirmDelete = nil } }), titleVisibility: .visible
        ) {
            Button("Delete", role: .destructive) {
                if let r = confirmDelete { packs.deleteAll(riwayah: r) }
                confirmDelete = nil
            }
        } message: {
            Text("You can download them again at any time.")
        }
    }

    @ViewBuilder
    private func riwayahSection(_ riwayah: Riwayah) -> some View {
        let all = packs.packs(for: riwayah)
        if !all.isEmpty {
            let missing = all.filter { packs.needsDownload($0.id) }
            let installed = all.filter { packs.isInstalled($0.id) }
            let busy = all.filter { packs.state(of: $0.id).isBusy }
            let fonts = all.filter { $0.kind == "fonts" }
            Section {
                if !missing.isEmpty {
                    Button {
                        packs.download(all: missing)
                    } label: {
                        Label("Download all (\(byteString(packs.bytes(for: missing))))", systemImage: "arrow.down.circle")
                    }
                }
                if !busy.isEmpty {
                    Button(role: .destructive) {
                        busy.forEach { packs.cancel($0.id) }
                    } label: { Label("Cancel downloads", systemImage: "xmark.circle") }
                }
                ForEach(all.filter { $0.kind != "fonts" }) { PackRow(pack: $0) }
                if !fonts.isEmpty {
                    DisclosureGroup(isExpanded: $showsFonts) {
                        ForEach(fonts) { PackRow(pack: $0) }
                    } label: {
                        HStack {
                            Text("Page fonts")
                            Spacer()
                            Text(verbatim: "\(Digits.format(fonts.filter { packs.isInstalled($0.id) }.count, locale: locale))/\(Digits.format(fonts.count, locale: locale))")
                                .foregroundStyle(.secondary)
                                .monospacedDigit()
                        }
                    }
                }
                if !installed.isEmpty {
                    Button("Delete \(riwayah == .hafs ? String(localized: "Hafs") : String(localized: "Warsh")) downloads", role: .destructive) {
                        confirmDelete = riwayah
                    }
                }
            } header: {
                Text(riwayah.localizedName)
            } footer: {
                Text("\(byteString(packs.bytes(for: all))) in total")
            }
        }
    }

    private func byteString(_ bytes: Int) -> String {
        ByteCountFormatter.string(fromByteCount: Int64(bytes), countStyle: .file)
    }
}

/// One pack: title, size, and a single action control showing its state.
struct PackRow: View {
    let pack: PackInfo
    @Environment(PackManager.self) private var packs
    @Environment(\.locale) private var locale

    var body: some View {
        let state = packs.state(of: pack.id)
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: title)
                Text(subtitle(state))
                    .font(.caption)
                    .foregroundStyle(isFailed(state) ? Color.orange : .secondary)
                    .monospacedDigit()
            }
            Spacer()
            control(state)
        }
        .contentShape(Rectangle())
        .swipeActions {
            if packs.isInstalled(pack.id) {
                Button("Delete", role: .destructive) { packs.delete(pack.id) }
            }
        }
    }

    private var title: String {
        locale.language.languageCode?.identifier == "ar" ? pack.titleAr : pack.title
    }

    private func subtitle(_ state: PackManager.State) -> LocalizedStringKey {
        let size = ByteCountFormatter.string(fromByteCount: Int64(pack.size), countStyle: .file)
        switch state {
        case .notInstalled: return "\(size)"
        case .queued: return "Waiting…"
        case .downloading(let f): return "\(Int(f * 100))% of \(size)"
        case .installing: return "Installing…"
        case .installed: return "Downloaded"
        case .updateAvailable: return "Update available · \(size)"
        case .failed(let message): return "Failed: \(message)"
        }
    }

    private func isFailed(_ state: PackManager.State) -> Bool {
        if case .failed = state { return true }
        return false
    }

    @ViewBuilder
    private func control(_ state: PackManager.State) -> some View {
        switch state {
        case .notInstalled, .failed:
            Button { packs.download(pack.id) } label: {
                Image(systemName: isFailed(state) ? "arrow.clockwise.circle" : "arrow.down.circle")
            }
            .accessibilityLabel(Text("Download"))
        case .updateAvailable:
            Button { packs.download(pack.id) } label: { Image(systemName: "arrow.triangle.2.circlepath.circle") }
                .accessibilityLabel(Text("Update"))
        case .queued, .downloading, .installing:
            Button { packs.cancel(pack.id) } label: {
                ZStack {
                    Circle().stroke(.secondary.opacity(0.25), lineWidth: 2.5)
                    Circle()
                        .trim(from: 0, to: progress(state))
                        .stroke(Color.accentColor, style: StrokeStyle(lineWidth: 2.5, lineCap: .round))
                        .rotationEffect(.degrees(-90))
                        .animation(.easeOut(duration: 0.2), value: progress(state))
                    Image(systemName: "stop.fill").font(.system(size: 8))
                }
                .frame(width: 22, height: 22)
            }
            .accessibilityLabel(Text("Cancel"))
        case .installed:
            Image(systemName: "checkmark.circle.fill")
                .foregroundStyle(.green)
                .accessibilityLabel(Text("Downloaded"))
        }
    }

    private func progress(_ state: PackManager.State) -> Double {
        if case .downloading(let f) = state { return max(f, 0.02) }
        if case .installing = state { return 1 }
        return 0.02
    }
}
