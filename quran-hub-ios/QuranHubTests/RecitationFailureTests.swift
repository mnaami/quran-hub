import XCTest
@testable import QuranHub

/// The real player against a server that refuses connections: the failure must surface
/// (it used to look like endless playing) and Retry / pause must behave.
@MainActor
final class RecitationFailureTests: XCTestCase {
    private func unreachableReciter() throws -> Reciter {
        let json = #"{"id":"test-unreachable","name_en":"T","name_ar":"T","riwayah":"hafs","base_url":"http://127.0.0.1:9/","basmala_file":null}"#
        return try JSONDecoder().decode(Reciter.self, from: Data(json.utf8))
    }

    private func waitFor(_ timeout: TimeInterval, _ condition: () -> Bool) async -> Bool {
        let end = Date.now.addingTimeInterval(timeout)
        while Date.now < end {
            if condition() { return true }
            try? await Task.sleep(for: .milliseconds(100))
        }
        return condition()
    }

    func testFailedLoadSurfacesAnErrorAndPauseCancelsRetrying() async throws {
        let store = try XCTUnwrap(Mushaf.store(for: .hafs))
        let player = RecitationPlayer.shared
        defer { player.stop() }
        player.play(from: AyahRef(surah: 1, ayah: 1), reciter: try unreachableReciter(), store: store)
        let failed = await waitFor(15) { player.error != nil }
        XCTAssertTrue(failed, "a refused connection must set the error")
        XCTAssertEqual(player.error, .serverUnreachable)
        XCTAssertFalse(player.isPlaying)
        XCTAssertTrue(player.wantsToPlay, "still wants sound, so it can resume by itself")
        XCTAssertEqual(player.currentAyah, AyahRef(surah: 1, ayah: 1))

        player.pause()
        XCTAssertFalse(player.wantsToPlay)
        try await Task.sleep(for: .seconds(5))
        XCTAssertNotNil(player.error, "a paused player doesn't retry by itself")
    }

    func testRetryKeepsTheSameAyah() async throws {
        let store = try XCTUnwrap(Mushaf.store(for: .hafs))
        let player = RecitationPlayer.shared
        defer { player.stop() }
        player.play(from: AyahRef(surah: 1, ayah: 3), reciter: try unreachableReciter(), store: store)
        let failed = await waitFor(15) { player.error != nil }
        XCTAssertTrue(failed)
        player.retry()
        XCTAssertEqual(player.currentAyah, AyahRef(surah: 1, ayah: 3))
        XCTAssertTrue(player.wantsToPlay)
        let failedAgain = await waitFor(15) { player.error != nil }
        XCTAssertTrue(failedAgain, "the retried item is watched too")
    }
}
