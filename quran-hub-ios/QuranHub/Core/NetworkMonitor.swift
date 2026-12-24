import Foundation
import Network
import Observation

/// Whether the phone has a network and whether it is costly. Same as Android NetworkMonitor.
@MainActor
@Observable
final class NetworkMonitor {
    static let shared = NetworkMonitor()

    private(set) var isOnline = true
    /// Mobile data, a hotspot or Low Data Mode: prefer smaller files.
    private(set) var isExpensive = false
    @ObservationIgnored private var reconnectHandlers: [@MainActor () -> Void] = []
    @ObservationIgnored private let monitor = NWPathMonitor()

    private init() {
        monitor.pathUpdateHandler = { [weak self] path in
            let online = path.status == .satisfied
            let expensive = path.isExpensive || path.isConstrained
            Task { @MainActor in self?.update(online: online, expensive: expensive) }
        }
        monitor.start(queue: DispatchQueue(label: "com.quranhub.app.network"))
    }

    /// `handler` runs each time the network comes back.
    func onReconnect(_ handler: @escaping @MainActor () -> Void) { reconnectHandlers.append(handler) }

    private func update(online: Bool, expensive: Bool) {
        let cameBack = online && !isOnline
        isOnline = online
        isExpensive = online && expensive
        if cameBack { reconnectHandlers.forEach { $0() } }
    }
}

/// Settings › Downloads › "Download over Wi-Fi only" and Settings › Recitation › "Keep played audio"
/// (both on by default). Same as Android DownloadSettings.
enum DownloadSettings {
    static let wifiOnlyKey = "downloads.wifiOnly"
    static let keepPlayedKey = "downloads.keepPlayed"

    /// A streamed file, once fully fetched, is saved with the downloads.
    static var keepPlayed: Bool {
        get { UserDefaults.standard.object(forKey: keepPlayedKey) as? Bool ?? true }
        set { UserDefaults.standard.set(newValue, forKey: keepPlayedKey) }
    }

    static var wifiOnly: Bool {
        get { UserDefaults.standard.object(forKey: wifiOnlyKey) as? Bool ?? false }
        set { UserDefaults.standard.set(newValue, forKey: wifiOnlyKey) }
    }
}
