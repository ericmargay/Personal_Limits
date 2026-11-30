import Foundation
import Observation
import WatchConnectivity
import WidgetKit

/// Recibe las lecturas y los avisos del iPhone y los guarda en el App Group del
/// reloj para que la app y las complicaciones los lean.
@MainActor
@Observable
final class WatchSessionManager: NSObject, WCSessionDelegate {
    static let shared = WatchSessionManager()

    private(set) var usages: [ProviderUsage] = []
    private(set) var alerts: [ProviderAlert] = []
    private(set) var lastSync: Date?
    private(set) var isRefreshing = false
    private(set) var errorMessage: String?

    override init() {
        super.init()
        reloadFromCache()
    }

    func activate() {
        guard WCSession.isSupported() else { return }
        WCSession.default.delegate = self
        WCSession.default.activate()
    }

    func reloadFromCache() {
        usages = UsageCache.ordered()
        alerts = AlertCenter.currentAlerts()
        lastSync = UsageCache.lastRefresh
    }

    /// Pide al iPhone una lectura nueva (solo si está alcanzable).
    func requestRefresh() {
        let session = WCSession.default
        guard session.activationState == .activated, session.isReachable else {
            errorMessage = String(localized: "El iPhone no está alcanzable ahora mismo.")
            return
        }
        isRefreshing = true
        errorMessage = nil
        session.sendMessage(["action": "refresh"], replyHandler: { [weak self] reply in
            Task { @MainActor in
                self?.apply(reply)
                self?.isRefreshing = false
            }
        }, errorHandler: { [weak self] error in
            Task { @MainActor in
                self?.errorMessage = error.localizedDescription
                self?.isRefreshing = false
            }
        })
    }

    private func apply(_ payload: [String: Any]) {
        guard let data = payload["usages"] as? Data,
              let received = try? JSONDecoder().decode([ProviderUsage].self, from: data) else { return }
        let receivedKeys = Set(received.map(\.key))
        for key in UsageCache.loadAll().keys where !receivedKeys.contains(key) {
            UsageCache.remove(key)
        }
        received.forEach { UsageCache.save($0) }
        UsageCache.replaceErrors(messages: payload["errors"] as? [String: String] ?? [:],
                                 kinds: payload["errorKinds"] as? [String: String] ?? [:])
        if let status = payload["status"] as? Data {
            StatusCache.save(status)
        }
        if let sentAt = payload["sentAt"] as? Double {
            UsageCache.lastRefresh = Date(timeIntervalSince1970: sentAt)
        } else {
            UsageCache.lastRefresh = Date()
        }
        reloadFromCache()
        WidgetCenter.shared.reloadAllTimelines()
    }

    // MARK: WCSessionDelegate (llegan en hilos de fondo)

    nonisolated func session(_ session: WCSession, activationDidCompleteWith activationState: WCSessionActivationState, error: Error?) {
        let context = session.receivedApplicationContext
        Task { @MainActor in self.apply(context) }
    }

    nonisolated func session(_ session: WCSession, didReceiveApplicationContext applicationContext: [String: Any]) {
        Task { @MainActor in self.apply(applicationContext) }
    }

    nonisolated func session(_ session: WCSession, didReceiveUserInfo userInfo: [String: Any] = [:]) {
        Task { @MainActor in self.apply(userInfo) }
    }
}
