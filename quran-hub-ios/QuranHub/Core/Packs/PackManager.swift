import Foundation
import Observation

/// Downloads, verifies, installs and updates resource packs described by the
/// server manifest. Downloads use a background URLSession, so they continue
/// while the app is suspended, and resume from where they stopped when the
/// server supports Range requests.
@MainActor
@Observable
final class PackManager {
    enum State: Equatable {
        case notInstalled
        case queued
        case downloading(Double) // 0...1
        case installing
        case installed(version: Int)
        case updateAvailable(installed: Int)
        case failed(String)

        var isBusy: Bool {
            switch self {
            case .queued, .downloading, .installing: return true
            default: return false
            }
        }
    }

    static let shared = PackManager()
    static let sessionIdentifier = "com.quranhub.app.packs"
    static let maxConcurrent = 3

    private(set) var manifest: PackManifest?
    private(set) var manifestError: String?
    private(set) var isLoadingManifest = false
    private(set) var states: [String: State] = [:]
    /// Bumped whenever installed content changes, so views and stores reload.
    private(set) var revision = 0

    var manifestURL: String {
        didSet { UserDefaults.standard.set(manifestURL, forKey: Keys.manifestURL) }
    }

    let storage: PackStorage
    private var queue: [String] = []
    private var active: [String: URLSessionDownloadTask] = [:]
    /// Wanted right now by an open page or tafsir: allowed on mobile data even with "Wi-Fi only".
    private var urgent: Set<String> = []
    private var downloader: PackDownloader!
    private var session: URLSession!
    /// Called by the app delegate when background events for our session finish.
    var backgroundCompletion: (() -> Void)?

    init(storage: PackStorage = .shared, background: Bool = true) {
        self.storage = storage
        manifestURL = UserDefaults.standard.string(forKey: Keys.manifestURL) ?? Self.defaultManifestURL
        downloader = PackDownloader(manager: self)
        let config = background
            ? URLSessionConfiguration.background(withIdentifier: Self.sessionIdentifier)
            : URLSessionConfiguration.default
        config.sessionSendsLaunchEvents = true
        config.isDiscretionary = false
        config.httpMaximumConnectionsPerHost = Self.maxConcurrent
        session = URLSession(configuration: config, delegate: downloader, delegateQueue: .main)
        manifest = (try? Data(contentsOf: storage.manifestCacheURL))
            .flatMap { try? JSONDecoder().decode(PackManifest.self, from: $0) }
        refreshStates()
        reattachRunningTasks()
    }

    /// From the QURANHUB_MANIFEST_URL build setting (project.yml), the one place for it. Dev default:
    /// the server on the Mac (simulator); a release build needs an HTTPS/CDN host (see README).
    static var defaultManifestURL: String {
        Bundle.main.object(forInfoDictionaryKey: "QHManifestURL") as? String ?? "http://localhost:8080/manifest.json"
    }

    // MARK: Manifest

    var packs: [PackInfo] { manifest?.usable(appVersion: AppVersion.current) ?? [] }

    /// Mushaf packs of `riwayah` (nil: shared packs). Tafsir packs are left out:
    /// they are fetched one book at a time from the ayah sheet.
    func packs(for riwayah: Riwayah?) -> [PackInfo] {
        packs.filter { $0.riwayahValue == riwayah && $0.kind != "tafsir" }
    }

    func loadManifest() async {
        guard let url = URL(string: manifestURL) else { manifestError = "Invalid URL"; return }
        isLoadingManifest = true
        defer { isLoadingManifest = false }
        do {
            var request = URLRequest(url: url, cachePolicy: .reloadRevalidatingCacheData, timeoutInterval: 15)
            request.setValue("application/json", forHTTPHeaderField: "Accept")
            let (data, response) = try await URLSession.shared.data(for: request)
            guard (response as? HTTPURLResponse)?.statusCode == 200 else { throw URLError(.badServerResponse) }
            let decoded = try JSONDecoder().decode(PackManifest.self, from: data)
            guard decoded.schemaVersion == 1 else { throw PackError.badManifest }
            manifest = decoded
            manifestError = nil
            try? data.write(to: storage.manifestCacheURL, options: .atomic)
            refreshStates()
        } catch {
            manifestError = error.localizedDescription
        }
    }

    // MARK: State

    func state(of id: String) -> State { states[id] ?? .notInstalled }

    private func refreshStates() {
        let installed = storage.installed
        var next: [String: State] = [:]
        let ids = Set(packs.map(\.id)).union(installed.keys)
        for id in ids {
            if let current = states[id], current.isBusy || { if case .failed = current { return true }; return false }() {
                next[id] = current
                continue
            }
            if let have = installed[id] {
                if let latest = packs.first(where: { $0.id == id }), latest.version > have.version {
                    next[id] = .updateAvailable(installed: have.version)
                } else {
                    next[id] = .installed(version: have.version)
                }
            } else {
                next[id] = .notInstalled
            }
        }
        states = next
    }

