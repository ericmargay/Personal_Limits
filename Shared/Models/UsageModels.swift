import Foundation

/// Proveedores que la app sabe leer.
enum ProviderID: String, Codable, CaseIterable, Identifiable, Sendable {
    case claude
    case codex
    case cursor
    case copilot
    case grok

    var id: String { rawValue }

    var displayName: String {
        switch self {
        case .claude: return "Claude"
        case .codex: return "Codex"
        case .cursor: return "Cursor"
        case .copilot: return "Copilot"
        case .grok: return "Grok"
        }
    }

    var vendorName: String {
        switch self {
        case .claude: return "Anthropic"
        case .codex: return "OpenAI"
        case .cursor: return "Anysphere"
        case .copilot: return "GitHub"
        case .grok: return "xAI"
        }
    }

    var symbolName: String {
        switch self {
        case .claude: return "sparkles"
        case .codex: return "terminal"
        case .cursor: return "cursorarrow.rays"
        case .copilot: return "chevron.left.forwardslash.chevron.right"
        case .grok: return "atom"
        }
    }
}

/// Una ventana de límite ("sesión", "semana", …) de un proveedor.
struct UsageWindow: Codable, Hashable, Identifiable, Sendable {
    var id: String
    var label: String
    var detail: String?
    /// Porcentaje ya consumido de la ventana, 0–100.
    var percent: Double
    var resetsAt: Date?

    var clampedPercent: Double { min(max(percent, 0), 100) }
    var fraction: Double { clampedPercent / 100 }
}

/// Saldo de créditos de uso extra (lo que se cobra fuera de los límites del plan).
struct CreditInfo: Codable, Hashable, Sendable {
    var used: Double?
    var limit: Double?
    var percent: Double?
    var currency: String

    /// Porcentaje consumido, 0–100, calculado de los importes si no viene dado.
    var percentValue: Double {
        if let percent { return min(max(percent, 0), 100) }
        if let used, let limit, limit > 0 { return min(max(used / limit * 100, 0), 100) }
        return 0
    }

    var fraction: Double { percentValue / 100 }

    /// "1,20 US$ de 60,00 US$" o "12%" si solo hay porcentaje.
    var summary: String {
        if let used, let limit {
            let style = FloatingPointFormatStyle<Double>.Currency(code: currency)
            return String(localized: "\(used.formatted(style)) de \(limit.formatted(style))")
        }
        return String(localized: "\(Int(percentValue.rounded()))%")
    }
}

/// Lectura completa de un proveedor.
struct ProviderUsage: Codable, Hashable, Identifiable, Sendable {
    var provider: ProviderID
    var account: String?
    var plan: String?
    var windows: [UsageWindow]
    var fetchedAt: Date
    var credits: CreditInfo? = nil
    /// Hueco de la cuenta dentro del proveedor (`nil` = la primera). Opcional
    /// para poder leer cachés y paquetes del reloj de versiones anteriores.
    var slot: String? = nil
    /// Apodo que el usuario dio a la cuenta.
    var nickname: String? = nil

    var key: AccountKey { AccountKey(provider: provider, slot: slot ?? "") }
    var id: String { key.rawValue }
    var primary: UsageWindow? { windows.first }
    var secondary: UsageWindow? { windows.count > 1 ? windows[1] : nil }
    var highest: UsageWindow? { windows.max { $0.clampedPercent < $1.clampedPercent } }
}

enum ProviderError: LocalizedError, Sendable {
    case notConnected
    case sessionExpired
    case manualTokenExpired
    case unauthorized
    case rateLimited(retryAfter: TimeInterval?)
    case network(String)
    case badResponse(String)

    var errorDescription: String? {
        switch self {
        case .notConnected:
            return String(localized: "Proveedor no conectado.")
        case .sessionExpired:
            return String(localized: "La sesión caducó. Vuelve a conectar el proveedor.")
        case .manualTokenExpired:
            return String(localized: "El token pegado caducó. Pega uno nuevo o inicia sesión.")
        case .unauthorized:
            return String(localized: "El proveedor rechazó las credenciales.")
        case .rateLimited(let retry):
            if let retry, retry > 0 {
                return String(localized: "Demasiadas consultas. Reintenta en \(Int(retry.rounded(.up))) s.")
            }
            return String(localized: "Demasiadas consultas. Reintenta en unos minutos.")
        case .network(let detail):
            return String(localized: "Sin conexión: \(detail)")
        case .badResponse(let detail):
            return String(localized: "Respuesta inesperada: \(detail)")
        }
    }
}

extension ProviderError {
    /// Clasificación estable que se guarda en la caché compartida para que el
    /// widget y el reloj puedan avisar sin conocer el texto del error.
    var alertKind: String {
        switch self {
        case .notConnected, .sessionExpired, .manualTokenExpired, .unauthorized: return "reauth"
        case .rateLimited: return "rateLimited"
        case .network: return "network"
        case .badResponse: return "error"
        }
    }
}
