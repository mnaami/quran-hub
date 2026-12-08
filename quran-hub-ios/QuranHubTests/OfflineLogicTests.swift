import XCTest
@testable import QuranHub

final class OfflineLogicTests: XCTestCase {
    private let counts = [7, 286, 200]
    private func file(_ item: RecitationItem) -> String {
        item.isBasmala ? "basmala" : String(format: "%03d%03d", item.ayah.surah, item.ayah.ayah)
    }
    private func at(_ surah: Int, _ ayah: Int) -> PlaybackPosition {
        PlaybackPosition(item: .ayah(AyahRef(surah: surah, ayah: ayah)))
    }
    private func ref(_ surah: Int, _ ayah: Int) -> AyahRef { AyahRef(surah: surah, ayah: ayah) }

    func testNetworkErrorsDependOnConnectivity() {
        let wrapped = NSError(domain: "AVFoundationErrorDomain", code: -11800, userInfo: [
            NSUnderlyingErrorKey: NSError(domain: NSURLErrorDomain, code: NSURLErrorTimedOut),
        ])
        XCTAssertEqual(PlaybackErrors.kind(wrapped, isOnline: true), .serverUnreachable)
        XCTAssertEqual(PlaybackErrors.kind(wrapped, isOnline: false), .offline)
    }

    func testOtherErrorsAreNotRetried() {
        let kind = PlaybackErrors.kind(NSError(domain: "AVFoundationErrorDomain", code: -11828), isOnline: true)
        XCTAssertEqual(kind, .other)
        XCTAssertFalse(kind.isNetwork)
        XCTAssertTrue(PlaybackError.offline.isNetwork)
    }

    func testPrefetchTakesNextThreeAyat() {
        let plan = PlaybackPlan(versesCount: counts)
        XCTAssertEqual(Prefetch.aheadFiles(plan: plan, from: at(1, 1), fileName: file), ["001002", "001003", "001004"])
    }

    func testPrefetchSkipsRepeatsOfTheSameFile() {
        var plan = PlaybackPlan(versesCount: counts)
        plan.options.ayahTimes = 3
        XCTAssertEqual(Prefetch.aheadFiles(plan: plan, from: at(1, 1), fileName: file), ["001002", "001003", "001004"])
    }

    func testPrefetchStopsAtPlanEnd() {
        var plan = PlaybackPlan(versesCount: counts)
        plan.options.range = ref(1, 1)...ref(1, 2)
        XCTAssertEqual(Prefetch.aheadFiles(plan: plan, from: at(1, 1), fileName: file), ["001002"])
    }

    func testNextSurahOnlyAfterThreshold() {
        let plan = PlaybackPlan(versesCount: counts)
        XCTAssertNil(Prefetch.nextSurah(plan: plan, position: at(1, 3), fraction: 0.79))
        XCTAssertEqual(Prefetch.nextSurah(plan: plan, position: at(1, 3), fraction: 0.8), 2)
    }

    func testNextSurahMustBeInThePlan() {
        var range = PlaybackPlan(versesCount: counts)
        range.options.range = ref(1, 1)...ref(1, 7)
        XCTAssertNil(Prefetch.nextSurah(plan: range, position: at(1, 3), fraction: 0.9))
        var forever = PlaybackPlan(versesCount: counts)
        forever.options.ayahTimes = RepeatOptions.forever
        XCTAssertNil(Prefetch.nextSurah(plan: forever, position: at(1, 3), fraction: 0.9))
    }

    func testRangeFilesCoverTheRangeWithBasmala() {
        let plan = PlaybackPlan(versesCount: counts)
        XCTAssertEqual(Prefetch.rangeFiles(plan: plan, range: ref(1, 7)...ref(2, 2), fileName: file),
                       ["001007", "basmala", "002001", "002002"])
    }

    func testRangeFilesRespectTheLimit() {
        let plan = PlaybackPlan(versesCount: counts)
        XCTAssertEqual(Prefetch.rangeFiles(plan: plan, range: ref(2, 2)...ref(2, 200), limit: 2, fileName: file).count, 2)
    }

    func testEvictsLeastRecentlyUsedFirst() {
        let entries = [
            StreamCacheLRU.Entry(path: "new", size: 40, lastUsed: Date(timeIntervalSince1970: 300)),
            StreamCacheLRU.Entry(path: "old", size: 40, lastUsed: Date(timeIntervalSince1970: 100)),
            StreamCacheLRU.Entry(path: "mid", size: 40, lastUsed: Date(timeIntervalSince1970: 200)),
        ]
        XCTAssertEqual(StreamCacheLRU.evictions(entries, cap: 80), ["old"])
        XCTAssertEqual(StreamCacheLRU.evictions(entries, cap: 40), ["old", "mid"])
        XCTAssertEqual(StreamCacheLRU.evictions(entries, cap: 200), [])
    }

