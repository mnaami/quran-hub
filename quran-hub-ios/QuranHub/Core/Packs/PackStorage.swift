import CryptoKit
import Foundation

/// One entry of the server's manifest.json (schemaVersion 1).
struct PackInfo: Codable, Hashable, Identifiable {
    let id: String
    let version: Int
    let riwayah: String?
    let kind: String
    let title: String
    let titleAr: String
    let pages: [Int]?
    let url: String
    let sha256: String
    let size: Int
    let installedSize: Int
    let files: [String]
    let minAppVersion: String

    var riwayahValue: Riwayah? { riwayah.flatMap(Riwayah.init(rawValue:)) }
    var pageRange: ClosedRange<Int>? { pages.map { $0[0]...$0[1] } }
}

struct PackManifest: Codable, Hashable {
    let schemaVersion: Int
    let generatedAt: String?
    let minAppVersion: String
    let packs: [PackInfo]

    /// Packs this app version can use.
    func usable(appVersion: String) -> [PackInfo] {
        packs.filter { AppVersion.compare(appVersion, $0.minAppVersion) != .orderedAscending }
    }
}

/// What is installed on disk, saved as installed.json next to the packs.
struct InstalledPack: Codable, Hashable {
    let id: String
    let version: Int
    let riwayah: String?
    let kind: String
    let pages: [Int]?
    let files: [String]
    let size: Int
}

enum AppVersion {
    static var current: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "0.0.0"
    }

    /// Numeric dotted comparison ("0.10.0" > "0.9.1").
    static func compare(_ a: String, _ b: String) -> ComparisonResult {
        let x = a.split(separator: ".").map { Int($0) ?? 0 }
        let y = b.split(separator: ".").map { Int($0) ?? 0 }
        for i in 0..<max(x.count, y.count) {
            let l = i < x.count ? x[i] : 0, r = i < y.count ? y[i] : 0
            if l != r { return l < r ? .orderedAscending : .orderedDescending }
        }
        return .orderedSame
    }
}

/// On-disk layout of downloaded packs, and where the stores find their files:
/// `Application Support/Packs/<id>/<files>` plus `installed.json` and a cached
/// `manifest.json`. Thread-safe; readable from any thread.
final class PackStorage: @unchecked Sendable {
    static let shared = PackStorage(root: FileManager.default
        .urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("Packs", isDirectory: true))

    let root: URL
    private let lock = NSRecursiveLock()
    private var installedCache: [String: InstalledPack]?
    /// Bumped whenever packs are installed or removed; stores cache against it.
    private(set) var revision = 0

    init(root: URL) {
        self.root = root
        try? FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        var url = root
        var values = URLResourceValues()
        values.isExcludedFromBackup = true // re-downloadable content
        try? url.setResourceValues(values)
    }

    var installedURL: URL { root.appendingPathComponent("installed.json") }
    var manifestCacheURL: URL { root.appendingPathComponent("manifest.json") }
    func directory(for id: String) -> URL { root.appendingPathComponent(id, isDirectory: true) }

    var installed: [String: InstalledPack] {
        lock.lock(); defer { lock.unlock() }
        if let installedCache { return installedCache }
        let decoded = (try? Data(contentsOf: installedURL))
            .flatMap { try? JSONDecoder().decode([InstalledPack].self, from: $0) } ?? []
        let map = Dictionary(uniqueKeysWithValues: decoded.map { ($0.id, $0) })
        installedCache = map
        return map
    }

    private func save(_ map: [String: InstalledPack]) throws {
        let data = try JSONEncoder().encode(map.values.sorted { $0.id < $1.id })
        try data.write(to: installedURL, options: .atomic)
        installedCache = map
        revision += 1
    }

    /// Verifies `zip` against `info`, unpacks it and records it as installed.
    /// Replaces an older version atomically.
    func install(zip: URL, info: PackInfo) throws {
        let digest = try Self.sha256(of: zip)
        guard digest == info.sha256 else { throw PackError.checksumMismatch(info.id) }
        let staging = root.appendingPathComponent(".staging-\(info.id)-\(UUID().uuidString)", isDirectory: true)
        defer { try? FileManager.default.removeItem(at: staging) }
        let names = try ZipArchive.extract(zip, to: staging)
        guard Set(names) == Set(info.files) else { throw PackError.unexpectedContents(info.id) }

        lock.lock(); defer { lock.unlock() }
        let target = directory(for: info.id)
        if FileManager.default.fileExists(atPath: target.path) {
            _ = try FileManager.default.replaceItemAt(target, withItemAt: staging)
        } else {
            try FileManager.default.moveItem(at: staging, to: target)
        }
        var map = installed
        map[info.id] = InstalledPack(id: info.id, version: info.version, riwayah: info.riwayah, kind: info.kind,
                                     pages: info.pages, files: info.files, size: info.installedSize)
        try save(map)
    }

    func remove(_ id: String) throws {
        lock.lock(); defer { lock.unlock() }
        try? FileManager.default.removeItem(at: directory(for: id))
        var map = installed
        map[id] = nil
        try save(map)
    }

    // MARK: Lookups for the stores

    /// A file from an installed pack of `kind`, optionally the one covering `page`.
    func file(named name: String, kind: String, page: Int? = nil) -> URL? {
        for pack in installed.values where pack.kind == kind && pack.files.contains(name) {
            if let page, let pages = pack.pages, !(pages[0]...pages[1]).contains(page) { continue }
            let url = directory(for: pack.id).appendingPathComponent(name)
            if FileManager.default.fileExists(atPath: url.path) { return url }
        }
        return nil
    }

    var usedBytes: Int { installed.values.reduce(0) { $0 + $1.size } }

    static func sha256(of url: URL) throws -> String {
        let handle = try FileHandle(forReadingFrom: url)
        defer { try? handle.close() }
        var hasher = SHA256()
        while let chunk = try handle.read(upToCount: 1 << 20), !chunk.isEmpty { hasher.update(data: chunk) }
        return hasher.finalize().map { String(format: "%02x", $0) }.joined()
    }
}

enum PackError: Error, LocalizedError {
    case checksumMismatch(String)
    case unexpectedContents(String)
    case badManifest

    var errorDescription: String? {
        switch self {
        case .checksumMismatch(let id): return "\(id): checksum mismatch"
        case .unexpectedContents(let id): return "\(id): unexpected files"
        case .badManifest: return "unsupported manifest"
        }
    }
}
