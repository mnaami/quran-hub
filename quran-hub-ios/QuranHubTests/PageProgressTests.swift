import XCTest
@testable import QuranHub

final class PageProgressTests: XCTestCase {
    private func progress() throws -> PageProgress {
        PageProgress(store: try XCTUnwrap(LayoutStore.hafsDevPack), pageCount: 604)
    }

    func testMappingIsRightToLeftAndClamps() {
        let p = PageProgress(pageCount: 604, juzStarts: [1])
        let width: CGFloat = 300
        // Page 1 at the right edge, the last page at the left edge.
        XCTAssertEqual(p.x(forPage: 1, width: width), 300)
        XCTAssertEqual(p.x(forPage: 604, width: width), 0)
        XCTAssertEqual(p.page(atX: 300, width: width), 1)
        XCTAssertEqual(p.page(atX: 0, width: width), 604)
        XCTAssertEqual(p.page(atX: 150, width: width), 303)
        // Out of range positions and pages clamp.
        XCTAssertEqual(p.page(atX: -50, width: width), 604)
        XCTAssertEqual(p.page(atX: 999, width: width), 1)
        XCTAssertEqual(p.x(forPage: 0, width: width), 300)
        XCTAssertEqual(p.x(forPage: 9_999, width: width), 0)
        // Round trip for every page.
        for page in 1...604 {
            XCTAssertEqual(p.page(atX: p.x(forPage: page, width: 1_208), width: 1_208), page)
        }
    }

    func testJuzSegments() throws {
        let p = try progress()
        let segments = p.juzSegments
        XCTAssertEqual(segments.count, 30)
        XCTAssertEqual(segments.first, .init(juz: 1, startPage: 1, endPage: 21))
        XCTAssertEqual(segments.last?.endPage, 604)
        XCTAssertEqual(p.juz(forPage: 1), 1)
        XCTAssertEqual(p.juz(forPage: 22), 2)
        XCTAssertEqual(p.juz(forPage: 301), 15)
        XCTAssertEqual(p.juz(forPage: 302), 16)  // juz 16 starts on page 302
        XCTAssertEqual(p.juz(forPage: 604), 30)
        XCTAssertEqual(p.juzStart(near: 23, radius: 3), 22)
        XCTAssertNil(p.juzStart(near: 30, radius: 3))
    }

    func testHizbQuarter() throws {
        let p = try progress()
        XCTAssertEqual(p.hizbQuarter(forPage: 1), .init(hizb: 1, quarter: 0))
        XCTAssertEqual(p.hizbQuarter(forPage: 5), .init(hizb: 1, quarter: 1))   // 2:26
        XCTAssertEqual(p.hizbQuarter(forPage: 11), .init(hizb: 2, quarter: 0))  // 2:75
        XCTAssertEqual(p.hizbQuarter(forPage: 604)?.hizb, 60)
        XCTAssertEqual(PageProgress.HizbQuarter(hizb: 31, quarter: 1).label(locale: Locale(identifier: "en")), "31 ¼")
    }

    func testSurahAndPagesLeft() throws {
        let p = try progress()
        XCTAssertEqual(p.surah(forPage: 2), 2)
        XCTAssertEqual(p.surah(forPage: 49), 2)
        XCTAssertEqual(p.surah(forPage: 50), 3)
        XCTAssertEqual(p.pagesLeftInSurah(fromPage: 2), 47)   // al-Baqarah runs to page 49
        XCTAssertEqual(p.pagesLeftInSurah(fromPage: 49), 0)
        XCTAssertEqual(p.pagesLeftInSurah(fromPage: 604), 0)
    }
}
