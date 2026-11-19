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

    func testPageRangeAcrossTwoSurahsRepeats() {
        // A page holding the end of one surah and the start of the next (like Hafs page 604).
        var plan = PlaybackPlan(versesCount: counts)
        plan.options.range = a(1, 6)...a(2, 2)
        plan.options.rangeTimes = 2
        XCTAssertEqual(run(plan, from: a(1, 6)), ["1:6", "1:7", "b2", "2:1", "2:2", "1:6", "1:7", "b2", "2:1", "2:2"])
    }

    func testRangeInWholePlayedSurahRepeatsTheSurah() {
        // A surah file without ayah timings can only loop as a whole.
        var plan = PlaybackPlan(versesCount: counts)
        plan.wholeSurahs = [2]
        plan.options.range = a(2, 6)...a(2, 16)
        plan.options.rangeTimes = 3
        XCTAssertEqual(run(plan, from: a(2, 6)), ["b2", "2:1", "b2", "2:1", "b2", "2:1"])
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

/// The reader and player together: a fake mushaf of 6 pages, 3 ayat each, in surah 2.
final class SwipeSequenceTests: XCTestCase {
    private func a(_ n: Int) -> AyahRef { AyahRef(surah: 2, ayah: n) }
    private static func pageOf(_ ayah: AyahRef) -> Int { (ayah.ayah - 1) / 3 + 1 }
    private static func onPage(_ page: Int) -> [SwipeFollow.PageAyah] {
        (1...3).map { .init(ayah: AyahRef(surah: 2, ayah: (page - 1) * 3 + $0), starts: true) }
    }

    /// Reader page, playing ayah and the user-detached flag, as the reader applies the rules.
    private struct Sim {
        var page = 1
        var playing: AyahRef?
        var detached = false
        var pages: [Int] = []

        mutating func ayahChanged(to ayah: AyahRef, scrolling: Bool = false) {
            playing = ayah
            if SwipeFollow.shouldFollow(pageShowsAyah: SwipeSequenceTests.pageOf(ayah) == page, userDetached: detached, userScrolling: scrolling) {
                page = SwipeSequenceTests.pageOf(ayah); pages.append(page)
            }
        }

        mutating func drag(to newPage: Int) { detached = true; page = newPage; pages.append(page) }

        mutating func settle(followSwipes: Bool = true) {
            if let playing, SwipeSequenceTests.pageOf(playing) == page { detached = false }
            if let restart = SwipeFollow.restartAyah(onPage: SwipeSequenceTests.onPage(page), playing: playing, enabled: followSwipes, autoTurn: false) {
                playing = restart; detached = false
            }
        }
    }

    func testIdleFollowsAcrossThreePageBoundaries() {
        var sim = Sim()
        for n in 1...10 { sim.ayahChanged(to: a(n)) }
        XCTAssertEqual(sim.pages, [2, 3, 4])
    }

    func testPageTurnInterruptedThenIdleStillFollows() {
        var sim = Sim()
        sim.ayahChanged(to: a(3)); sim.playing = a(4) // the turn to page 2 never happened (screen off)
        sim.ayahChanged(to: a(5))
        XCTAssertEqual(sim.page, 2)
    }

    func testFastMultiSwipeWithLateAyahEventsEndsOnLastPage() {
        var sim = Sim()
        sim.ayahChanged(to: a(1))
        for page in 2...4 { sim.drag(to: page); sim.ayahChanged(to: a(page), scrolling: page == 3) }
        sim.ayahChanged(to: a(4))
        sim.drag(to: 5); sim.settle()
        XCTAssertEqual(sim.page, 5)
        XCTAssertEqual(sim.playing, a(13))
        XCTAssertEqual(sim.pages, [2, 3, 4, 5], "the pager must never be moved back")
    }

    func testMultiSwipeThenIdleFollowsAgain() {
        var sim = Sim()
        sim.ayahChanged(to: a(1))
        sim.drag(to: 2); sim.drag(to: 3); sim.settle()
        XCTAssertEqual(sim.playing, a(7))
        for n in 8...13 { sim.ayahChanged(to: a(n)) }
        XCTAssertEqual(sim.page, 5)
    }

    func testSettingOffStaysWhereTheUserWent() {
        var sim = Sim()
        sim.ayahChanged(to: a(1))
        sim.drag(to: 4); sim.settle(followSwipes: false)
        sim.ayahChanged(to: a(2)); sim.ayahChanged(to: a(4))
        XCTAssertEqual(sim.page, 4)
        sim.drag(to: 2); sim.settle(followSwipes: false)
        sim.ayahChanged(to: a(7))
        XCTAssertEqual(sim.page, 3)
    }
}

final class SpeedControlTests: XCTestCase {
    func testSnapsToStepsAndRange() {
        XCTAssertEqual(SpeedControl.snap(1.072), 1.07)
        XCTAssertEqual(SpeedControl.snap(0.3), 0.5)
        XCTAssertEqual(SpeedControl.snap(2.4), 2.0)
        XCTAssertEqual(SpeedControl.snap(1.02), 1.02, "every 0.01 is reachable")
        XCTAssertEqual(SpeedControl.nudgeStep(repeats: 0), 0.01)
        XCTAssertEqual(SpeedControl.nudgeStep(repeats: 20), 0.05, "speeds up when held")
        XCTAssertEqual(SpeedControl.tick(1.03), SpeedControl.tick(1.07), "no tick within a tenth")
    }

    func testLabelFollowsTheDigits() {
        XCTAssertEqual(SpeedControl.label(1.07, locale: Locale(identifier: "en")), "1.07×")
        XCTAssertEqual(SpeedControl.label(1, locale: Locale(identifier: "en")), "1.00×")
        XCTAssertEqual(SpeedControl.label(1.5, locale: Locale(identifier: "ar@numbers=arab")), "١٫٥٠×")
    }
}
