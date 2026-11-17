import Foundation

/// A reciter with per-ayah MP3s (everyayah.com layout: SSSAAA.mp3). DEV ONLY: see
/// quran-hub-data/docs/audio-sources.md before shipping any of these.
struct Reciter: Identifiable, Hashable, Decodable {
    let id: String
    let nameEn: String
    let nameAr: String
    let riwayah: Riwayah
    let baseURL: URL
    let bitrateKbps: Int?
    /// The surah's first ayah file has no basmala; it is played from `basmalaFile` first.
    let basmalaFile: String?
    /// "SSSAAA" -> "SSSAAA" where our ayah is in another file (the reciter's files split some surahs differently).
    let fileMap: [String: String]?

    enum CodingKeys: String, CodingKey {
        case id, riwayah
        case nameEn = "name_en", nameAr = "name_ar", baseURL = "base_url"
        case bitrateKbps = "bitrate_kbps", basmalaFile = "basmala_file", fileMap = "file_map"
    }

    func name(_ locale: Locale) -> String { locale.isArabicUI ? nameAr : nameEn }

    static func fileName(_ ayah: AyahRef) -> String { String(format: "%03d%03d.mp3", ayah.surah, ayah.ayah) }

    /// File for an item: the ayah, or the basmala before it.
    func fileName(_ item: RecitationItem) -> String {
        if item.isBasmala { return basmalaFile ?? "001001.mp3" }
        let name = Self.fileName(item.ayah)
        return fileMap?[String(name.prefix(6))].map { "\($0).mp3" } ?? name
    }
}

enum Reciters {
    private struct File: Decodable { let reciters: [Reciter] }

    /// Bundled list (copied from quran-hub-data/data/reciters.json).
    static let all: [Reciter] = {
        guard let url = Bundle.main.url(forResource: "reciters", withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let file = try? JSONDecoder().decode(File.self, from: data) else { return [] }
        return file.reciters
    }()

    static func `for`(_ riwayah: Riwayah) -> [Reciter] { all.filter { $0.riwayah == riwayah } }

    static func reciter(id: String?) -> Reciter? { all.first { $0.id == id } }
}

/// Downloaded audio lives in Application Support/Audio/<reciter id>/SSSAAA.mp3.
enum AudioFiles {
    static var root: URL {
        URL.applicationSupportDirectory.appending(path: "Audio", directoryHint: .isDirectory)
    }

    static func folder(_ reciter: Reciter) -> URL { root.appending(path: reciter.id, directoryHint: .isDirectory) }

    static func localURL(_ reciter: Reciter, file: String) -> URL { folder(reciter).appending(path: file) }

    /// Local file when downloaded, otherwise the stream URL.
    static func url(_ reciter: Reciter, item: RecitationItem) -> URL {
        let file = reciter.fileName(item)
        let local = localURL(reciter, file: file)
        return FileManager.default.fileExists(atPath: local.path) ? local : reciter.baseURL.appending(path: file)
    }

    static func bytesUsed(_ reciter: Reciter) -> Int64 {
        guard let files = FileManager.default.enumerator(at: folder(reciter), includingPropertiesForKeys: [.fileSizeKey]) else { return 0 }
        var total: Int64 = 0
        for case let url as URL in files {
            total += Int64((try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0)
        }
        return total
    }
}
