import Foundation
import UserNotifications

/// Notificación local cuando aparece un aviso nuevo: el proveedor cambió o cerró
/// el endpoint, hay que volver a iniciar sesión o `status.json` publica un aviso.
/// Cada aviso se notifica una vez; si desaparece y vuelve, se notifica de nuevo.
/// La app y el widget pueden llamarlo a la vez: el identificador de la
/// notificación es el del aviso, así que una segunda entrega sustituye a la primera.
enum AlertNotifier {
    private static let enabledKey = "alerts.notify.enabled"
    private static let notifiedKey = "alerts.notified.v1"
    private static let firstSeenKey = "alerts.firstSeen.v1"

    /// Un error de lectura suelto (un 500, un JSON a medias) no merece aviso; solo
    /// se notifica si sigue ahí pasado este tiempo.
    private static let errorGracePeriod: TimeInterval = 30 * 60

    static var isEnabled: Bool {
        get { SharedDefaults.store.object(forKey: enabledKey) as? Bool ?? true }
        set { SharedDefaults.store.set(newValue, forKey: enabledKey) }
    }

    /// Pide permiso solo la primera vez; devuelve si se pueden enviar avisos.
    @discardableResult
    static func requestAuthorizationIfNeeded() async -> Bool {
        let center = UNUserNotificationCenter.current()
        switch await center.notificationSettings().authorizationStatus {
        case .notDetermined:
            return (try? await center.requestAuthorization(options: [.alert, .sound, .badge])) ?? false
        case .authorized, .provisional, .ephemeral:
            return true
        default:
            return false
        }
    }

    static func authorizationStatus() async -> UNAuthorizationStatus {
        await UNUserNotificationCenter.current().notificationSettings().authorizationStatus
    }

    /// Compara los avisos vigentes con los ya notificados y envía los nuevos.
    static func notifyNewAlerts(connected: [AccountKey]) async {
        let alerts = AlertCenter.currentAlerts(connected: connected)
        let now = Date()
        let activeIDs = Set(alerts.map(\.id))

        var notified = Set(SharedDefaults.store.stringArray(forKey: notifiedKey) ?? [])
        var firstSeen = (SharedDefaults.store.dictionary(forKey: firstSeenKey) as? [String: Date]) ?? [:]

        // Avisos resueltos: se olvidan y se retiran del centro de notificaciones.
        let resolved = notified.subtracting(activeIDs)
        if !resolved.isEmpty {
            UNUserNotificationCenter.current()
                .removeDeliveredNotifications(withIdentifiers: resolved.map(identifier))
        }
        notified.formIntersection(activeIDs)
        firstSeen = firstSeen.filter { activeIDs.contains($0.key) }

        var pending: [ProviderAlert] = []
        for alert in alerts where !notified.contains(alert.id) {
            let seen = firstSeen[alert.id] ?? now
            firstSeen[alert.id] = seen
            if alert.kind == .error, now.timeIntervalSince(seen) < errorGracePeriod { continue }
            if alert.kind == .info, alert.message.isEmpty { continue }
            pending.append(alert)
        }

        if isEnabled, !pending.isEmpty, await canDeliver() {
            for alert in pending {
                await deliver(alert)
                notified.insert(alert.id)
            }
        }

        SharedDefaults.store.set(Array(notified), forKey: notifiedKey)
        SharedDefaults.store.set(firstSeen, forKey: firstSeenKey)
    }

    static func reset() {
        SharedDefaults.store.removeObject(forKey: notifiedKey)
        SharedDefaults.store.removeObject(forKey: firstSeenKey)
    }

    private static func canDeliver() async -> Bool {
        switch await authorizationStatus() {
        case .authorized, .provisional, .ephemeral: return true
        default: return false
        }
    }

    private static func identifier(_ alertID: String) -> String { "alert.\(alertID)" }

    private static func deliver(_ alert: ProviderAlert) async {
        let content = UNMutableNotificationContent()
        content.title = alert.title
        content.body = alert.message.isEmpty ? alert.shortText : alert.message
        content.sound = .default
        content.threadIdentifier = alert.provider?.rawValue ?? "global"
        if let url = alert.url { content.userInfo = ["url": url.absoluteString] }
        let request = UNNotificationRequest(identifier: identifier(alert.id), content: content, trigger: nil)
        try? await UNUserNotificationCenter.current().add(request)
    }
}
