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

    func testPageRangeForRepeatPage() throws {
        let store = try store()
        XCTAssertEqual(Recitation.pageRange(1, store: store), AyahRef(surah: 1, ayah: 1)...AyahRef(surah: 1, ayah: 7))
        XCTAssertEqual(Recitation.pageRange(3, store: store), AyahRef(surah: 2, ayah: 6)...AyahRef(surah: 2, ayah: 16))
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
        XCTAssertNil(try store().page(0))
        XCTAssertNil(try store().page(605))
    }

    func testPageFontRegisters() throws {
        // KFGQPC Hafs: pages 1-15 share QCF4_Hafs_01_W (page_fonts).
        let name = try store().fontName(forPage: 1)
        XCTAssertNotNil(name)
        XCTAssertNotNil(name.flatMap { UIFont(name: $0, size: 20) })
        XCTAssertEqual(try store().fontName(forPage: 3), name, "pages 1-3 share one font")
        XCTAssertNil(PageFontLoader.postScriptName(forPage: 0))
    }

    func testSurahsAndJuz() throws {
        let store = try store()
        XCTAssertEqual(store.surahs.map(\.number), Array(1...114))
        XCTAssertEqual(store.surahs.map(\.versesCount).reduce(0, +), 6236)
        let fatiha = store.surahs[0]
        XCTAssertEqual(fatiha.nameArabic, "الفاتحة")
        XCTAssertEqual(fatiha.startPage, 1)
        XCTAssertFalse(fatiha.isMadani)
        XCTAssertTrue(store.surahs[1].isMadani)
        XCTAssertEqual(store.surahs[1].startPage, 2)
        XCTAssertEqual(store.surahs[113].startPage, 604)
        XCTAssertEqual(store.juz.map(\.number), Array(1...30))
        XCTAssertEqual(store.juz[1].start, AyahRef(surah: 2, ayah: 142))
    }

    func testSurahSearch() throws {
        let surahs = try store().surahs
        XCTAssertEqual(SurahSearch.filter(surahs, query: "").count, 114)
        XCTAssertEqual(SurahSearch.filter(surahs, query: "18").map(\.number), [18])
        XCTAssertEqual(SurahSearch.filter(surahs, query: "al fatiha").map(\.number), [1])
        XCTAssertEqual(SurahSearch.filter(surahs, query: "الفاتحه").map(\.number), [1])
        XCTAssertTrue(SurahSearch.filter(surahs, query: "the cave").map(\.number).contains(18))
        XCTAssertTrue(SurahSearch.filter(surahs, query: "zzzz").isEmpty)
    }

    func testRouterOpensReaderAtPage() {
        let router = Router()
        router.tab = .index
        router.open(page: 293)
        XCTAssertEqual(router.tab, .read)
        XCTAssertEqual(router.pageRequest?.page, 293)
        let first = router.pageRequest
        router.open(page: 293)
        XCTAssertNotEqual(router.pageRequest, first, "repeated requests stay distinct")
    }
}