    var updatesAvailable: [PackInfo] {
        packs.filter { if case .updateAvailable = state(of: $0.id) { return true }; return false }
    }

    func isInstalled(_ id: String) -> Bool { storage.installed[id] != nil }

    func bytes(for packs: [PackInfo]) -> Int { packs.reduce(0) { $0 + $1.size } }

    // MARK: Downloads

    func download(_ id: String, priority: Bool = false) {
        guard packs.contains(where: { $0.id == id }), !state(of: id).isBusy else {
            if priority { bump(id) }
            return
        }
        states[id] = .queued
        if priority { urgent.insert(id) } else { urgent.remove(id) }
        if priority { queue.insert(id, at: 0) } else { queue.append(id) }
        pump()
    }

    func download(all packs: [PackInfo]) {
        for pack in packs where needsDownload(pack.id) { download(pack.id) }
    }

    func needsDownload(_ id: String) -> Bool {
        switch state(of: id) {
        case .notInstalled, .updateAvailable, .failed: return true
        default: return false
        }
    }

    /// Ensures everything needed to show `page` is present, downloading the
    /// missing packs ahead of anything else in the queue.
    func ensure(page: Int, riwayah: Riwayah) {
        for pack in requiredPacks(page: page, riwayah: riwayah) where needsDownload(pack.id) || state(of: pack.id) == .queued {
            download(pack.id, priority: true)
        }
    }

    func requiredPacks(page: Int, riwayah: Riwayah) -> [PackInfo] {
        packs.filter { pack in
            guard pack.riwayahValue == riwayah || pack.kind == "core" else { return false }
            switch pack.kind {
            case "fonts": return pack.pageRange?.contains(page) ?? false
            default: return true
            }
        }
    }

    func cancel(_ id: String) {
        queue.removeAll { $0 == id }
        if let task = active[id] {
            task.cancel { [weak self] data in
                Task { @MainActor in
                    if let data { self?.saveResumeData(data, for: id) }
                }
            }
            active[id] = nil
        }
        refreshAfterStop(id)
        pump()
    }

    func cancelAll() {
        for id in Array(active.keys) + queue { cancel(id) }
    }

    func delete(_ id: String) {
        cancel(id)
        PageFontLoader.unregister(directory: storage.directory(for: id))
        try? storage.remove(id)
        try? FileManager.default.removeItem(at: resumeURL(id))
        installedChanged()
    }

    func deleteAll(riwayah: Riwayah?) {
        for pack in packs(for: riwayah) where isInstalled(pack.id) { delete(pack.id) }
    }

    private func refreshAfterStop(_ id: String) {
        states[id] = nil
        refreshStates()
    }

    private func bump(_ id: String) {
        if let i = queue.firstIndex(of: id) {
            queue.remove(at: i)
            queue.insert(id, at: 0)
        }
        // Started under "Wi-Fi only" but the reader needs it now on mobile data: restart it without that rule.
        if !urgent.contains(id), DownloadSettings.wifiOnly, NetworkMonitor.shared.isExpensive {
            urgent.insert(id)
            if let task = active[id] {
                task.cancel()
                active[id] = nil
                try? FileManager.default.removeItem(at: resumeURL(id))
                states[id] = .queued
                queue.insert(id, at: 0)
                pump()
                return
            }
        }
        active[id]?.priority = URLSessionTask.highPriority
    }

    /// The Wi-Fi setting changed: running bulk downloads restart under the new rule
    /// (a task's rule can't change, and resume data would bring the old one back).
    func applyNetworkSetting() {
        for (id, task) in active where !urgent.contains(id) && packs.first(where: { $0.id == id })?.kind != "tafsir" {
            task.cancel()
            active[id] = nil
            try? FileManager.default.removeItem(at: resumeURL(id))
            states[id] = .queued
            queue.append(id)
        }
        pump()
    }

    private func pump() {
        while active.count < Self.maxConcurrent, !queue.isEmpty {
            let id = queue.removeFirst()
            guard let pack = packs.first(where: { $0.id == id }),
                  let url = URL(string: pack.url, relativeTo: URL(string: manifestURL)) else {
                states[id] = .failed("Invalid URL")
                continue
            }
            let task: URLSessionDownloadTask
            // "Wi-Fi only" covers reciters and mushaf packs (as its footer says); tafsir books are small and load anywhere.
            let wifiOnly = DownloadSettings.wifiOnly && !urgent.contains(id) && pack.kind != "tafsir"
            // Resume data carries its original network rule: only reuse it when that can't block the reader.
            if !urgent.contains(id) || !NetworkMonitor.shared.isExpensive, let resume = try? Data(contentsOf: resumeURL(id)) {
                task = session.downloadTask(withResumeData: resume)
                try? FileManager.default.removeItem(at: resumeURL(id))
            } else {
                var request = URLRequest(url: url.absoluteURL)
                request.allowsCellularAccess = !wifiOnly
                request.allowsExpensiveNetworkAccess = !wifiOnly
                task = session.downloadTask(with: request)
            }
            task.taskDescription = id
            task.countOfBytesClientExpectsToReceive = Int64(pack.size)
            task.priority = queue.isEmpty ? URLSessionTask.defaultPriority : URLSessionTask.highPriority
            active[id] = task
            states[id] = .downloading(0)
            task.resume()
        }
    }

