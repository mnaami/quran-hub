import XCTest
@testable import QuranHub

final class LayoutStoreTests: XCTestCase {
    private func store() throws -> LayoutStore {
        try XCTUnwrap(LayoutStore.hafsDevPack, "DevPack hafs_layout.db missing from the app bundle")
    }

    func testPage1IsFatiha() throws {
        let page = try XCTUnwrap(try store().page(1))
        // Surah header + 7 text lines.
        XCTAssertEqual(page.lines.count, 8)
        guard case .surahHeader(let surah, let name) = page.lines[0] else {
            return XCTFail("line 1 should be the surah header, got \(page.lines[0])")
        }
        XCTAssertEqual(surah, 1)
        XCTAssertEqual(name, "الفاتحة")

        let words = page.lines.flatMap { line -> [LayoutWord] in
            if case .words(let words) = line { return words }
            return []
        }
        XCTAssertEqual(Set(words.map(\.ayahRef)), Set((1...7).map { AyahRef(surah: 1, ayah: $0) }))
        XCTAssertEqual(words.filter { $0.charType == "end" }.count, 7)
        XCTAssertFalse(words.contains { $0.glyph.isEmpty })
    }

    func testPage2StartsBaqarahWithHeaderAndBasmalah() throws {
        let page = try XCTUnwrap(try store().page(2))
        guard case .surahHeader(2, _) = page.lines[0] else { return XCTFail("\(page.lines[0])") }
        XCTAssertEqual(page.lines[1], .basmalah)
    }

    func testPage3HasFifteenWordLines() throws {
        let page = try XCTUnwrap(try store().page(3))
        XCTAssertEqual(page.lines.count, LayoutStore.linesPerPage)
        for line in page.lines {
            guard case .words(let words) = line else { return XCTFail("unexpected \(line)") }
            XCTAssertEqual(words.map(\.position), Array(1...words.count))
        }
    }

    func testMissingPageReturnsNil() throws {
        XCTAssertNil(try store().page(604))
    }

    func testPageFontRegisters() {
        let name = PageFontLoader.postScriptName(forPage: 1)
        XCTAssertNotNil(name)
        XCTAssertNotNil(name.flatMap { UIFont(name: $0, size: 20) })
        XCTAssertNil(PageFontLoader.postScriptName(forPage: 604))
    }
}
