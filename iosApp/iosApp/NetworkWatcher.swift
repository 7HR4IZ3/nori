import Foundation
import Network

/// Keeps "is the connection metered?" in UserDefaults for the Kotlin side (`IosNetworkMonitor`). Expensive covers
/// cellular and personal hotspots; constrained is Low Data Mode.
final class NetworkWatcher {
    static let shared = NetworkWatcher()

    private let monitor = NWPathMonitor()
    private let queue = DispatchQueue(label: "app.thraize.nori.network")

    func start() {
        monitor.pathUpdateHandler = { path in
            let metered = path.isExpensive || path.isConstrained || path.status != .satisfied
            UserDefaults.standard.set(metered, forKey: "nori.network.metered")
        }
        monitor.start(queue: queue)
    }
}