    private func reattachRunningTasks() {
        session.getAllTasks { tasks in
            Task { @MainActor [weak self] in
                guard let self else { return }
                for case let task as URLSessionDownloadTask in tasks {
                    guard let id = task.taskDescription else { continue }
                    if task.state == .running || task.state == .suspended {
                        self.active[id] = task
                        self.states[id] = .downloading(task.progress.fractionCompleted)
                    }
                }
            }
        }
    }

    // MARK: Delegate callbacks (main queue)

    fileprivate func progress(_ id: String, written: Int64, expected: Int64) {
        let total = expected > 0 ? expected : Int64(packs.first { $0.id == id }?.size ?? 0)
        guard total > 0 else { return }
        states[id] = .downloading(min(Double(written) / Double(total), 1))
    }

    /// `file` is already moved out of the session's temporary location.
    fileprivate func finished(_ id: String, file: URL) {
        active[id] = nil
        guard let info = packs.first(where: { $0.id == id }) else {
            try? FileManager.default.removeItem(at: file)
            refreshAfterStop(id)
            return
        }
        states[id] = .installing
        PageFontLoader.unregister(directory: storage.directory(for: id)) // an update replaces the files
        let storage = storage
        Task.detached(priority: .userInitiated) {
            let result = Result { try storage.install(zip: file, info: info) }
            try? FileManager.default.removeItem(at: file)
            await MainActor.run {
                switch result {
                case .success:
                    self.states[id] = nil
                    self.installedChanged()
                case .failure(let error):
                    self.states[id] = .failed(error.localizedDescription)
                }
                self.pump()
            }
        }
    }

    fileprivate func failed(_ id: String, error: Error, task: URLSessionTask? = nil) {
        // A task we replaced (network rule changed) reporting its cancellation.
        if let task, let current = active[id], current !== task { return }
        if task != nil, active[id] == nil, (error as NSError).code == NSURLErrorCancelled, queue.contains(id) { return }
        active[id] = nil
        let nsError = error as NSError
        if let data = nsError.userInfo[NSURLSessionDownloadTaskResumeData] as? Data {
            saveResumeData(data, for: id)
        }
        if nsError.code == NSURLErrorCancelled {
            refreshAfterStop(id)
        } else {
            states[id] = .failed(error.localizedDescription)
        }
        pump()
    }

    fileprivate func httpFailed(_ id: String, status: Int) {
        active[id] = nil
        states[id] = .failed("HTTP \(status)")
        pump()
    }

    private func installedChanged() {
        revision += 1
        Mushaf.invalidate()
        refreshStates()
    }

    private func saveResumeData(_ data: Data, for id: String) {
        try? data.write(to: resumeURL(id), options: .atomic)
    }

    private func resumeURL(_ id: String) -> URL {
        storage.root.appendingPathComponent(".resume-\(id)")
    }

    private enum Keys {
        static let manifestURL = "packs.manifestURL"
    }
}

/// URLSession delegate; hops to the manager on the main queue.
private final class PackDownloader: NSObject, URLSessionDownloadDelegate {
    weak var manager: PackManager?

    init(manager: PackManager) { self.manager = manager }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask,
                    didWriteData bytesWritten: Int64, totalBytesWritten: Int64, totalBytesExpectedToWrite: Int64) {
        guard let id = downloadTask.taskDescription else { return }
        MainActor.assumeIsolated {
            manager?.progress(id, written: totalBytesWritten, expected: totalBytesExpectedToWrite)
        }
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        guard let id = downloadTask.taskDescription else { return }
        if let http = downloadTask.response as? HTTPURLResponse, !(200...299).contains(http.statusCode) {
            MainActor.assumeIsolated { manager?.httpFailed(id, status: http.statusCode) }
            return
        }
        // The temporary file is deleted when this method returns: move it now.
        let kept = FileManager.default.temporaryDirectory.appendingPathComponent("pack-\(id)-\(UUID().uuidString).zip")
        do {
            try FileManager.default.moveItem(at: location, to: kept)
        } catch {
            MainActor.assumeIsolated { manager?.failed(id, error: error) }
            return
        }
        MainActor.assumeIsolated { manager?.finished(id, file: kept) }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard let error, let id = task.taskDescription else { return }
        MainActor.assumeIsolated { manager?.failed(id, error: error, task: task) }
    }

    func urlSessionDidFinishEvents(forBackgroundURLSession session: URLSession) {
        MainActor.assumeIsolated {
            manager?.backgroundCompletion?()
            manager?.backgroundCompletion = nil
        }
    }
}
