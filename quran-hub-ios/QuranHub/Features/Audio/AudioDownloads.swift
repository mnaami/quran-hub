import Foundation
import Observation
import SwiftUI

/// Downloads a reciter's files for offline playback (a surah or the whole mushaf), straight
/// from the reciter's server into AudioFiles; nothing is repackaged, since the recordings may
/// not be redistributed through our pack server (see audio-sources.md). Uses its own background
/// URLSession: jobs continue while the app is suspended, partial files resume, and a job's
/// failures stay visible after it ends, until it is retried. Same behaviour as Android.
@MainActor
@Observable
final class AudioDownloads {
    static let shared = AudioDownloads()
    static let sessionIdentifier = "com.quranhub.app.audio"
    private static let maxConcurrent = 4
    private static let fileTries = 3

    struct Job: Equatable {
        var done: Int
        var total: Int
        var failed = 0
        var fraction: Double { total == 0 ? 1 : Double(done) / Double(total) }
    }

    /// How a finished job went, kept until it is retried or the files are deleted.
    struct Failure: Codable, Equatable {
        var done: Int
        var total: Int
        var failed: Int
    }

    /// What a job covers, kept so it can be picked up after a relaunch.
    private struct Spec: Codable {
        var reciterID: String
        var surahs: [Int]
        var counts: [Int]
    }

    /// Running jobs by "reciter/surah" ("reciter/all" for the whole mushaf).
    private(set) var jobs: [String: Job] = [:]
    /// Finished jobs with failed files, same keys.
    private(set) var failures: [String: Failure] = [:]
    /// Bumped when files change, so views re-read sizes.
    private(set) var revision = 0
    /// A played file was saved with the downloads (`AudioStreamCache.keep`).
    func filesChanged() { revision += 1 }

    /// Called by the app delegate when background events for our session finish.
    @ObservationIgnored var backgroundCompletion: (() -> Void)?

    @ObservationIgnored private var specs: [String: Spec] = [:]
    /// Files each job still has to start.
    @ObservationIgnored private var pending: [String: [String]] = [:]
    /// Running tasks by "reciter/file", with the jobs waiting on each.
    @ObservationIgnored private var active: [String: (task: URLSessionDownloadTask, jobs: Set<String>)] = [:]
    @ObservationIgnored private var tries: [String: Int] = [:]
    @ObservationIgnored private var session: URLSession!
    @ObservationIgnored private var delegate: AudioDownloadDelegate!

    private init() {
        delegate = AudioDownloadDelegate(manager: self)
        let config = URLSessionConfiguration.background(withIdentifier: Self.sessionIdentifier)
        config.sessionSendsLaunchEvents = true
        config.isDiscretionary = false
        config.httpMaximumConnectionsPerHost = Self.maxConcurrent
        session = URLSession(configuration: config, delegate: delegate, delegateQueue: .main)
        failures = (UserDefaults.standard.data(forKey: Keys.failures))
            .flatMap { try? JSONDecoder().decode([String: Failure].self, from: $0) } ?? [:]
        specs = (UserDefaults.standard.data(forKey: Keys.jobs))
            .flatMap { try? JSONDecoder().decode([String: Spec].self, from: $0) } ?? [:]
        for (key, spec) in specs { prepare(key, spec) }
        session.getAllTasks { tasks in
            Task { @MainActor [weak self] in self?.reattach(tasks) }
        }
    }

    static func key(_ reciter: Reciter, surah: Int?) -> String { "\(reciter.id)/\(surah.map(String.init) ?? "all")" }

    func job(_ reciter: Reciter, surah: Int?) -> Job? { jobs[Self.key(reciter, surah: surah)] }

    func failure(_ reciter: Reciter, surah: Int?) -> Failure? { failures[Self.key(reciter, surah: surah)] }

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

    /// Roughly what downloading everything still needs, or nil without a known bitrate.
    func remainingBytes(_ reciter: Reciter) -> Int64? {
        reciter.bitrateKbps.map { max(StorageCheck.wholeQuranBytes(kbps: $0) - AudioFiles.bytesUsed(reciter), 0) }
    }

    /// Download `surahs` (number, ayah count); `surah` nil labels it as the whole mushaf.
    func download(_ reciter: Reciter, surahs: [(surah: Int, count: Int)], label surah: Int?) {
        let key = Self.key(reciter, surah: surah)
        guard jobs[key] == nil else { return }
        setFailure(nil, for: key)
        let spec = Spec(reciterID: reciter.id, surahs: surahs.map(\.surah), counts: surahs.map(\.count))
        specs[key] = spec
        saveSpecs()
        prepare(key, spec)
        attachToRunning(key)
        pump()
        finishIfDone(key)
    }

