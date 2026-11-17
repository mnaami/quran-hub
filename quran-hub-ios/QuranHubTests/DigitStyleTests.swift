import XCTest
@testable import QuranHub

final class DigitStyleTests: XCTestCase {
    private let base = Locale(identifier: "en_US")

    private func formatted(_ style: DigitStyle, ui: String, _ n: Int = 279) -> String {
        Digits.format(n, locale: style.locale(base: base, uiLanguage: ui))
    }

    func testAllModesInArabicAndEnglishUI() {
        XCTAssertEqual(formatted(.automatic, ui: "ar"), "٢٧٩")
        XCTAssertEqual(formatted(.automatic, ui: "en"), "279")
        XCTAssertEqual(formatted(.arabicIndic, ui: "ar"), "٢٧٩")
        XCTAssertEqual(formatted(.arabicIndic, ui: "en"), "٢٧٩")
        XCTAssertEqual(formatted(.western, ui: "ar"), "279")
        XCTAssertEqual(formatted(.western, ui: "en"), "279")
        XCTAssertEqual(formatted(.arabicIndic, ui: "en", 1604), "١٦٠٤", "no grouping separators")
    }

    func testLocaleKeepsLanguageAndSetsNumbering() {
        let locale = DigitStyle.western.locale(base: Locale(identifier: "ar_SA"), uiLanguage: "ar")
        XCTAssertEqual(locale.language.languageCode?.identifier, "ar")
        XCTAssertEqual(locale.numberingSystem.identifier, "latn")
        XCTAssertEqual(279.formatted(.number.locale(locale)), "279")
        let arab = DigitStyle.arabicIndic.locale(base: base, uiLanguage: "en")
        XCTAssertEqual(279.formatted(.number.locale(arab)), "٢٧٩")
    }

    func testParsingAcceptsEveryDigitStyle() {
        XCTAssertEqual(Digits.parse("١٨"), 18)
        XCTAssertEqual(Digits.parse("۱۸"), 18)
        XCTAssertEqual(Digits.parse("18"), 18)
        XCTAssertNil(Digits.parse("الكهف"))
        XCTAssertEqual(Digits.westernized("صفحة ٢٧٩"), "صفحة 279")
    }

    func testSurahSearchWithArabicIndicDigits() throws {
        let surahs = try XCTUnwrap(LayoutStore.hafsDevPack).surahs
        XCTAssertEqual(SurahSearch.filter(surahs, query: "١٨").map(\.number), [18])
    }

    func testCopyReferenceAndHizbFollowTheSetting() {
        let arab = DigitStyle.arabicIndic.locale(base: base, uiLanguage: "en")
        XCTAssertEqual(AyahText.copyText(words: ["ٱلْحَمْدُ"], ayah: AyahRef(surah: 2, ayah: 6), locale: arab), "ٱلْحَمْدُ [٢:٦]")
        XCTAssertEqual(AyahText.copyText(words: ["ٱلْحَمْدُ"], ayah: AyahRef(surah: 2, ayah: 6)), "ٱلْحَمْدُ [2:6]")
        XCTAssertEqual(PageProgress.HizbQuarter(hizb: 45, quarter: 3).label(locale: arab), "٤٥ ¾")
    }
}
