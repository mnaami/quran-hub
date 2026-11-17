import Foundation
import Observation
import SwiftUI

/// Downloads a reciter's per-ayah files for offline playback (a surah or the whole mushaf).
/// Files go straight from the reciter's server into AudioFiles; nothing is repackaged,
/// since the recordings may not be redistributed through our pack server (see audio-sources.md).
@MainActor
@Observable
final class AudioDownloads {
    static let shared = AudioDownloads()

    struct Job: Equatable {
        var done: Int
        var total: Int
        var failed = 0
        var fraction: Double { total == 0 ? 1 : Double(done) / Double(total) }
    }

    /// Running jobs by "reciter/surah" ("reciter/all" for the whole mushaf).
    private(set) var jobs: [String: Job] = [:]
    /// Bumped when files change, so views re-read sizes.
    private(set) var revision = 0
    private var tasks: [String: Task<Void, Never>] = [:]

    static func key(_ reciter: Reciter, surah: Int?) -> String { "\(reciter.id)/\(surah.map(String.init) ?? "all")" }

    func job(_ reciter: Reciter, surah: Int?) -> Job? { jobs[Self.key(reciter, surah: surah)] }

    /// Files of `surah` (ayat 1...count), after the reciter's file map.
    static func files(_ reciter: Reciter, surah: Int, count: Int) -> [String] {
        var seen = Set<String>()
        return (1...max(count, 1)).map { reciter.fileName(.ayah(AyahRef(surah: surah, ayah: $0))) }.filter { seen.insert($0).inserted }
    }

    func isDownloaded(_ reciter: Reciter, surah: Int, count: Int) -> Bool {
        let folder = AudioFiles.folder(reciter)
        return Self.files(reciter, surah: surah, count: count).allSatisfy {
            FileManager.default.fileExists(atPath: folder.appending(path: $0).path)
        }
    }

    func downloadedSurahs(_ reciter: Reciter, counts: [(surah: Int, count: Int)]) -> Int {
        counts.filter { isDownloaded(reciter, surah: $0.surah, count: $0.count) }.count
    }

    /// Download `surahs` (number, ayah count); `surah` nil labels it as the whole mushaf.
    func download(_ reciter: Reciter, surahs: [(surah: Int, count: Int)], label surah: Int?) {
        let key = Self.key(reciter, surah: surah)
        guard tasks[key] == nil else { return }
        let folder = AudioFiles.folder(reciter)
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        var files = surahs.flatMap { Self.files(reciter, surah: $0.surah, count: $0.count) }
        if let basmala = reciter.basmalaFile, !files.contains(basmala) { files.append(basmala) }
        files = files.filter { !FileManager.default.fileExists(atPath: folder.appending(path: $0).path) }
        jobs[key] = Job(done: 0, total: files.count)
        let base = reciter.baseURL
        tasks[key] = Task {
            await withTaskGroup(of: Bool.self) { group in
                var pending = files[...]
                // Four files at a time.
                for _ in 0..<4 {
                    guard let file = pending.popFirst() else { break }
                    group.addTask { await Self.fetch(base.appending(path: file), to: folder.appending(path: file)) }
                }
                for await ok in group {
                    if Task.isCancelled { group.cancelAll(); break }
                    jobs[key]?.done += 1
                    if !ok { jobs[key]?.failed += 1 }
                    if let file = pending.popFirst() {
                        group.addTask { await Self.fetch(base.appending(path: file), to: folder.appending(path: file)) }
                    }
                }
            }
            tasks[key] = nil
            jobs[key] = nil
            revision += 1
        }
    }

    func cancel(_ reciter: Reciter, surah: Int?) {
        let key = Self.key(reciter, surah: surah)
        tasks[key]?.cancel()
        tasks[key] = nil
        jobs[key] = nil
        revision += 1
    }

    func delete(_ reciter: Reciter, surah: Int? = nil, count: Int = 0) {
        let folder = AudioFiles.folder(reciter)
        if let surah {
            for file in Self.files(reciter, surah: surah, count: count) {
                try? FileManager.default.removeItem(at: folder.appending(path: file))
            }
        } else {
            try? FileManager.default.removeItem(at: folder)
        }
        revision += 1
    }

    private nonisolated static func fetch(_ url: URL, to destination: URL) async -> Bool {
        do {
            let (temp, response) = try await URLSession.shared.download(from: url)
            guard (response as? HTTPURLResponse)?.statusCode == 200 else { return false }
            try? FileManager.default.removeItem(at: destination)
            try FileManager.default.moveItem(at: temp, to: destination)
            return true
        } catch {
            return false
        }
    }
}

