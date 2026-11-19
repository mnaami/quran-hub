import XCTest
@testable import QuranHub

final class SearchTests: XCTestCase {
    /// The bundled samples (not whatever packs this simulator downloaded).
    private func hafs() throws -> LayoutStore {
        try LayoutStore(url: try XCTUnwrap(Bundle.main.url(forResource: "hafs_layout_sample", withExtension: "db")))
    }

    private func warshStore() throws -> LayoutStore {
        try LayoutStore(url: try XCTUnwrap(Bundle.main.url(forResource: "warsh_layout_sample", withExtension: "db")))
    }

    func testNormalizationMatchesTheDataPipeline() throws {
        let url = try XCTUnwrap(Bundle(for: Self.self).url(forResource: "normalize_vectors", withExtension: "json"))
        let vectors = try JSONDecoder().decode([[String: String]].self, from: Data(contentsOf: url))
        XCTAssertGreaterThan(vectors.count, 10)
        for v in vectors {
            XCTAssertEqual(ArabicNormalizer.normalize(v["input"]!), v["expected"], v["input"]!)
            XCTAssertEqual(ArabicNormalizer.searchKey(v["input"]!), v["key"], v["input"]!)
        }
    }

    func testFtsQueryShape() {
        XCTAssertNil(QuranSearch.ftsQuery("  ١٢ ! "))
        let q = try? XCTUnwrap(QuranSearch.ftsQuery("العالمين"))
        XCTAssertTrue(q?.contains("لعلمين*") ?? false)
        XCTAssertTrue(q?.contains("ولعلمين*") ?? false)
    }

    func testSearchInBundledSample() throws {
        let store = try hafs()
        // Everyday spelling finds the Uthmani text.
        let fatiha = try XCTUnwrap(store.search(fts: try XCTUnwrap(QuranSearch.ftsQuery("الحمد لله رب العالمين")), limit: 10))
        XCTAssertEqual(fatiha.hits.first?.ayah, AyahRef(surah: 1, ayah: 2))
        XCTAssertEqual(fatiha.hits.first?.page, 1)
        // Clitics: "الذين" also matches "والذين".
        let alladhina = try XCTUnwrap(store.search(fts: try XCTUnwrap(QuranSearch.ftsQuery("الذين")), limit: 50))
        XCTAssertGreaterThan(alladhina.count, 3)
        XCTAssertEqual(alladhina.count, alladhina.hits.count)
        XCTAssertEqual(store.page(of: AyahRef(surah: 2, ayah: 6)), 3)

        let warsh = try warshStore()
        XCTAssertEqual(warsh.search(fts: try XCTUnwrap(QuranSearch.ftsQuery("الحمد لله")), limit: 5)?.hits.first?.ayah,
                       AyahRef(surah: 1, ayah: 1))
    }

    func testHighlightedWords() {
        let text = "ٱلْحَمْدُ لِلَّهِ رَبِّ ٱلْعَـٰلَمِينَ"
        XCTAssertEqual(QuranSearch.matchedWords(in: text, query: "العالمين"), [3])
        XCTAssertEqual(QuranSearch.matchedWords(in: "وَٱلَّذِينَ يُؤْمِنُونَ", query: "الذين يؤمنون"), [0, 1])
        // Everyday spelling, matched through the alt column.
        XCTAssertEqual(QuranSearch.matchedWords(in: "وَيُقِيمُونَ ٱلصَّلَوٰةَ", alt: "_ لصله", query: "الصلاة"), [1])
        XCTAssertEqual(QuranSearch.matchedWords(in: "يَـٰٓأَيُّهَا ٱلنَّاسُ فِيهَا", alt: "ي+يه _ _", query: "يا أيها الناس"), [0, 1])
        XCTAssertEqual(QuranSearch.terms("يا أيها الذين"), ["ييه", "لذين"])
    }

    func testEverydaySpellingInBundledSample() throws {
        let store = try hafs()
        for text in ["يقيمون الصلاة", "الصلوة", "ذلك الكتاب"] {
            let result = try XCTUnwrap(store.search(fts: try XCTUnwrap(QuranSearch.ftsQuery(text)), limit: 10), text)
            XCTAssertTrue(result.hits.contains { $0.ayah.surah == 2 && $0.ayah.ayah <= 3 }, text)
        }
        let hit = try XCTUnwrap(store.search(fts: try XCTUnwrap(QuranSearch.ftsQuery("الصلاة")), limit: 10)?.hits.first)
        XCTAssertFalse(QuranSearch.matchedWords(in: hit.text, alt: hit.alt, query: "الصلاة").isEmpty)
    }

    func testQuickJumps() throws {
        let store = try hafs()
        XCTAssertEqual(QuickJump.parse("2:6", store: store), [.ayah(AyahRef(surah: 2, ayah: 6), page: 3)])
        XCTAssertEqual(QuickJump.parse("٢:٦", store: store).first?.targetPage, 3)
        XCTAssertTrue(QuickJump.parse("2:999", store: store).isEmpty)
        XCTAssertEqual(QuickJump.parse("page 300", store: store), [.page(300)])
        XCTAssertEqual(QuickJump.parse("صفحة ٣٠٠", store: store), [.page(300)])
        XCTAssertEqual(QuickJump.parse("juz 2", store: store), [.juz(2, page: 22)])
        let eighteen = QuickJump.parse("18", store: store)
        XCTAssertEqual(eighteen.map(\.id), ["s18", "p18", "j18"])
        XCTAssertEqual(QuickJump.parse("الكهف", store: store).first?.id, "s18")
    }

    func testRecentSearches() {
        var items = RecentSearches.add("الرحمن", to: [])
        items = RecentSearches.add("2:255", to: items)
        items = RecentSearches.add("الرحمن", to: items)
        XCTAssertEqual(items, ["الرحمن", "2:255"])
        for i in 0..<20 { items = RecentSearches.add("q\(i)", to: items) }
        XCTAssertEqual(items.count, RecentSearches.max)
    }
}
