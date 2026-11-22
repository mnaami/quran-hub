import Foundation

/// Streamed recitation kept on disk (Caches/audio-stream/<reciter>/<file>, LRU, about 500 MB), so
/// a repeat or a seek back never fetches a file twice. Separate from explicit downloads
/// (`AudioFiles`). Files are fetched next to the player; the next load of a file uses the copy.
/// Same role as Android AudioCache.
@MainActor
final class AudioStreamCache {
    static let shared = AudioStreamCache()
    static let maxBytes: Int64 = 500 * 1024 * 1024
    private static let concurrent = 2

    nonisolated static var root: URL {
        URL.cachesDirectory.appending(path: "audio-stream", directoryHint: .isDirectory)
    }

    nonisolated static func fileURL(reciterID: String, file: String) -> URL {
        root.appending(path: reciterID, directoryHint: .isDirectory).appending(path: file)
    }

    /// The cached copy, marked as just used.
    nonisolated static func cachedURL(reciterID: String, file: String) -> URL? {
        let url = fileURL(reciterID: reciterID, file: file)
        guard FileManager.default.fileExists(atPath: url.path) else { return nil }
        try? FileManager.default.setAttributes([.modificationDate: Date.now], ofItemAtPath: url.path)
        return url
    }

    private let session: URLSession = {
        let config = URLSessionConfiguration.default
        config.timeoutIntervalForRequest = 20
        config.timeoutIntervalForResource = 900
        config.urlCache = nil
        return URLSession(configuration: config)
    }()
    private var wanted: [(url: URL, destination: URL)] = []
    private var active: [String: Task<Void, Never>] = [:]

    /// Fetch `files` in order, quietly; a new request replaces what hasn't started.
    func request(_ reciter: Reciter, files: [String]) {
        let remote = files.compactMap { file -> (url: URL, destination: URL)? in
            let destination = Self.fileURL(reciterID: reciter.id, file: file)
            guard !FileManager.default.fileExists(atPath: AudioFiles.localURL(reciter, file: file).path),
                  !FileManager.default.fileExists(atPath: destination.path) else { return nil }
            return (AudioFiles.streamBase(reciter, expensive: NetworkMonitor.shared.isExpensive).appending(path: file), destination)
        }
        let paths = Set(remote.map(\.destination.path))
        for (path, task) in active where !paths.contains(path) {
            task.cancel()
            active[path] = nil
        }
        wanted = remote.filter { active[$0.destination.path] == nil }
        pump()
    }

    func cancelAll() {
        wanted = []
        active.values.forEach { $0.cancel() }
        active = [:]
    }

    private func pump() {
        guard NetworkMonitor.shared.isOnline else { return }
        while active.count < Self.concurrent, !wanted.isEmpty {
            let next = wanted.removeFirst()
            let path = next.destination.path
            let session = session
            active[path] = Task { [weak self] in
                await Self.fetch(next.url, to: next.destination, session: session)
                guard !Task.isCancelled else { return }
                self?.active[path] = nil
                self?.pump()
                await Self.trim(keep: [path])
            }
        }
    }

    /// A failed file is simply streamed when its turn comes.
    private nonisolated static func fetch(_ url: URL, to destination: URL, session: URLSession) async {
        guard let (temp, response) = try? await session.download(from: url) else { return }
        defer { try? FileManager.default.removeItem(at: temp) }
        guard let http = response as? HTTPURLResponse, http.statusCode == 200, !Task.isCancelled else { return }
        let size = (try? temp.resourceValues(forKeys: [.fileSizeKey]).fileSize).map(Int64.init) ?? 0
        guard DownloadSize.isComplete(size: size, expected: http.expectedContentLength) else { return }
        let fm = FileManager.default
        try? fm.createDirectory(at: destination.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? fm.removeItem(at: destination)
        try? fm.moveItem(at: temp, to: destination)
    }

    private nonisolated static func trim(keep: Set<String>) async {
        let keys: Set<URLResourceKey> = [.fileSizeKey, .contentModificationDateKey, .isRegularFileKey]
        guard let files = FileManager.default.enumerator(at: root, includingPropertiesForKeys: Array(keys)) else { return }
        var entries: [StreamCacheLRU.Entry] = []
        while let url = files.nextObject() as? URL {
            guard let values = try? url.resourceValues(forKeys: keys), values.isRegularFile == true else { continue }
            entries.append(.init(path: url.path, size: Int64(values.fileSize ?? 0), lastUsed: values.contentModificationDate ?? .distantPast))
        }
        for path in StreamCacheLRU.evictions(entries, cap: maxBytes, keep: keep) {
            try? FileManager.default.removeItem(atPath: path)
        }
    }
}

enum DownloadSize {
    /// The finished file matches what the server promised (-1: it didn't say).
    static func isComplete(size: Int64, expected: Int64) -> Bool {
        size > 0 && (expected <= 0 || size == expected)
    }
}
