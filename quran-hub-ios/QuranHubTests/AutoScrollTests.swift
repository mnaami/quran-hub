import XCTest
@testable import QuranHub

final class AutoScrollTests: XCTestCase {
    func testVelocityIsLinesPerMinuteOfThePage() {
        // 1500 pt page = 100 pt a line; 6 lines a minute = 10 pt a second.
        XCTAssertEqual(AutoScroll.velocity(pageHeight: 1500, linesPerMinute: 6), 10, accuracy: 0.001)
    }

    func testStepsAreClampedAndCoarserWhenFast() {
        XCTAssertEqual(AutoScroll.step(8, 1), 9)
        XCTAssertEqual(AutoScroll.step(8, -1), 7)
        XCTAssertEqual(AutoScroll.step(AutoScroll.minSpeed, -1), AutoScroll.minSpeed)
        XCTAssertEqual(AutoScroll.step(20, 1), 22)
        XCTAssertEqual(AutoScroll.step(20, -1), 19)
        XCTAssertEqual(AutoScroll.step(22, -1), 20)
        XCTAssertEqual(AutoScroll.step(AutoScroll.maxSpeed, 1), AutoScroll.maxSpeed)
    }

    func testPageInViewSwitchesPastHalf() {
        XCTAssertEqual(AutoScroll.pageInView(position: 4100, pageHeight: 1000), 5)
        XCTAssertEqual(AutoScroll.pageInView(position: 4600, pageHeight: 1000), 6)
    }

    func testZoomOffsetStaysInsideThePage() {
        XCTAssertEqual(PageZoom.clampOffset(900, scale: 2, size: 1000), 500)
        XCTAssertEqual(PageZoom.clampOffset(50, scale: 1, size: 1000), 0)
        XCTAssertEqual(PageZoom.clampScale(5), PageZoom.maxScale)
    }
}
