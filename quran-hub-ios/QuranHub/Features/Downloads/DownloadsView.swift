import SwiftUI

/// Settings › Downloads: two short groups, the Mushaf (Hafs, Warsh) and Recitations
/// (downloaded reciters, then "All reciters"); each opens its own page. Storage at the end.
struct DownloadsView: View {
    @Environment(PackManager.self) private var packs
    @Environment(\.locale) private var locale
    @State private var downloads = AudioDownloads.shared
    @AppStorage(DownloadSettings.wifiOnlyKey) private var wifiOnly = true

    var body: some View {
        @Bindable var packs = packs
        let _ = downloads.revision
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

            Section {
                Toggle("Download over Wi-Fi only", isOn: $wifiOnly)
                    .onChange(of: wifiOnly) { _, value in
                        DownloadSettings.wifiOnly = value
                        AudioDownloads.shared.applyNetworkSetting()
                        packs.applyNetworkSetting()
                    }
            } footer: {
                Text("Applies to reciters and mushaf packs. A page or tafsir you have open still loads on mobile data.")
            }

            Section("Mushaf") {
                ForEach([Riwayah.hafs, .warsh]) { riwayah in
                    if !packs.packs(for: riwayah).isEmpty {
                        NavigationLink {
                            MushafPacksView(riwayah: riwayah)
                        } label: {
                            mushafRow(riwayah)
                        }
                    }
                }
            }

            Section {
                ForEach(Reciters.all.filter(Self.isOnPhone)) { reciter in
                    NavigationLink { ReciterDownloadsView(reciter: reciter) } label: { ReciterRow(reciter: reciter) }
                }
                NavigationLink {
                    AllRecitersView()
                } label: {
                    LabeledContent {
                        Text(verbatim: Digits.format(Reciters.all.count, locale: locale))
                    } label: {
                        Text("All reciters").foregroundStyle(Color.accentColor)
                    }
                }
            } header: {
                Text("Recitations")
            } footer: {
                Text("Ayat that aren't downloaded are streamed.")
            }

            Section {
                LabeledContent("Used", value: byteString(packs.storage.usedBytes))
                if let core = packs.packs.first(where: { $0.kind == "core" }) {
                    PackRow(pack: core)
                }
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
    }

    /// Reciters with files on the phone or a download running.
    @MainActor static func isOnPhone(_ reciter: Reciter) -> Bool {
        AudioDownloads.shared.job(reciter, surah: nil) != nil || AudioFiles.bytesUsed(reciter) > 0
    }

    /// "Hafs" with "Pages and fonts · 131 MB" / "Downloading…" / "Not downloaded · 131 MB" and a state mark.
    private func mushafRow(_ riwayah: Riwayah) -> some View {
        let all = packs.packs(for: riwayah)
        let missing = all.filter { packs.needsDownload($0.id) }
        let busy = all.contains { packs.state(of: $0.id).isBusy }
        let size = byteString(packs.bytes(for: all))
        return HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(riwayah.localizedName)
                Group {
                    if busy { Text("Downloading…") }
                    else if missing.isEmpty { Text("Downloaded · \(size)") }
                    else if missing.count == all.count { Text("Not downloaded · \(size)") }
                    else { Text("Partly downloaded · \(size)") }
                }
                .font(.caption).foregroundStyle(.secondary).monospacedDigit()
            }
            Spacer()
            if missing.isEmpty && !busy {
                Image(systemName: "checkmark.circle.fill").foregroundStyle(.green).accessibilityLabel(Text("Downloaded"))
            }
        }
    }

    private func byteString(_ bytes: Int) -> String {
        ByteCountFormatter.string(fromByteCount: Int64(bytes), countStyle: .file)
    }
}

/// Downloads › Hafs / Warsh: download all, cancel, the packs, page fonts and delete.
struct MushafPacksView: View {
    let riwayah: Riwayah
    @Environment(PackManager.self) private var packs
    @Environment(\.locale) private var locale
    @State private var showsFonts = false
    @State private var confirmDelete = false

    var body: some View {
        let all = packs.packs(for: riwayah)
        let missing = all.filter { packs.needsDownload($0.id) }
        let installed = all.filter { packs.isInstalled($0.id) }
        let busy = all.filter { packs.state(of: $0.id).isBusy }
        let fonts = all.filter { $0.kind == "fonts" }
        List {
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
            } footer: {
                Text("\(byteString(packs.bytes(for: all))) in total")
            }
            if !installed.isEmpty {
                Section {
                    Button("Delete \(riwayah == .hafs ? String(localized: "Hafs") : String(localized: "Warsh")) downloads", role: .destructive) {
                        confirmDelete = true
                    }
                }
            }
        }
        .navigationTitle(Text(riwayah.localizedName))
        .navigationBarTitleDisplayMode(.inline)
        .confirmationDialog("Delete downloaded pages?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Delete", role: .destructive) { packs.deleteAll(riwayah: riwayah) }
        } message: {
            Text("You can download them again at any time.")
        }
    }

    private func byteString(_ bytes: Int) -> String {
        ByteCountFormatter.string(fromByteCount: Int64(bytes), countStyle: .file)
    }
}

/// Downloads › All reciters: searchable; the ones on the phone first, then Hafs and Warsh.
struct AllRecitersView: View {
    @Environment(\.locale) private var locale
    @State private var downloads = AudioDownloads.shared
    @State private var query = ""

    var body: some View {
        let _ = downloads.revision
        // Arabic or English, ignoring harakat, hamza seats and spelling variants.
        let matches = ReciterSearch.filter(Reciters.all, query: query)
        let onPhone = matches.filter(DownloadsView.isOnPhone)
        List {
            if !onPhone.isEmpty {
                Section("On this phone") { rows(onPhone) }
            }
            ForEach([Riwayah.hafs, .warsh]) { riwayah in
                let rest = matches.filter { $0.riwayah == riwayah && !onPhone.contains($0) }
                if !rest.isEmpty {
                    Section { rows(rest) } header: { Text(riwayah.localizedName) }
                }
            }
        }
        .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: Text("Search reciters"))
        .navigationTitle("Reciters")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func rows(_ reciters: [Reciter]) -> some View {
        ForEach(reciters) { reciter in
            NavigationLink { ReciterDownloadsView(reciter: reciter) } label: { ReciterRow(reciter: reciter) }
        }
    }
}

/// Reciter name, with "Downloading · 45%" or the space used underneath when there is any.
struct ReciterRow: View {
    let reciter: Reciter
    @Environment(\.locale) private var locale
    @State private var downloads = AudioDownloads.shared

    var body: some View {
        let _ = downloads.revision
        let bytes = AudioFiles.bytesUsed(reciter)
        VStack(alignment: .leading, spacing: 2) {
            Text(verbatim: reciter.name(locale))
            if let job = downloads.job(reciter, surah: nil) {
                Text("Downloading · \(Int(job.fraction * 100))%").font(.caption).foregroundStyle(.secondary).monospacedDigit()
            } else if bytes > 0 {
                Text(verbatim: ByteCountFormatter.string(fromByteCount: bytes, countStyle: .file))
                    .font(.caption).foregroundStyle(.secondary).monospacedDigit()
            }
        }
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
            // Core holds what the app needs to run, so it has no delete.
            if packs.isInstalled(pack.id) && pack.kind != "core" {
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
