import XCTest
@testable import QuranHub

final class KeepAwakeTests: XCTestCase {
    private func keep(enabled: Bool = true, visible: Bool = true, foreground: Bool = true,
                      audio: Bool = false, idle: TimeInterval = 60) -> Bool {
        KeepAwake.shouldKeepAwake(enabled: enabled, readerVisible: visible, foreground: foreground,
                                  audioPlaying: audio, idleFor: idle)
    }

    func testOnWhileReading() { XCTAssertTrue(keep()) }
    func testOffWhenSettingOff() { XCTAssertFalse(keep(enabled: false)) }
    func testOffOutsideTheReader() { XCTAssertFalse(keep(visible: false)) }
    func testOffInBackground() { XCTAssertFalse(keep(foreground: false)) }
    func testSleepsAfterLongIdle() { XCTAssertFalse(keep(idle: 21 * 60)) }
    func testAudioKeepsItOnWhenIdle() { XCTAssertTrue(keep(audio: true, idle: 60 * 60)) }
}
