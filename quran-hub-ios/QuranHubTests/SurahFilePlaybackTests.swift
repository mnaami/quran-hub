import XCTest
@testable import QuranHub

/// Surah-file reciters: one MP3 per surah, ayat followed by their timings.
final class SurahFilePlaybackTests: XCTestCase {
    private let counts = [3, 2, 2]
    /// Surah 1: three ayat after a 5 s basmala; surah 2: two ayat; surah 3 has no timings.
    private let timings = SurahTimings(surahs: [1: [[5000, 8000], [8000, 12000], [12000, 15000]],
                                                2: [[4000, 6000], [6500, 9000]]],
                                       untimed: [3])

    private func a(_ s: Int, _ ayah: Int) -> AyahRef { AyahRef(surah: s, ayah: ayah) }

    private func plan(_ options: RepeatOptions = RepeatOptions()) -> PlaybackPlan {
        var plan = PlaybackPlan(versesCount: counts, options: options, basmala: false)
        plan.wholeSurahs = timings.untimedSurahs.intersection(1...3)
        return plan
    }

    private func step(_ p: PlaybackPosition, _ ms: Int, ended: Bool = false, _ plan: PlaybackPlan? = nil) -> SurahFilePlayback.Step {
        SurahFilePlayback.step(p, timeMs: ms, fileEnded: ended, plan: plan ?? self.plan(), timings: timings)
    }

    func testFirstAyahStartsAtTheFileStartSoTheBasmalaIsHeard() {
        let plan = plan()
        XCTAssertEqual(SurahFilePlayback.startMs(plan.start(at: a(1, 1)), timings: timings), 0)
        XCTAssertEqual(SurahFilePlayback.startMs(plan.start(at: a(1, 2)), timings: timings), 8000)
    }

    func testAdvancesWithoutSeekingThroughContiguousAyat() {
        let p = plan().start(at: a(1, 1))
        XCTAssertEqual(step(p, 7999), .keep)
        XCTAssertEqual(step(p, 8000), .advance(plan().start(at: a(1, 2))))
    }

    func testLastAyahRunsToTheFileEndThenLoadsTheNextSurah() {
        let p = plan().start(at: a(1, 3))
        XCTAssertEqual(step(p, 20000), .keep)
        XCTAssertEqual(step(p, 20000, ended: true), .load(plan().start(at: a(2, 1)), ms: 0))
    }

    func testAyahRepeatSeeksBackToTheAyahItself() {
        let plan = plan(RepeatOptions(ayahTimes: 2))
        var p = plan.start(at: a(1, 1))
        XCTAssertEqual(step(p, 8000, plan), .seek(PlaybackPosition(item: .ayah(a(1, 1)), ayahPlay: 2), ms: 5000))
        p.ayahPlay = 2
        XCTAssertEqual(step(p, 8000, plan), .advance(plan.start(at: a(1, 2))))
    }

    func testRangeRepeatSeeksToTheRangeStart() {
        let plan = plan(RepeatOptions(range: a(2, 1)...a(2, 2), rangeTimes: 2))
        let last = plan.start(at: a(2, 2))
        XCTAssertEqual(step(last, 9000, ended: true, plan), .load(plan.start(at: a(2, 1), rangePass: 2), ms: 0))
        // Mid-file range end: seek, don't reload.
        let mid = PlaybackPlan(versesCount: counts, options: RepeatOptions(range: a(1, 1)...a(1, 2), rangeTimes: 2), basmala: false)
        XCTAssertEqual(step(mid.start(at: a(1, 2)), 12000, mid), .seek(mid.start(at: a(1, 1), rangePass: 2), ms: 0))
    }

    func testUntimedSurahPlaysWholeAndEndsThePlan() {
        let plan = plan()
        XCTAssertEqual(plan.start(at: a(3, 2)).item.ayah, a(3, 1))
        let p = plan.start(at: a(3, 1))
        XCTAssertNil(SurahFilePlayback.endMs(p, timings: timings))
        XCTAssertEqual(step(p, 999_999), .keep)
        XCTAssertEqual(step(p, 999_999, ended: true), .end)
        XCTAssertEqual(plan.preceding(a(4, 1)), a(3, 1))
        XCTAssertEqual(plan.following(a(2, 2)), a(3, 1))
    }

    func testAyahAtTime() {
        XCTAssertEqual(SurahFilePlayback.ayah(at: 0, surah: 1, timings: timings), 1)
        XCTAssertEqual(SurahFilePlayback.ayah(at: 8500, surah: 1, timings: timings), 2)
        XCTAssertNil(SurahFilePlayback.ayah(at: 0, surah: 3, timings: timings))
    }

    func testBundledTimingsDecodeAndMatchOurCounts() throws {
        let url = try XCTUnwrap(Bundle(for: RecitationPlayer.self).url(forResource: "timing_yassin_warsh", withExtension: "json"))
        let timings = try JSONDecoder().decode(SurahTimings.self, from: Data(contentsOf: url))
        XCTAssertEqual(timings.segments(1)?.count, 7)
        XCTAssertEqual(timings.segments(2)?.count, 285)
        XCTAssertEqual(timings.segments(67)?.count, 31)
        XCTAssertTrue(timings.untimed.isEmpty)
    }

    // MARK: VBR files, opened at an ayah's byte

    func testVBRFileOpensAtTheAyahsPoint() {
        let vbr = SurahTimings(surahs: [1: [[5000, 8000], [8000, 12000]], 2: [[4000, 6000]]],
                               points: [1: [[900, 4900], [2000, 7920]]])
        XCTAssertEqual(vbr.opening(1, ms: 0), .init(byte: 0, ms: 0))
        XCTAssertEqual(vbr.opening(1, ms: 5000), .init(byte: 900, ms: 4900))
        XCTAssertEqual(vbr.opening(1, ms: 8000), .init(byte: 2000, ms: 7920))
        XCTAssertEqual(vbr.opening(1, ms: 11000), .init(byte: 2000, ms: 7920), "inside an ayah: its start")
        XCTAssertNil(vbr.opening(2, ms: 4000), "no points: seek as usual")
    }

    func testOddlyNamedSurahFile() throws {
        let kaseb = try XCTUnwrap(Reciters.reciter(id: "kaseb"))
        XCTAssertEqual(kaseb.fileName(.ayah(a(99, 1))), "99.mp3")
        XCTAssertEqual(kaseb.fileName(.ayah(a(98, 1))), "098.mp3")
    }

    func testOffsetReadStartsAtTheByte() async throws {
        let url = URL.temporaryDirectory.appending(path: UUID().uuidString)
        try Data(0..<100).write(to: url)
        defer { try? FileManager.default.removeItem(at: url) }
        let (data, total) = try await OffsetAudio.read(url, from: 90, count: 20)
        XCTAssertEqual(Array(data), Array(90..<100))
        XCTAssertEqual(total, 100)
    }
}