    private func prepare(_ key: String, _ spec: Spec) {
        guard let reciter = Reciters.reciter(id: spec.reciterID) else {
            specs[key] = nil
            return
        }
        let folder = AudioFiles.folder(reciter)
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        var files: [String] = []
        var seen = Set<String>()
        for (surah, count) in zip(spec.surahs, spec.counts) {
            for file in Self.files(reciter, surah: surah, count: count) where seen.insert(file).inserted { files.append(file) }
        }
        if let basmala = reciter.basmalaFile, seen.insert(basmala).inserted { files.append(basmala) }
        let missing = files.filter { !FileManager.default.fileExists(atPath: folder.appending(path: $0).path) }
        pending[key] = missing
        jobs[key] = Job(done: files.count - missing.count, total: files.count)
    }

    /// A file another job is already fetching counts for this job too.
    private func attachToRunning(_ key: String) {
        guard let reciterID = specs[key]?.reciterID else { return }
        pending[key]?.removeAll { file in
            let fileKey = "\(reciterID)/\(file)"
            guard active[fileKey] != nil else { return false }
            active[fileKey]?.jobs.insert(key)
            return true
        }
    }

    private func reattach(_ tasks: [URLSessionTask]) {
        for case let task as URLSessionDownloadTask in tasks {
            guard let fileKey = task.taskDescription, task.state == .running || task.state == .suspended else { continue }
            active[fileKey] = (task, [])
        }
        for key in specs.keys { attachToRunning(key) }
        pump()
        for key in Array(specs.keys) { finishIfDone(key) }
    }

    private func pump() {
        for key in pending.keys.sorted() {
            guard let spec = specs[key], let reciter = Reciters.reciter(id: spec.reciterID) else { continue }
            while active.count < Self.maxConcurrent, let file = pending[key]?.first {
                pending[key]?.removeFirst()
                let fileKey = "\(reciter.id)/\(file)"
                if active[fileKey] != nil {
                    active[fileKey]?.jobs.insert(key)
                    continue
                }
                if FileManager.default.fileExists(atPath: AudioFiles.localURL(reciter, file: file).path) {
                    jobs[key]?.done += 1
                    continue
                }
                let task = makeTask(reciter, file: file, fileKey: fileKey)
                active[fileKey] = (task, [key])
                task.resume()
            }
        }
    }

    private func makeTask(_ reciter: Reciter, file: String, fileKey: String) -> URLSessionDownloadTask {
        let task: URLSessionDownloadTask
        if let resume = try? Data(contentsOf: resumeURL(fileKey)) {
            task = session.downloadTask(withResumeData: resume)
            try? FileManager.default.removeItem(at: resumeURL(fileKey))
        } else {
            var request = URLRequest(url: reciter.baseURL.appending(path: file))
            request.allowsCellularAccess = !DownloadSettings.wifiOnly
            request.allowsExpensiveNetworkAccess = !DownloadSettings.wifiOnly
            task = session.downloadTask(with: request)
        }
        task.taskDescription = fileKey
        return task
    }

    func cancel(_ reciter: Reciter, surah: Int?) {
        let key = Self.key(reciter, surah: surah)
        pending[key] = nil
        specs[key] = nil
        saveSpecs()
        jobs[key] = nil
        for (fileKey, entry) in active where entry.jobs.contains(key) {
            active[fileKey]?.jobs.remove(key)
            if active[fileKey]?.jobs.isEmpty == true {
                entry.task.cancel { [weak self] data in
                    Task { @MainActor in if let data { self?.saveResume(data, fileKey) } }
                }
                active[fileKey] = nil
            }
        }
        revision += 1
        pump()
    }

    /// The Wi-Fi setting changed: running files restart under the new rule
    /// (a task's rule can't change, and resume data would bring the old one back).
    func applyNetworkSetting() {
        for (fileKey, entry) in active {
            entry.task.cancel()
            try? FileManager.default.removeItem(at: resumeURL(fileKey))
            let file = String(fileKey.split(separator: "/", maxSplits: 1).last ?? "")
            for key in entry.jobs { pending[key, default: []].insert(file, at: 0) }
        }
        active = [:]
        pump()
    }

    func delete(_ reciter: Reciter, surah: Int? = nil, count: Int = 0) {
        let folder = AudioFiles.folder(reciter)
        if let surah {
            for file in Self.files(reciter, surah: surah, count: count) {
                try? FileManager.default.removeItem(at: folder.appending(path: file))
                try? FileManager.default.removeItem(at: resumeURL("\(reciter.id)/\(file)"))
            }
            setFailure(nil, for: Self.key(reciter, surah: surah))
        } else {
            try? FileManager.default.removeItem(at: folder)
            for key in failures.keys where key.hasPrefix("\(reciter.id)/") { setFailure(nil, for: key) }
        }
        revision += 1
    }

