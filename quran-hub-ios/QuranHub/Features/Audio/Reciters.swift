import Foundation

/// A reciter with per-ayah MP3s (everyayah.com layout: SSSAAA.mp3) or one gapless MP3 per
/// surah with ayah timings (mp3quran.net layout: SSS.mp3). DEV ONLY: see
/// quran-hub-data/docs/audio-sources.md before shipping any of these.
struct Reciter: Identifiable, Hashable, Decodable {
    enum Mode: String, Decodable {
        /// One file per ayah (SSSAAA.mp3).
        case ayah
        /// One file per surah (SSS.mp3); ayat are played by seeking with `SurahTimings`.
        case surah
    }

    let id: String
    let nameEn: String
    let nameAr: String
    let riwayah: Riwayah
    let baseURL: URL
    let bitrateKbps: Int?
    /// The surah's first ayah file has no basmala; it is played from `basmalaFile` first.
    let basmalaFile: String?
    /// "SSSAAA" -> "SSSAAA" where our ayah is in another file (the reciter's files split some surahs differently);
    /// "SSS" -> name of a surah file that isn't called SSS.mp3.
    let fileMap: [String: String]?
    let mode: Mode
    /// Same files at a lower bitrate, used for streaming on a costly network (`low_bitrate_url`). None yet.
    let lowBitrateURL: URL?

    enum CodingKeys: String, CodingKey {
        case id, riwayah, mode
        case nameEn = "name_en", nameAr = "name_ar", baseURL = "base_url"
        case bitrateKbps = "bitrate_kbps", basmalaFile = "basmala_file", fileMap = "file_map"
        case lowBitrateURL = "low_bitrate_url"
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        nameEn = try c.decode(String.self, forKey: .nameEn)
        nameAr = try c.decode(String.self, forKey: .nameAr)
        riwayah = try c.decode(Riwayah.self, forKey: .riwayah)
        baseURL = try c.decode(URL.self, forKey: .baseURL)
        bitrateKbps = try c.decodeIfPresent(Int.self, forKey: .bitrateKbps)
        basmalaFile = try c.decodeIfPresent(String.self, forKey: .basmalaFile)
        fileMap = try c.decodeIfPresent([String: String].self, forKey: .fileMap)
        mode = try c.decodeIfPresent(Mode.self, forKey: .mode) ?? .ayah
        lowBitrateURL = try c.decodeIfPresent(URL.self, forKey: .lowBitrateURL)
    }

    func name(_ locale: Locale) -> String { locale.isArabicUI ? nameAr : nameEn }

    static func fileName(_ ayah: AyahRef) -> String { String(format: "%03d%03d.mp3", ayah.surah, ayah.ayah) }

    /// File for an item: the ayah, or the basmala before it.
    func fileName(_ item: RecitationItem) -> String {
        if mode == .surah {
            let name = String(format: "%03d", item.ayah.surah)
            return "\(fileMap?[name] ?? name).mp3"
        }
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

    @MainActor private static var timingCache: [String: SurahTimings] = [:]

    /// Ayah timings of a surah-file reciter (bundled timing_<id>.json), or nil.
    @MainActor
    static func timings(for reciter: Reciter) -> SurahTimings? {
        guard reciter.mode == .surah else { return nil }
        if let cached = timingCache[reciter.id] { return cached }
        guard let url = Bundle.main.url(forResource: "timing_\(reciter.id)", withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let timings = try? JSONDecoder().decode(SurahTimings.self, from: data) else { return nil }
        timingCache[reciter.id] = timings
        return timings
    }
}

/// Downloaded audio lives in Application Support/Audio/<reciter id>/SSSAAA.mp3 (or SSS.mp3).
enum AudioFiles {
    static var root: URL {
        URL.applicationSupportDirectory.appending(path: "Audio", directoryHint: .isDirectory)
    }

    static func folder(_ reciter: Reciter) -> URL { root.appending(path: reciter.id, directoryHint: .isDirectory) }

    static func localURL(_ reciter: Reciter, file: String) -> URL { folder(reciter).appending(path: file) }

    /// Downloaded file, else the copy kept from streaming, else the stream URL.
    @MainActor
    static func url(_ reciter: Reciter, item: RecitationItem) -> URL {
        let file = reciter.fileName(item)
        let local = localURL(reciter, file: file)
        if FileManager.default.fileExists(atPath: local.path) { return local }
        if let cached = AudioStreamCache.cachedURL(reciterID: reciter.id, file: file) { return cached }
        return streamBase(reciter, expensive: NetworkMonitor.shared.isExpensive).appending(path: file)
    }

    /// Where to stream from: the reciter's lower-bitrate source on a costly network, if it has one.
    static func streamBase(_ reciter: Reciter, expensive: Bool) -> URL {
        expensive ? reciter.lowBitrateURL ?? reciter.baseURL : reciter.baseURL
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
