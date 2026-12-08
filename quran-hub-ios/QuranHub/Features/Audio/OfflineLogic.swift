import Foundation

/// Why recitation stopped. Same cases as Android PlaybackError.
enum PlaybackError: Equatable {
    case offline, serverUnreachable, other

    /// Worth retrying by itself: the audio is fine, the connection wasn't.
    var isNetwork: Bool { self != .other }
}

enum PlaybackErrors {
    private static let networkCodes: Set<Int> = [
        NSURLErrorNotConnectedToInternet, NSURLErrorNetworkConnectionLost, NSURLErrorDataNotAllowed,
        NSURLErrorInternationalRoamingOff, NSURLErrorTimedOut, NSURLErrorCannotFindHost,
        NSURLErrorCannotConnectToHost, NSURLErrorDNSLookupFailed, NSURLErrorResourceUnavailable,
    ]

    /// Maps a player error (AVFoundation wraps the URL error); without a network any failure is `.offline`.
    static func kind(_ error: Error?, isOnline: Bool) -> PlaybackError {
        if !isOnline { return .offline }
        var current = error.map { $0 as NSError }
        while let nsError = current {
            if nsError.domain == NSURLErrorDomain, networkCodes.contains(nsError.code) { return .serverUnreachable }
            current = nsError.userInfo[NSUnderlyingErrorKey] as? NSError
        }
        return .other
    }
}

/// Which files to fetch ahead of the player. Pure; same rules as Android Prefetch.
enum Prefetch {
    static let ayatAhead = 3
    static let surahThreshold = 0.8
    /// A long custom range is fetched only this far, so a repeat can't start a huge download.
    static let rangeFileLimit = 300

    /// The next `count` different files after `position` in plan order (repeats of a file count once).
    static func aheadFiles(plan: PlaybackPlan, from position: PlaybackPosition, count: Int = ayatAhead,
                           fileName: (RecitationItem) -> String) -> [String] {
        let current = fileName(position.item)
        var out: [String] = []
        var walker = position
        // Ayah repeats walk over the same file: skip them instead of stepping through each play.
        for _ in 0..<(count * 4 + 8) where out.count < count {
            var skipped = walker
            if !walker.item.isBasmala, plan.options.ayahTimes != RepeatOptions.forever {
                skipped.ayahPlay = max(walker.ayahPlay, plan.options.ayahTimes)
            }
            guard let next = plan.next(after: skipped) else { break }
            let file = fileName(next.item)
            if file != current, !out.contains(file) { out.append(file) }
            walker = next
        }
        return out
    }

    /// The surah that plays after `position`'s once `fraction` of its file is played, or nil.
    static func nextSurah(plan: PlaybackPlan, position: PlaybackPosition, fraction: Double) -> Int? {
        guard fraction >= surahThreshold, plan.options.ayahTimes != RepeatOptions.forever else { return nil }
        let surah = position.item.ayah.surah
        guard surah >= 1, surah <= plan.versesCount.count else { return nil }
        let lastAyah = plan.wholeSurahs.contains(surah) ? 1 : plan.versesCount[surah - 1]
        let last = PlaybackPosition(item: .ayah(AyahRef(surah: surah, ayah: lastAyah)),
                                    ayahPlay: plan.options.ayahTimes, rangePass: position.rangePass)
        guard let next = plan.next(after: last)?.item.ayah.surah, next != surah else { return nil }
        return next
    }

    /// Every file of the repeat `range`, first to last, at most `limit`.
    static func rangeFiles(plan: PlaybackPlan, range: ClosedRange<AyahRef>, limit: Int = rangeFileLimit,
                           fileName: (RecitationItem) -> String) -> [String] {
        var out: [String] = []
        func add(_ file: String) { if !out.contains(file), out.count < limit { out.append(file) } }
        var ayah: AyahRef? = range.lowerBound
        while let current = ayah, current <= range.upperBound, out.count < limit {
            let start = plan.start(at: current)
            add(fileName(start.item))
            add(fileName(.ayah(start.item.ayah)))
            ayah = plan.following(start.item.ayah)
        }
        return out
    }
}

/// Which cached files to delete to get under the size cap: least recently used first.
enum StreamCacheLRU {
    struct Entry: Equatable {
        let path: String
        let size: Int64
        let lastUsed: Date
    }

    static func evictions(_ entries: [Entry], cap: Int64, keep: Set<String> = []) -> [String] {
        var total = entries.reduce(Int64(0)) { $0 + $1.size }
        var out: [String] = []
        for entry in entries.sorted(by: { $0.lastUsed < $1.lastUsed }) where total > cap && !keep.contains(entry.path) {
            total -= entry.size
            out.append(entry.path)
        }
        return out
    }
}

/// Saving a played (streamed) file with the downloads. Pure; same rules as Android KeepPlayed.
enum KeepPlayed {
    /// Whether a stream whose cache holds `cached` bytes of `length` may be saved: the setting is
    /// on, it isn't downloaded yet, its full size is known and all of it is fetched, and there is room.
    static func canKeep(enabled: Bool, downloaded: Bool, length: Int64?, cached: Int64, free: Int64) -> Bool {
        guard enabled, !downloaded, let length, length > 0, cached == length else { return false }
        return StorageCheck.hasRoom(needed: length, free: free)
    }

    /// A surah file listened to this long is downloaded whole, since the player only buffers a little ahead.
    static let surahListenMs = 20_000

    /// Whether to download the whole surah file now playing (once per surah; the caller checks it isn't downloaded).
    static func shouldDownloadSurah(enabled: Bool, surahFiles: Bool, listenedMs: Int, alreadyAsked: Bool) -> Bool {
        enabled && surahFiles && !alreadyAsked && listenedMs >= surahListenMs
    }

    /// The copy is whole: exactly `length` bytes.
    static func isWhole(size: Int64, length: Int64?) -> Bool {
        guard let length, length > 0 else { return false }
        return DownloadSize.isComplete(size: size, expected: length)
    }

    /// The file to save when the player leaves `old` for `new` (nil: stopped), or nil while the same file plays on.
    static func leftFile(old: String?, new: String?) -> String? { old != new ? old : nil }
}

enum StorageCheck {
    /// Kept free after a download, so the phone isn't left full.
    static let marginBytes: Int64 = 100 * 1024 * 1024

    static func hasRoom(needed: Int64, free: Int64) -> Bool { free - needed >= marginBytes }

    /// About 20 hours of murattal recitation in all.
    static func wholeQuranBytes(kbps: Int) -> Int64 { Int64(kbps) * 1000 / 8 * 3600 * 20 }

    static var freeBytes: Int64 {
        let values = try? URL.applicationSupportDirectory.deletingLastPathComponent()
            .resourceValues(forKeys: [.volumeAvailableCapacityForImportantUsageKey])
        return values?.volumeAvailableCapacityForImportantUsage ?? .max
    }
}