    // MARK: Delegate callbacks (main queue)

    /// `file` is the session's temporary file, valid only during this call.
    fileprivate func finished(_ task: URLSessionDownloadTask, file: URL) {
        guard let fileKey = task.taskDescription, active[fileKey]?.task === task || active[fileKey] == nil else { return }
        let parts = fileKey.split(separator: "/", maxSplits: 1).map(String.init)
        guard parts.count == 2, let reciter = Reciters.reciter(id: parts[0]) else { return }
        let http = task.response as? HTTPURLResponse
        let size = (try? file.resourceValues(forKeys: [.fileSizeKey]).fileSize).map(Int64.init) ?? 0
        guard http?.statusCode == 200, DownloadSize.isComplete(size: size, expected: http?.expectedContentLength ?? -1) else {
            // 4xx: the file isn't there, trying again won't help.
            let permanent = (400...499).contains(http?.statusCode ?? 0)
            settle(fileKey, ok: false, retry: !permanent)
            return
        }
        let destination = AudioFiles.localURL(reciter, file: parts[1])
        try? FileManager.default.createDirectory(at: destination.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? FileManager.default.removeItem(at: destination)
        let moved = (try? FileManager.default.moveItem(at: file, to: destination)) != nil
        settle(fileKey, ok: moved, retry: !moved)
    }

    fileprivate func completed(_ task: URLSessionTask, error: Error) {
        guard let fileKey = task.taskDescription else { return }
        let nsError = error as NSError
        if let data = nsError.userInfo[NSURLSessionDownloadTaskResumeData] as? Data { saveResume(data, fileKey) }
        // Cancelled by us: `cancel` or `applyNetworkSetting` already moved on.
        guard nsError.code != NSURLErrorCancelled, active[fileKey]?.task === task else { return }
        settle(fileKey, ok: false, retry: true)
    }

    fileprivate func finishBackgroundEvents() {
        backgroundCompletion?()
        backgroundCompletion = nil
    }

    private func settle(_ fileKey: String, ok: Bool, retry: Bool) {
        guard let entry = active[fileKey] else { return }
        let attempt = tries[fileKey, default: 0] + 1
        if !ok, retry, attempt < Self.fileTries {
            tries[fileKey] = attempt
            active[fileKey] = nil
            let file = String(fileKey.split(separator: "/", maxSplits: 1).last ?? "")
            Task { [weak self] in
                try? await Task.sleep(for: .seconds(2 << (attempt - 1)))
                guard let self else { return }
                let live = entry.jobs.filter { self.specs[$0] != nil }
                for key in live { self.pending[key, default: []].insert(file, at: 0) }
                self.pump()
            }
            pump()
            return
        }
        tries[fileKey] = nil
        active[fileKey] = nil
        for key in entry.jobs {
            jobs[key]?.done += ok ? 1 : 0
            if !ok { jobs[key]?.failed += 1 }
        }
        pump()
        entry.jobs.forEach(finishIfDone)
        if ok { revision += 1 }
    }

    private func finishIfDone(_ key: String) {
        guard let job = jobs[key], pending[key]?.isEmpty != false,
              !active.values.contains(where: { $0.jobs.contains(key) }), job.done + job.failed >= job.total else { return }
        jobs[key] = nil
        pending[key] = nil
        specs[key] = nil
        saveSpecs()
        setFailure(job.failed > 0 ? Failure(done: job.done, total: job.total, failed: job.failed) : nil, for: key)
        revision += 1
    }

    // MARK: Storage

    private func setFailure(_ failure: Failure?, for key: String) {
        failures[key] = failure
        UserDefaults.standard.set(try? JSONEncoder().encode(failures), forKey: Keys.failures)
    }

    private func saveSpecs() {
        UserDefaults.standard.set(try? JSONEncoder().encode(specs), forKey: Keys.jobs)
    }

    private func saveResume(_ data: Data, _ fileKey: String) {
        let url = resumeURL(fileKey)
        try? FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? data.write(to: url, options: .atomic)
    }

    private func resumeURL(_ fileKey: String) -> URL {
        URL.cachesDirectory.appending(path: "audio-resume", directoryHint: .isDirectory)
            .appending(path: fileKey.replacingOccurrences(of: "/", with: "_"))
    }

    private enum Keys {
        static let failures = "audio.downloadFailures"
        static let jobs = "audio.downloadJobs"
    }
}

/// URLSession delegate; hops to the manager on the main queue.
private final class AudioDownloadDelegate: NSObject, URLSessionDownloadDelegate {
    weak var manager: AudioDownloads?

