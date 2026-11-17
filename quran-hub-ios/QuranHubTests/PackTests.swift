import XCTest
@testable import QuranHub

final class PackTests: XCTestCase {
    private var root: URL!

    override func setUpWithError() throws {
        root = FileManager.default.temporaryDirectory.appendingPathComponent("packs-\(UUID().uuidString)")
    }

    override func tearDownWithError() throws {
        try? FileManager.default.removeItem(at: root)
    }

    private func fixture(_ name: String) throws -> URL {
        try XCTUnwrap(Bundle(for: Self.self).url(forResource: name, withExtension: "zip"))
    }

    private func info(sha: String = "a0e504cb45ac3040e44a1afb854ffd71e24606f82a1a8ed4c2b374ece754e106",
                      version: Int = 1, files: [String] = ["p5.ttf", "p6.ttf"]) -> PackInfo {
        PackInfo(id: "hafs-fonts-01", version: version, riwayah: "hafs", kind: "fonts", title: "Hafs juz 1",
                 titleAr: "حفص - الجزء ١", pages: [5, 6], url: "packs/hafs-fonts-01-v1.zip", sha256: sha,
                 size: 229, installedSize: 2003, files: files, minAppVersion: "0.1.0")
    }

    func testZipExtractsStoredAndDeflatedEntries() throws {
        let dir = root.appendingPathComponent("out")
        let names = try ZipArchive.extract(try fixture("test-pack"), to: dir)
        XCTAssertEqual(names.sorted(), ["p5.ttf", "p6.ttf"])
        XCTAssertEqual(try Data(contentsOf: dir.appendingPathComponent("p5.ttf")), Data(String(repeating: "font five ", count: 200).utf8))
        XCTAssertEqual(try String(contentsOf: dir.appendingPathComponent("p6.ttf"), encoding: .utf8), "six")
    }

    func testZipRefusesPathTraversal() throws {
        XCTAssertThrowsError(try ZipArchive.extract(try fixture("evil-pack"), to: root.appendingPathComponent("evil")))
        XCTAssertFalse(FileManager.default.fileExists(atPath: root.appendingPathComponent("escape.txt").path))
    }

    func testInstallVerifiesChecksumAndRecordsVersion() throws {
        let storage = PackStorage(root: root)
        XCTAssertThrowsError(try storage.install(zip: try fixture("test-pack"), info: info(sha: String(repeating: "0", count: 64))))
        XCTAssertTrue(storage.installed.isEmpty)

        try storage.install(zip: try fixture("test-pack"), info: info())
        XCTAssertEqual(storage.installed["hafs-fonts-01"]?.version, 1)
        XCTAssertEqual(storage.usedBytes, 2003)
        // Page lookups only inside the pack's page range.
        XCTAssertNotNil(storage.file(named: "p5.ttf", kind: "fonts", page: 5))
        XCTAssertNil(storage.file(named: "p5.ttf", kind: "fonts", page: 7))
        XCTAssertNil(storage.file(named: "p5.ttf", kind: "layout"))

        // An update replaces the files and the version; state survives a reload.
        try storage.install(zip: try fixture("test-pack"), info: info(version: 2))
        XCTAssertEqual(PackStorage(root: root).installed["hafs-fonts-01"]?.version, 2)

        try storage.remove("hafs-fonts-01")
        XCTAssertTrue(PackStorage(root: root).installed.isEmpty)
        XCTAssertFalse(FileManager.default.fileExists(atPath: storage.directory(for: "hafs-fonts-01").path))
    }

    func testInstallRejectsUnexpectedFiles() throws {
        let storage = PackStorage(root: root)
        XCTAssertThrowsError(try storage.install(zip: try fixture("test-pack"), info: info(files: ["p5.ttf"])))
    }

    func testManifestDecodingAndAppVersionFilter() throws {
        let json = """
        {"schemaVersion": 1, "generatedAt": "2026-11-17T00:00:00+00:00", "minAppVersion": "0.1.0", "packs": [
          {"id": "core", "version": 1, "riwayah": null, "kind": "core", "title": "Core", "titleAr": "الأساسيات",
           "pages": null, "url": "packs/core-v1.zip", "sha256": "x", "size": 1, "installedSize": 1,
           "files": ["sura_names.ttf"], "minAppVersion": "0.1.0"},
          {"id": "future", "version": 1, "riwayah": "hafs", "kind": "fonts", "title": "F", "titleAr": "F",
           "pages": [1, 21], "url": "packs/future-v1.zip", "sha256": "x", "size": 1, "installedSize": 1,
           "files": [], "minAppVersion": "9.0.0"}]}
        """
        let manifest = try JSONDecoder().decode(PackManifest.self, from: Data(json.utf8))
        XCTAssertEqual(manifest.usable(appVersion: "0.1.0").map(\.id), ["core"])
        XCTAssertEqual(manifest.packs[1].pageRange, 1...21)
        XCTAssertNil(manifest.packs[0].riwayahValue)
        XCTAssertEqual(AppVersion.compare("0.10.0", "0.9.1"), .orderedDescending)
        XCTAssertEqual(AppVersion.compare("1.0", "1.0.0"), .orderedSame)
        XCTAssertEqual(AppVersion.compare("0.1.0", "0.2"), .orderedAscending)
    }
}
