import XCTest
@testable import QuranHub

/// Same cases as Android ReciterSearchTest.
final class ReciterSearchTests: XCTestCase {
    private let sudais = ReciterSearch.key("Abdur-Rahman As-Sudais", "عبد الرحمن السديس")
    private let minshawi = ReciterSearch.key("Mohamed Siddiq Al-Minshawi (Murattal)", "محمد صديق المنشاوي")
    private let akhdar = ReciterSearch.key("Ibrahim Al-Akhdar", "إبراهيم الأخضر")
    private let basit = ReciterSearch.key("Abdul Basit Abdus Samad (Murattal)", "عبد الباسط عبد الصمد")
    private let ali = ReciterSearch.key("Ali Jaber", "علي جابر")
    private let budair = ReciterSearch.key("Salah Al-Budair", "صلاح البدير")

    private func match(_ key: ReciterSearch.Key, _ q: String) -> Bool { ReciterSearch.matches(key, query: q) }

    func testEmptyQueryMatchesAll() {
        XCTAssertTrue(match(sudais, ""))
        XCTAssertTrue(match(sudais, "   "))
    }

    func testEnglishIgnoresCaseHyphensAndSpaces() {
        XCTAssertTrue(match(sudais, "sudais"))
        XCTAssertTrue(match(sudais, "SUDAIS"))
        XCTAssertTrue(match(sudais, "abdurrahman"))
        XCTAssertTrue(match(sudais, "abdur rahman"))
        XCTAssertTrue(match(basit, "abdulbasit"))
        XCTAssertTrue(match(basit, "abd al basit"))
    }

    func testEnglishSpellingVariants() {
        XCTAssertTrue(match(minshawi, "muhammad"))
        XCTAssertTrue(match(minshawi, "Mohammad Minshawy"))
        XCTAssertTrue(match(minshawi, "minshaawi"))
        XCTAssertFalse(match(minshawi, "sudais"))
        XCTAssertFalse(match(ReciterSearch.key("Mahmoud Khalil Al-Husary", "محمود خليل الحصري"), "mohammad"))
        XCTAssertTrue(match(ReciterSearch.key("Mahmoud Khalil Al-Husary", "محمود خليل الحصري"), "mahmood husari"))
    }

    func testShortEnglishWordsAreNotLoose() {
        XCTAssertTrue(match(ali, "ali"))
        XCTAssertFalse(match(budair, "ali"))
    }

    func testArabicIgnoresHarakatHamzaAndTaMarbuta() {
        XCTAssertTrue(match(akhdar, "ابراهيم"))
        XCTAssertTrue(match(akhdar, "إبْرَاهِيم الاخضر"))
        XCTAssertTrue(match(sudais, "السديس"))
        XCTAssertTrue(match(sudais, "سديس"))
        XCTAssertTrue(match(sudais, "عبدالرحمن"))
        XCTAssertTrue(match(sudais, "عبد الرحمٰن"))
        XCTAssertFalse(match(sudais, "المنشاوي"))
    }

    func testArabicQueryInEnglishUiAndBack() {
        XCTAssertTrue(match(minshawi, "منشاوي"))
        XCTAssertTrue(match(minshawi, "minshawi"))
    }

    func testTitleSplitsTheStyle() {
        XCTAssertEqual(ReciterTitle("Mahmoud Khalil Al-Husary (Mujawwad)"), ReciterTitle(name: "Mahmoud Khalil Al-Husary", style: "Mujawwad"))
        XCTAssertEqual(ReciterTitle("محمود خليل الحصري - مجود"), ReciterTitle(name: "محمود خليل الحصري", style: "مجود"))
        XCTAssertNil(ReciterTitle("Abdul Basit Abdus Samad (Warsh)").style)
        XCTAssertNil(ReciterTitle("عبد الباسط عبد الصمد - ورش").style)
        XCTAssertEqual(ReciterTitle("Ali Jaber"), ReciterTitle(name: "Ali Jaber", style: nil))
    }

    func testMonogramAndTintMatchAndroid() {
        XCTAssertEqual(ReciterAvatar.monogram("Mishary Rashid Alafasy", arabic: false), "MA")
        XCTAssertEqual(ReciterAvatar.monogram("Abdur-Rahman As-Sudais", arabic: false), "AS")
        XCTAssertEqual(ReciterAvatar.monogram("عبد الرحمن السديس", arabic: true), "س")
        // Java "alafasy".hashCode() = -921790729, floorMod 8 = 7.
        XCTAssertEqual(ReciterAvatar.tintIndex("alafasy"), 7)
    }
}
