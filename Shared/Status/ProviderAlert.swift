import Foundation

/// Aviso visible en app, widget y reloj: combina el estado remoto (`status.json`)
/// con los errores locales guardados en la caché compartida. El estado remoto
/// tiene prioridad: si el desarrollador marca un proveedor como `blocked`, no se
/// le pide al usuario que vuelva a iniciar sesión inútilmente.
struct ProviderAlert: Identifiable, Hashable, Sendable {
    enum Kind: String, Hashable, Sendable {
        case reauth, blocked, degraded, info, error

        init(state: ServiceStatus.State) {
            switch state {
            case .reauth: self = .reauth
            case .blocked: self = .blocked
            case .degraded: self = .degraded
            case .ok, .info: self = .info
            }
        }

        /// `subject` es lo que falla: "Claude", "Claude · ana" o nada (aviso global).
        func defaultTitle(for subject: String?) -> String {
            let name = subject ?? "Personal Limits"
            switch self {
            case .reauth: return String(localized: "\(name): vuelve a iniciar sesión")
            case .blocked: return String(localized: "\(name) no disponible")
            case .degraded: return String(localized: "\(name): datos poco fiables")
            case .info: return name
            case .error: return String(localized: "\(name): sin datos")
            }
        }

        var defaultMessage: String {
            switch self {
            case .reauth: return String(localized: "El proveedor ha invalidado las sesiones. Conecta de nuevo desde Ajustes en el iPhone.")
            case .blocked: return String(localized: "El proveedor ha cerrado el acceso a los límites. Estamos buscando una alternativa; consulta el estado del servicio.")
            case .degraded: return String(localized: "El proveedor ha cambiado su respuesta y los porcentajes pueden no ser correctos.")
            case .info: return String(localized: "")
            case .error: return String(localized: "No se pudo interpretar la respuesta del proveedor.")
            }
        }

        /// Texto corto para widgets y complicaciones.
        var shortText: String {
            switch self {
            case .reauth: return String(localized: "Inicia sesión de nuevo")
            case .blocked: return String(localized: "No disponible")
            case .degraded: return String(localized: "Datos poco fiables")
            case .info: return String(localized: "Aviso")
            case .error: return String(localized: "Sin datos")
            }
        }

        var symbolName: String {
            switch self {
            case .reauth: return "person.crop.circle.badge.exclamationmark"
            case .blocked: return "xmark.octagon.fill"
            case .degraded, .error: return "exclamationmark.triangle.fill"
            case .info: return "info.circle.fill"
            }
        }
    }

    /// `nil` = aviso global de la app.
    var provider: ProviderID?
    var kind: Kind
    var title: String
    var message: String
    var url: URL?
    /// Cuenta concreta (sesión caducada, error de lectura). `nil` en los avisos
    /// de `status.json`, que valen para todas las cuentas del proveedor.
    var account: AccountKey? = nil
    /// Nombre de lo que falla para textos cortos ("Claude · ana").
    var subject: String? = nil

    var id: String { "\(account?.rawValue ?? provider?.rawValue ?? "global").\(kind.rawValue)" }
    var needsSignIn: Bool { kind == .reauth }
    var shortText: String { kind.shortText }
    var symbolName: String { kind.symbolName }
    /// "Claude: Inicia sesión de nuevo" para espacios pequeños.
    var compactText: String {
        guard let name = subject ?? provider?.displayName else { return title }
        return "\(name): \(kind.shortText)"
    }
}

extension Array where Element == ProviderAlert {
    /// El aviso de esa cuenta o, si no hay, el de su proveedor.
    func first(for account: AccountKey) -> ProviderAlert? {
        first { $0.account == account } ?? first { $0.account == nil && $0.provider == account.provider }
    }

    var global: ProviderAlert? {
        first { $0.provider == nil }
    }
}

enum AlertCenter {
    /// Avisos vigentes. `connected` limita los avisos a las cuentas que el
    /// usuario tiene conectadas; si es nil se deduce de la caché (reloj).
    static func currentAlerts(connected: [AccountKey]? = nil) -> [ProviderAlert] {
        let status = StatusCache.load()
        let messages = UsageCache.errors()
        let kinds = UsageCache.errorKinds()
        let usages = UsageCache.loadAll()
        let known = connected ?? Array(Set(usages.keys).union(kinds.keys)).sorted()
        let names = known.map { key in
            AccountDescriptor(key: key, nickname: AccountNames.nickname(for: key) ?? usages[key]?.nickname,
                              label: usages[key]?.account)
        }

        var alerts: [ProviderAlert] = []

        if let global = status?.globalNotice {
            let kind = ProviderAlert.Kind(state: global.state)
            alerts.append(ProviderAlert(provider: nil, kind: kind,
                                        title: global.title ?? kind.defaultTitle(for: nil),
                                        message: global.message ?? kind.defaultMessage,
                                        url: global.url.flatMap(URL.init(string:))))
        }

        for provider in ProviderID.allCases {
            let accounts = known.filter { $0.provider == provider }
            guard !accounts.isEmpty else { continue }
            // El aviso remoto manda sobre los errores locales de todas sus cuentas.
            if let notice = status?.notice(for: provider) {
                let kind = ProviderAlert.Kind(state: notice.state)
                alerts.append(ProviderAlert(provider: provider, kind: kind,
                                            title: notice.title ?? kind.defaultTitle(for: provider.displayName),
                                            message: notice.message ?? kind.defaultMessage,
                                            url: notice.url.flatMap(URL.init(string:)),
                                            subject: provider.displayName))
                continue
            }
            for account in accounts {
                guard let raw = kinds[account] else { continue }
                let kind: ProviderAlert.Kind
                switch raw {
                case "reauth": kind = .reauth
                case "error": kind = .error
                default: continue
                }
                let subject = AccountNaming.title(for: account, in: names)
                alerts.append(ProviderAlert(provider: provider, kind: kind,
                                            title: kind.defaultTitle(for: subject),
                                            message: messages[account] ?? kind.defaultMessage,
                                            url: nil, account: account, subject: subject))
            }
        }
        return alerts
    }
}
