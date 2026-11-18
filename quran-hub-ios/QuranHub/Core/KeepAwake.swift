import Foundation

/// When the reader keeps the screen on (Settings › Reading › Keep screen on while reading).
enum KeepAwake {
    /// After this long without a touch, and with no recitation playing, the phone may sleep again.
    static let idleLimit: TimeInterval = 20 * 60

    static func shouldKeepAwake(enabled: Bool, readerVisible: Bool, foreground: Bool,
                                audioPlaying: Bool, idleFor: TimeInterval) -> Bool {
        enabled && readerVisible && foreground && (audioPlaying || idleFor < idleLimit)
    }
}
