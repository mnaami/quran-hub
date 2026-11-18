import SwiftUI
import XCTest
@testable import QuranHub

final class PageThemeTests: XCTestCase {
    func testAutomaticFollowsTheAppearance() {
        XCTAssertEqual(PageTheme.automatic.resolved(.light), .sepia)
        XCTAssertEqual(PageTheme.automatic.resolved(.dark), .night)
        XCTAssertEqual(PageTheme.black.resolved(.light), .black)
    }

    func testDarkPagesUseLightInk() {
        XCTAssertTrue(PageTheme.night.style.isDark)
        XCTAssertTrue(PageTheme.black.style.isDark)
        XCTAssertFalse(PageTheme.sepia.style.isDark)
        var white: CGFloat = 0
        PageTheme.night.style.ink.getWhite(&white, alpha: nil)
        XCTAssertGreaterThan(white, 0.7)
    }

    func testOldSepiaThemeMigrates() throws {
        let defaults = try XCTUnwrap(UserDefaults(suiteName: "PageThemeTests"))
        defaults.removePersistentDomain(forName: "PageThemeTests")
        defaults.set("sepia", forKey: "settings.theme")
        let settings = AppSettings(defaults: defaults)
        XCTAssertEqual(settings.theme, .light)
        XCTAssertEqual(settings.pageTheme, .sepia)
        defaults.removePersistentDomain(forName: "PageThemeTests")
    }
}