    func testEvictionKeepsProtectedFiles() {
        let entries = [
            StreamCacheLRU.Entry(path: "playing", size: 50, lastUsed: Date(timeIntervalSince1970: 1)),
            StreamCacheLRU.Entry(path: "other", size: 50, lastUsed: Date(timeIntervalSince1970: 2)),
        ]
        XCTAssertEqual(StreamCacheLRU.evictions(entries, cap: 60, keep: ["playing"]), ["other"])
    }

    func testDownloadSizeCheck() {
        XCTAssertTrue(DownloadSize.isComplete(size: 10, expected: 10))
        XCTAssertTrue(DownloadSize.isComplete(size: 10, expected: -1))
        XCTAssertFalse(DownloadSize.isComplete(size: 5, expected: 10))
        XCTAssertFalse(DownloadSize.isComplete(size: 0, expected: -1))
    }

    func testStorageKeepsAMargin() {
        XCTAssertTrue(StorageCheck.hasRoom(needed: 100, free: 100 + StorageCheck.marginBytes))
        XCTAssertFalse(StorageCheck.hasRoom(needed: 101, free: 100 + StorageCheck.marginBytes))
    }

    func testKeepsOnlyWholeFilesWithRoom() {
        let room = 1_000 + StorageCheck.marginBytes
        XCTAssertTrue(KeepPlayed.canKeep(enabled: true, downloaded: false, length: 1_000, cached: 1_000, free: room))
        XCTAssertFalse(KeepPlayed.canKeep(enabled: false, downloaded: false, length: 1_000, cached: 1_000, free: room))
        XCTAssertFalse(KeepPlayed.canKeep(enabled: true, downloaded: true, length: 1_000, cached: 1_000, free: room))
        XCTAssertFalse(KeepPlayed.canKeep(enabled: true, downloaded: false, length: 1_000, cached: 999, free: room))
        XCTAssertFalse(KeepPlayed.canKeep(enabled: true, downloaded: false, length: nil, cached: 1_000, free: room))
        XCTAssertFalse(KeepPlayed.canKeep(enabled: true, downloaded: false, length: 1_000, cached: 1_000, free: room - 1))
    }

    func testAListenedSurahFileIsDownloadedWholeOnce() {
        let enough = KeepPlayed.surahListenMs
        XCTAssertTrue(KeepPlayed.shouldDownloadSurah(enabled: true, surahFiles: true, listenedMs: enough, alreadyAsked: false))
        XCTAssertFalse(KeepPlayed.shouldDownloadSurah(enabled: true, surahFiles: true, listenedMs: enough - 1, alreadyAsked: false))
        XCTAssertFalse(KeepPlayed.shouldDownloadSurah(enabled: true, surahFiles: true, listenedMs: enough, alreadyAsked: true))
        XCTAssertFalse(KeepPlayed.shouldDownloadSurah(enabled: false, surahFiles: true, listenedMs: enough, alreadyAsked: false))
        XCTAssertFalse(KeepPlayed.shouldDownloadSurah(enabled: true, surahFiles: false, listenedMs: enough, alreadyAsked: false))
    }

    func testKeptCopyMustBeWhole() {
        XCTAssertTrue(KeepPlayed.isWhole(size: 1_000, length: 1_000))
        XCTAssertFalse(KeepPlayed.isWhole(size: 999, length: 1_000))
        XCTAssertFalse(KeepPlayed.isWhole(size: 1_001, length: 1_000))
        XCTAssertFalse(KeepPlayed.isWhole(size: 1_000, length: nil))
        XCTAssertFalse(KeepPlayed.isWhole(size: 0, length: 0))
    }

    func testKeepsAFileWhenThePlayerLeavesIt() {
        XCTAssertEqual(KeepPlayed.leftFile(old: "001001.mp3", new: "001002.mp3"), "001001.mp3")
        XCTAssertEqual(KeepPlayed.leftFile(old: "001007.mp3", new: nil), "001007.mp3")
        XCTAssertNil(KeepPlayed.leftFile(old: "002.mp3", new: "002.mp3"))
        XCTAssertNil(KeepPlayed.leftFile(old: nil, new: "001001.mp3"))
    }
}
