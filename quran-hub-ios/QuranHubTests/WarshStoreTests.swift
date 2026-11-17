import XCTest
@testable import QuranHub

final class WarshStoreTests: XCTestCase {
    private func store() throws -> WarshStore {
        try XCTUnwrap(WarshStore.devPack, "DevPack warsh_text.db missing from the app bundle")
    }

    func testSurahsUseMadaniCount() throws {
        let store = try store()
        XCTAssertEqual(store.surahs.map(\.number), Array(1...114))
        XCTAssertEqual(store.surahs.map(\.versesCount).reduce(0, +), 6214)
        XCTAssertEqual(store.surahs[1].versesCount, 285)   // al-Baqarah (Hafs: 286)
        XCTAssertEqual(store.surahs[17].versesCount, 105)  // al-Kahf (Hafs: 110)
        XCTAssertEqual(store.surahs[0].startPage, 1)
        XCTAssertEqual(store.surahs[113].startPage, 604)
        XCTAssertEqual(store.juz.count, 30)
        XCTAssertNotNil(store.fontName(forPage: 1), "Warsh font should register")
    }

    func testPage1LayoutIsFatihaWithHeaderAndBasmalah() throws {
        let page = try XCTUnwrap(try store().page(1))
        guard case .surahHeader(1, _) = page.lines[0] else { return XCTFail("\(page.lines[0])") }
        XCTAssertEqual(page.lines[1], .basmalah)
        let words = page.lines.flatMap { line -> [LayoutWord] in
            if case .words(let w) = line { return w }
            return []
        }
        XCTAssertEqual(Set(words.map(\.ayah)), Set(1...7))
        // Ayat only appear on the lines the source says they occupy.
        for (index, line) in page.lines.enumerated() {
            guard case .words(let w) = line else { continue }
            for word in w {
                let ayah = try XCTUnwrap(try store().ayahs(onPage: 1).first { $0.ref == word.ayahRef })
                XCTAssertTrue((ayah.lineStart...ayah.lineEnd).contains(index + 1), "1:\(word.ayah) on line \(index + 1)")
            }
        }
    }

    func testEveryPageKeepsAyatInsideTheirLinesAndLosesNoWords() throws {
        let store = try store()
        for number in [2, 3, 50, 293, 302, 450, 600, 604] {
            // The committed sample only has pages 1-3; the rest need the full dev pack.
            guard let page = store.page(number) else { continue }
            let ayahs = store.ayahs(onPage: number)
            var placed = 0
            for (index, line) in page.lines.enumerated() {
                guard case .words(let words) = line else { continue }
                placed += words.count
                for word in words {
                    let ayah = try XCTUnwrap(ayahs.first { $0.ref == word.ayahRef })
                    let first = ayah.page == number ? ayah.lineStart : 1
                    let last = ayah.pageEnd == number ? ayah.lineEnd : 15
                    XCTAssertTrue((first...last).contains(index + 1),
                                  "page \(number): \(word.surah):\(word.ayah) on line \(index + 1), expected \(first)-\(last)")
                }
            }
            let expected = ayahs.filter { $0.page == $0.pageEnd }
                .map { $0.text.split(separator: " ").count }.reduce(0, +)
            XCTAssertGreaterThanOrEqual(placed, expected, "page \(number) lost words")
        }
    }

    func testWordsArePreShapedWithPositionedMarks() throws {
        let page = try XCTUnwrap(try store().page(1))
        let words = page.lines.flatMap { line -> [LayoutWord] in
            if case .words(let w) = line { return w }
            return []
        }
        XCTAssertFalse(words.isEmpty)
        XCTAssertTrue(words.allSatisfy { $0.shaped != nil }, "every Warsh word should carry HarfBuzz shaping")
        let first = try XCTUnwrap(words.first?.shaped)
        XCTAssertEqual(first.unitsPerEm, 2048)
        XCTAssertTrue(first.glyphs.contains { $0.dy > 500 }, "harakat must be raised above the letters")
        XCTAssertGreaterThan(first.unitWidth, 0)
    }

    func testWordsWithoutNumberForCopy() throws {
        let words = try store().ayahWords(AyahRef(surah: 1, ayah: 2)) // in the bundled pages 1-3 sample
        XCTAssertFalse(words.isEmpty)
        XCTAssertFalse(words.joined().contains { "٠١٢٣٤٥٦٧٨٩".contains($0) })
        XCTAssertEqual(WarshStore.wordsWithoutNumber("قُلْ هُوَ\u{00A0}١"), ["قُلْ", "هُوَ"])
    }

    func testMushafStoreLookup() {
        XCTAssertTrue(Mushaf.store(for: .hafs) === LayoutStore.hafsDevPack)
        XCTAssertTrue(Mushaf.store(for: .warsh) === WarshStore.devPack)
    }
}
