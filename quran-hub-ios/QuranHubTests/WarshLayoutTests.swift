import XCTest
@testable import QuranHub

/// Warsh from KFGQPC's official word layout and QCF4 fonts (bundled pages 1-3 sample).
final class WarshLayoutTests: XCTestCase {
    private func store() throws -> LayoutStore {
        try LayoutStore(url: try XCTUnwrap(Bundle.main.url(forResource: "warsh_layout_sample", withExtension: "db")))
    }

    func testMadaniCount() throws {
        let store = try store()
        XCTAssertEqual(store.surahs.count, 114)
        XCTAssertEqual(store.surahs.reduce(0) { $0 + $1.versesCount }, 6214)
        XCTAssertEqual(store.surahs.first { $0.number == 67 }?.versesCount, 31)
        XCTAssertEqual(store.juz.count, 30)
        XCTAssertEqual(store.rubStartPages.count, 240)
    }

    func testFatihaPage() throws {
        let store = try store()
        let page = try XCTUnwrap(store.page(1))
        XCTAssertEqual(page.lines.count, 8)
        guard case .surahHeader(let surah, _) = page.lines[0], case .basmalah = page.lines[1] else {
            return XCTFail("page 1 should open with the surah name and basmalah lines")
        }
        XCTAssertEqual(surah, 1)
        // Al-Fatiha has 7 ayat in Warsh; the basmalah is not one of them.
        let markers = page.lines.flatMap { line -> [LayoutWord] in
            if case .words(let words) = line { return words.filter(\.isMarker) }
            return []
        }
        XCTAssertEqual(markers.map(\.ayah), Array(1...7))
        XCTAssertNotNil(store.lineGlyph(page: 1, line: 1), "surah-name glyph")
        XCTAssertNotNil(store.lineGlyph(page: 1, line: 2), "basmalah glyph")
        XCTAssertNil(store.lineGlyph(page: 1, line: 3))
        XCTAssertNotNil(store.fontName(forPage: 1))
    }

    func testFullPageHasFifteenLines() throws {
        let store = try store()
        let page = try XCTUnwrap(store.page(3))
        XCTAssertEqual(page.lines.count, 15)
        for line in page.lines {
            guard case .words(let words) = line else { return XCTFail("page 3 is all text") }
            XCTAssertFalse(words.isEmpty)
        }
        XCTAssertEqual(store.ayahWords(AyahRef(surah: 2, ayah: 5)).count, 11)
    }

    func testUsesTheWarshPackForWarsh() {
        XCTAssertTrue(Mushaf.store(for: .hafs) === LayoutStore.hafsDevPack)
        XCTAssertNotNil(Mushaf.store(for: .warsh))
        XCTAssertFalse(Mushaf.store(for: .warsh) === Mushaf.store(for: .hafs))
    }
}