/// Settings › Downloads › Audio: one row per reciter of the current riwayah.
struct AudioDownloadsSection: View {
    let riwayah: Riwayah
    @Environment(\.locale) private var locale
    @State private var downloads = AudioDownloads.shared

    var body: some View {
        let reciters = Reciters.for(riwayah)
        if !reciters.isEmpty {
            Section {
                ForEach(reciters) { reciter in
                    NavigationLink {
                        ReciterDownloadsView(reciter: reciter)
                    } label: {
                        LabeledContent {
                            let _ = downloads.revision
                            let bytes = AudioFiles.bytesUsed(reciter)
                            if let job = downloads.job(reciter, surah: nil) {
                                ProgressView(value: job.fraction).frame(width: 60)
                            } else if bytes > 0 {
                                Text(audioBytes(bytes))
                            }
                        } label: {
                            Text(verbatim: reciter.name(locale))
                        }
                    }
                }
            } header: {
                Text("Audio") + Text(verbatim: " · ") + Text(riwayah.localizedName)
            } footer: {
                Text("Ayat that aren't downloaded are streamed.")
            }
        }
    }
}

/// One reciter: download everything or single surahs; delete; storage used.
struct ReciterDownloadsView: View {
    let reciter: Reciter
    @Environment(\.locale) private var locale
    @State private var downloads = AudioDownloads.shared
    @State private var confirmDelete = false

    private var surahs: [SurahInfo] { Mushaf.store(for: reciter.riwayah)?.surahs.sorted { $0.number < $1.number } ?? [] }
    private var counts: [(surah: Int, count: Int)] { surahs.map { ($0.number, $0.versesCount) } }

    var body: some View {
        let _ = downloads.revision
        List {
            Section {
                if let job = downloads.job(reciter, surah: nil) {
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text("Downloading all surahs")
                            Spacer()
                            Button("Cancel") { downloads.cancel(reciter, surah: nil) }
                        }
                        ProgressView(value: job.fraction)
                        Text("\(job.done) of \(job.total) ayat").font(.caption).foregroundStyle(.secondary)
                    }
                } else {
                    Button {
                        downloads.download(reciter, surahs: counts, label: nil)
                    } label: {
                        Label("Download all surahs", systemImage: "arrow.down.circle")
                    }
                }
                LabeledContent("Used", value: audioBytes(AudioFiles.bytesUsed(reciter)))
                if AudioFiles.bytesUsed(reciter) > 0 {
                    Button("Delete downloads", role: .destructive) { confirmDelete = true }
                }
            } footer: {
                if let kbps = reciter.bitrateKbps {
                    // About 20 hours of murattal recitation in all.
                    let total: Int64 = Int64(kbps) * 1000 / 8 * 3600 * 20
                    Text("About \(audioBytes(total)) for the whole Quran at \(kbps) kbps.")
                }
            }
            Section("Surahs") {
                ForEach(surahs) { surah in
                    surahRow(surah)
                }
            }
        }
        .navigationTitle(Text(verbatim: reciter.name(locale)))
        .navigationBarTitleDisplayMode(.inline)
        .confirmationDialog("Delete this reciter's downloads?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Delete", role: .destructive) { downloads.delete(reciter) }
        }
    }

    private func surahRow(_ surah: SurahInfo) -> some View {
        HStack {
            Text(verbatim: "\(Digits.format(surah.number, locale: locale)). \(surah.displayName(locale))")
            Spacer()
            if let job = downloads.job(reciter, surah: surah.number) {
                ProgressView(value: job.fraction).frame(width: 60)
                Button { downloads.cancel(reciter, surah: surah.number) } label: { Image(systemName: "xmark.circle") }
                    .accessibilityLabel(Text("Cancel"))
            } else if downloads.isDownloaded(reciter, surah: surah.number, count: surah.versesCount) {
                Image(systemName: "checkmark.circle.fill").foregroundStyle(.green)
                    .accessibilityLabel(Text("Downloaded"))
            } else {
                Button {
                    downloads.download(reciter, surahs: [(surah.number, surah.versesCount)], label: surah.number)
                } label: { Image(systemName: "arrow.down.circle") }
                    .accessibilityLabel(Text("Download"))
            }
        }
        .buttonStyle(.borderless)
        .swipeActions {
            if downloads.isDownloaded(reciter, surah: surah.number, count: surah.versesCount) {
                Button("Delete", role: .destructive) {
                    downloads.delete(reciter, surah: surah.number, count: surah.versesCount)
                }
            }
        }
    }
}

/// File size for display ("12.3 MB").
private func audioBytes(_ bytes: Int64) -> String {
    ByteCountFormatter.string(fromByteCount: bytes, countStyle: .file)
}
