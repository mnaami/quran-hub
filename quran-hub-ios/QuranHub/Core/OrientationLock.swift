import UIKit

/// Settings › Reading › Lock portrait: the app delegate asks this for the allowed orientations.
enum OrientationLock {
    static var isLocked = false

    static var mask: UIInterfaceOrientationMask { isLocked ? .portrait : .allButUpsideDown }

    /// Apply a change now (rotates back to portrait when locking while in landscape).
    @MainActor
    static func apply(_ locked: Bool) {
        isLocked = locked
        for case let scene as UIWindowScene in UIApplication.shared.connectedScenes {
            scene.keyWindow?.rootViewController?.setNeedsUpdateOfSupportedInterfaceOrientations()
            if locked { scene.requestGeometryUpdate(.iOS(interfaceOrientations: .portrait)) }
        }
    }
}
