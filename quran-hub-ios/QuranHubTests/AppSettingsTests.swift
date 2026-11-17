import XCTest
@testable import QuranHub

final class AppSettingsTests: XCTestCase {
    private var defaults: UserDefaults!

    override func setUp() {
        super.setUp()
        defaults = UserDefaults(suiteName: #file)
        defaults.removePersistentDomain(forName: #file)
    }

    func testDefaults() {
        let settings = AppSettings(defaults: defaults)
        XCTAssertEqual(settings.riwayah, .hafs)
        XCTAssertEqual(settings.mode, .text)
        XCTAssertEqual(settings.currentPage(for: .hafs), 1)
    }

    func testPersistsChoicesAndLastPagePerRiwayah() {
        let settings = AppSettings(defaults: defaults)
        settings.riwayah = .warsh
        settings.lastPage[.hafs] = 42
        settings.lastPage[.warsh] = 7

        let reloaded = AppSettings(defaults: defaults)
        XCTAssertEqual(reloaded.riwayah, .warsh)
        XCTAssertEqual(reloaded.currentPage(for: .hafs), 42)
        XCTAssertEqual(reloaded.currentPage(for: .warsh), 7)
    }

    func testCurrentPageIsClamped() {
        let settings = AppSettings(defaults: defaults)
        settings.lastPage[.hafs] = 10_000
        XCTAssertEqual(settings.currentPage(for: .hafs), Riwayah.hafs.pageCount)
    }

    func testAyahRefOrdering() {
        XCTAssertLessThan(AyahRef(surah: 1, ayah: 7), AyahRef(surah: 2, ayah: 1))
        XCTAssertLessThan(AyahRef(surah: 2, ayah: 1), AyahRef(surah: 2, ayah: 2))
    }
}