    init(manager: AudioDownloads) { self.manager = manager }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        MainActor.assumeIsolated { (manager ?? AudioDownloads.shared).finished(downloadTask, file: location) }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard let error else { return }
        MainActor.assumeIsolated { (manager ?? AudioDownloads.shared).completed(task, error: error) }
    }

    func urlSessionDidFinishEvents(forBackgroundURLSession session: URLSession) {
        MainActor.assumeIsolated { manager?.finishBackgroundEvents() }
    }
}


/// One reciter: download everything or single surahs; delete; storage used.
struct ReciterDownloadsView: View {
    let reciter: Reciter
    @Environment(\.locale) private var locale
    @State private var downloads = AudioDownloads.shared
    @State private var network = NetworkMonitor.shared
    @State private var confirmDelete = false
    @State private var confirmAll = false
    @State private var noSpaceNeeded: Int64?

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
                        if let waiting = waitingLabel {
                            Text(waiting).font(.caption).foregroundStyle(.secondary)
                        } else {
                            Text("\(job.done) of \(job.total) ayat").font(.caption).foregroundStyle(.secondary)
                        }
                    }
                } else {
                    Button {
                        let needed = downloads.remainingBytes(reciter) ?? 0
                        if StorageCheck.hasRoom(needed: needed, free: StorageCheck.freeBytes) { confirmAll = true }
                        else { noSpaceNeeded = needed }
                    } label: {
                        Label("Download all surahs", systemImage: "arrow.down.circle")
                    }
                    if let failure = downloads.failure(reciter, surah: nil) {
                        failureRow(failure) { downloads.download(reciter, surahs: counts, label: nil) }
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
        .alert("Download all surahs?", isPresented: $confirmAll) {
            Button("Download") { downloads.download(reciter, surahs: counts, label: nil) }
            Button("Cancel", role: .cancel) {}
        } message: {
            confirmMessage
        }
        .alert("Not enough space", isPresented: Binding(get: { noSpaceNeeded != nil }, set: { if !$0 { noSpaceNeeded = nil } })) {
            Button("OK", role: .cancel) {}
        } message: {
            Text("This needs about \(audioBytes(noSpaceNeeded ?? 0)) and \(audioBytes(StorageCheck.freeBytes)) is free.")
        }
        .confirmationDialog("Delete this reciter's downloads?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Delete", role: .destructive) { downloads.delete(reciter) }
        }
    }

    /// What a job is waiting for, or nil when it can run.
    private var waitingLabel: LocalizedStringKey? {
        if !network.isOnline { return "Waiting for internet. Will download automatically." }
        if DownloadSettings.wifiOnly, network.isExpensive { return "Waiting for Wi-Fi" }
        return nil
    }

    private var confirmMessage: Text {
        let wifi = DownloadSettings.wifiOnly ? Text(verbatim: " ") + Text("It will wait for Wi-Fi.") : Text(verbatim: "")
        guard let needed = downloads.remainingBytes(reciter) else { return wifi }
        return Text("About \(audioBytes(needed)).") + wifi
    }

    private func failureRow(_ failure: AudioDownloads.Failure, retry: @escaping () -> Void) -> some View {
        HStack {
            Text("\(failure.done) of \(failure.total) downloaded, \(failure.failed) failed")
                .font(.footnote).foregroundStyle(.red)
            Spacer()
            Button("Retry", action: retry).buttonStyle(.borderless)
        }
    }

    private func surahRow(_ surah: SurahInfo) -> some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: "\(Digits.format(surah.number, locale: locale)). \(surah.displayName(locale))")
                if downloads.job(reciter, surah: surah.number) != nil, let waitingLabel {
                    Text(waitingLabel).font(.caption).foregroundStyle(.secondary)
                } else if downloads.job(reciter, surah: surah.number) == nil,
                          !downloads.isDownloaded(reciter, surah: surah.number, count: surah.versesCount),
                          let failure = downloads.failure(reciter, surah: surah.number) {
                    Text("\(failure.done) of \(failure.total) downloaded, \(failure.failed) failed")
                        .font(.caption).foregroundStyle(.red)
                }
            }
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
                } label: {
                    Image(systemName: downloads.failure(reciter, surah: surah.number) != nil ? "arrow.clockwise.circle" : "arrow.down.circle")
                }
                    .accessibilityLabel(Text(downloads.failure(reciter, surah: surah.number) != nil ? "Retry" : "Download"))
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
    FileSize.string(bytes)
}
