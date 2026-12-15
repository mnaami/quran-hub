import SwiftData
import XCTest
@testable import QuranHub

final class PageGeometryTests: XCTestCase {
    private let size = CGSize(width: 393, height: 760)

    private func geometry(page: Int) throws -> PageGeometry {
        let store = try XCTUnwrap(LayoutStore.hafsDevPack)
        let layout = try XCTUnwrap(store.page(page))
        let font = try XCTUnwrap(store.fontName(forPage: page))
        return PageGeometry(layout: layout, unitWidths: GlyphMeasurer.unitWidths(for: layout, fontName: font), size: size)
    }

    func testPage3LinesAreJustifiedRightToLeft() throws {
        let geometry = try geometry(page: 3)
        XCTAssertEqual(geometry.rowRects.count, 15)
        guard case .words(let first) = geometry.rows[0] else { return XCTFail("line 1 should be words") }
        // First word sits at the right edge, last word at the left edge.
        XCTAssertEqual(first.first!.frame.maxX, geometry.textRect.maxX, accuracy: 0.5)
        XCTAssertEqual(first.last!.frame.minX, geometry.textRect.minX, accuracy: 0.5)
        XCTAssertGreaterThan(first[0].frame.minX, first[1].frame.maxX)
    }

    func testHitTestingOnPage3MapsPointsToAyat() throws {
        let geometry = try geometry(page: 3)
        // Page 3 opens with al-Baqarah 2:6.
        let line1 = geometry.rowRects[0]
        XCTAssertEqual(geometry.ayah(at: CGPoint(x: line1.maxX - 5, y: line1.midY)), AyahRef(surah: 2, ayah: 6))
        // Every placed word is found at its own centre.
        for placed in geometry.placedWords {
            XCTAssertEqual(geometry.word(at: CGPoint(x: placed.frame.midX, y: placed.frame.midY)), placed.word)
        }
        // The last word on the page belongs to 2:16.
        let last = try XCTUnwrap(geometry.placedWords.last)
        XCTAssertEqual(geometry.ayah(at: CGPoint(x: last.frame.midX, y: last.frame.midY)), AyahRef(surah: 2, ayah: 16))
        // Above the text and in the far margin: nothing.
        XCTAssertNil(geometry.ayah(at: CGPoint(x: line1.midX, y: line1.minY - 2)))
        XCTAssertNil(geometry.ayah(at: CGPoint(x: 0.5, y: line1.midY)))
    }

    func testHighlightCoversOneRectPerLineOfTheAyah() throws {
        let geometry = try geometry(page: 3)
        let ayah = AyahRef(surah: 2, ayah: 7)
        let rects = geometry.highlightRects(for: ayah)
        let lines = Set(geometry.placedWords.filter { $0.word.ayahRef == ayah }.map(\.frame.minY))
        XCTAssertEqual(rects.count, lines.count)
        XCTAssertNotNil(geometry.markerRow(for: ayah))
        XCTAssertTrue(geometry.highlightRects(for: AyahRef(surah: 3, ayah: 1)).isEmpty)
    }

    func testPage1HeaderIsNotHittable() throws {
        let geometry = try geometry(page: 1)
        let header = geometry.rowRects[0]
        XCTAssertNil(geometry.ayah(at: CGPoint(x: header.midX, y: header.midY)))
        let line2 = geometry.rowRects[1]
        XCTAssertEqual(geometry.ayah(at: CGPoint(x: line2.midX, y: line2.midY)), AyahRef(surah: 1, ayah: 1))
    }
}

@MainActor
final class BookmarkStoreTests: XCTestCase {
    private func makeStore() throws -> BookmarkStore {
        let container = try ModelContainer(for: Bookmark.self,
                                           configurations: ModelConfiguration(isStoredInMemoryOnly: true))
        return BookmarkStore(context: ModelContext(container))
    }

    func testAddListRemove() throws {
        let store = try makeStore()
        let start = Date(timeIntervalSince1970: 1_000)
        try store.add(AyahRef(surah: 2, ayah: 255), page: 42, riwayah: .hafs, at: start)
        try store.add(AyahRef(surah: 18, ayah: 1), page: 293, riwayah: .hafs, at: start.addingTimeInterval(60))
        try store.add(AyahRef(surah: 1, ayah: 1), page: 1, riwayah: .warsh, at: start.addingTimeInterval(120))

        // Newest first, per riwayah.
        XCTAssertEqual(try store.all(riwayah: .hafs).map(\.ayahRef),
                       [AyahRef(surah: 18, ayah: 1), AyahRef(surah: 2, ayah: 255)])
        XCTAssertEqual(try store.all(riwayah: .warsh).count, 1)

        // Adding twice keeps one bookmark.
        try store.add(AyahRef(surah: 2, ayah: 255), page: 42, riwayah: .hafs)
        XCTAssertEqual(try store.all(riwayah: .hafs).count, 2)

        try store.remove(AyahRef(surah: 2, ayah: 255), riwayah: .hafs)
        XCTAssertEqual(try store.all(riwayah: .hafs).map(\.ayahRef), [AyahRef(surah: 18, ayah: 1)])
        XCTAssertFalse(store.isBookmarked(AyahRef(surah: 2, ayah: 255), riwayah: .hafs))
    }

    func testToggle() throws {
        let store = try makeStore()
        let ayah = AyahRef(surah: 36, ayah: 1)
        XCTAssertTrue(try store.toggle(ayah, page: 440, riwayah: .hafs))
        XCTAssertTrue(store.isBookmarked(ayah, riwayah: .hafs))
        XCTAssertEqual(try store.find(ayah, riwayah: .hafs)?.page, 440)
        XCTAssertFalse(try store.toggle(ayah, page: 440, riwayah: .hafs))
        XCTAssertFalse(store.isBookmarked(ayah, riwayah: .hafs))
    }
}

final class AyahTextTests: XCTestCase {
    func testCopyTextFormat() {
        XCTAssertEqual(AyahText.copyText(words: ["قُلْ", "هُوَ", "ٱللَّهُ", "أَحَدٌ"], ayah: AyahRef(surah: 112, ayah: 1)),
                       "قُلْ هُوَ ٱللَّهُ أَحَدٌ [112:1]")
        XCTAssertEqual(AyahText.copyText(words: [], ayah: AyahRef(surah: 2, ayah: 1)), "[2:1]")
    }

    func testCopyTextFromStoreUsesUthmaniWordsWithoutNumberMarker() throws {
        let store = try XCTUnwrap(LayoutStore.hafsDevPack)
        let words = store.ayahWords(AyahRef(surah: 1, ayah: 2))
        XCTAssertEqual(words.count, 4)
        let text = AyahText.copyText(words: words, ayah: AyahRef(surah: 1, ayah: 2))
        // KFGQPC Unicode text: sukun is U+06E1, as in their Uthmanic Hafs font.
        XCTAssertTrue(text.hasPrefix("ٱلۡحَمۡدُ"), text)
        XCTAssertTrue(text.hasSuffix(" [1:2]"), text)
    }

    func testBasmalahGlyphsAndSurahFont() throws {
        let store = try XCTUnwrap(LayoutStore.hafsDevPack)
        XCTAssertEqual(store.basmalahGlyphs.count, 4)
        XCTAssertNotNil(PageFontLoader.surahNamesFont())
    }
}
