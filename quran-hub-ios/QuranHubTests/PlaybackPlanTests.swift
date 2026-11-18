import XCTest
@testable import QuranHub

final class PlaybackPlanTests: XCTestCase {
    /// Al-Fatiha (7), Al-Baqarah (286), Al-Imran (200) ... At-Tawbah (129) as surah 9.
    private let counts = [7, 286, 200, 176, 120, 165, 206, 75, 129, 109]

    private func a(_ s: Int, _ ayah: Int) -> AyahRef { AyahRef(surah: s, ayah: ayah) }

    /// The items played from `start`, at most `limit`.
    private func run(_ plan: PlaybackPlan, from start: AyahRef, limit: Int = 50) -> [String] {
        var out: [String] = []
        var position: PlaybackPosition? = plan.start(at: start)
        while let p = position, out.count < limit {
            out.append(p.item.isBasmala ? "b\(p.item.ayah.surah)" : "\(p.item.ayah.surah):\(p.item.ayah.ayah)")
            position = plan.next(after: p)
        }
        return out
    }

    func testContinuesIntoNextSurahWithBasmala() {
        let plan = PlaybackPlan(versesCount: counts)
        XCTAssertEqual(run(plan, from: a(1, 6), limit: 5), ["1:6", "1:7", "b2", "2:1", "2:2"])
        // No basmala before At-Tawbah, nor for Al-Fatiha's own first ayah.
        XCTAssertEqual(run(plan, from: a(8, 75), limit: 3), ["8:75", "9:1", "9:2"])
        XCTAssertEqual(run(plan, from: a(1, 1), limit: 1), ["1:1"])
    }

    func testBasmalaCanBeTurnedOff() {
        var plan = PlaybackPlan(versesCount: counts)
        plan.basmala = false
        XCTAssertEqual(run(plan, from: a(1, 7), limit: 2), ["1:7", "2:1"])
    }

    func testStopsAtTheEndOfTheMushaf() {
        let plan = PlaybackPlan(versesCount: [7, 3])
        XCTAssertEqual(run(plan, from: a(2, 2)), ["2:2", "2:3"])
    }

    func testAyahRepeat() {
        var plan = PlaybackPlan(versesCount: counts)
        plan.options.ayahTimes = 3
        XCTAssertEqual(run(plan, from: a(2, 255), limit: 4), ["2:255", "2:255", "2:255", "2:256"])
    }

    func testRangeRepeat() {
        var plan = PlaybackPlan(versesCount: counts)
        plan.options.range = a(2, 1)...a(2, 3)
        plan.options.rangeTimes = 2
        XCTAssertEqual(run(plan, from: a(2, 1)), ["b2", "2:1", "2:2", "2:3", "b2", "2:1", "2:2", "2:3"])
    }

    func testRangeAndAyahRepeatTogether() {
        var plan = PlaybackPlan(versesCount: counts)
        plan.basmala = false
        plan.options.ayahTimes = 2
        plan.options.range = a(1, 6)...a(1, 7)
        XCTAssertEqual(run(plan, from: a(1, 6)), ["1:6", "1:6", "1:7", "1:7"])
    }

    func testForeverKeepsGoing() {
        var plan = PlaybackPlan(versesCount: counts)
        plan.options.range = a(1, 1)...a(1, 2)
        plan.options.rangeTimes = RepeatOptions.forever
        XCTAssertEqual(run(plan, from: a(1, 1), limit: 7).count, 7)
    }

    func testPreviousStaysInRange() {
        var plan = PlaybackPlan(versesCount: counts)
        XCTAssertEqual(plan.previous(before: plan.start(at: a(2, 1)))?.item.ayah, a(1, 7))
        XCTAssertNil(plan.previous(before: plan.start(at: a(1, 1))))
        plan.options.range = a(2, 5)...a(2, 9)
        XCTAssertNil(plan.previous(before: plan.start(at: a(2, 5))))
    }

    func testFileNames() {
        XCTAssertEqual(Reciter.fileName(a(2, 255)), "002255.mp3")
        XCTAssertEqual(Reciter.fileName(a(114, 6)), "114006.mp3")
    }
}

final class SwipeFollowTests: XCTestCase {
    private func a(_ s: Int, _ ayah: Int) -> AyahRef { AyahRef(surah: s, ayah: ayah) }
    /// Page 3 of Hafs: 2:5 continues from page 2, then 2:6 ... 2:16 start there.
    private lazy var page3: [SwipeFollow.PageAyah] =
        [.init(ayah: a(2, 5), starts: false)] + (6...16).map { .init(ayah: a(2, $0), starts: true) }

    func testUserSwipeRestartsAtFirstAyahStartingOnThePage() {
        XCTAssertEqual(SwipeFollow.restartAyah(onPage: page3, playing: a(2, 255), enabled: true, autoTurn: false), a(2, 6))
    }

    func testAutoTurnNeverRestarts() {
        XCTAssertNil(SwipeFollow.restartAyah(onPage: page3, playing: a(2, 255), enabled: true, autoTurn: true))
    }

    func testPageShowingThePlayingAyahKeepsGoing() {
        XCTAssertNil(SwipeFollow.restartAyah(onPage: page3, playing: a(2, 5), enabled: true, autoTurn: false))
        XCTAssertNil(SwipeFollow.restartAyah(onPage: page3, playing: a(2, 9), enabled: true, autoTurn: false))
    }

    func testSettingOff() {
        XCTAssertNil(SwipeFollow.restartAyah(onPage: page3, playing: a(2, 255), enabled: false, autoTurn: false))
    }

    func testPageInsideOneLongAyahStartsFromThatAyah() {
        let middle: [SwipeFollow.PageAyah] = [.init(ayah: a(2, 282), starts: false)]
        XCTAssertEqual(SwipeFollow.restartAyah(onPage: middle, playing: a(2, 255), enabled: true, autoTurn: false), a(2, 282))
    }

    func testNothingPlaying() {
        XCTAssertNil(SwipeFollow.restartAyah(onPage: page3, playing: nil, enabled: true, autoTurn: false))
    }

    func testAyahsOnSamplePage() throws {
        let store = try LayoutStore(url: try XCTUnwrap(Bundle.main.url(forResource: "hafs_layout_sample", withExtension: "db")))
        let ayahs = Recitation.ayahs(onPage: 3, store: store)
        XCTAssertEqual(ayahs.first?.ayah, a(2, 6))
        XCTAssertTrue(ayahs.allSatisfy(\.starts) || ayahs.first?.starts == true)
    }
}
