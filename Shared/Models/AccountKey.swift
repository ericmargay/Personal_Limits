import Foundation

/// Una cuenta conectada: proveedor + hueco dentro de él.
///
/// La primera cuenta de cada proveedor usa el hueco vacío, así su clave en el
/// llavero, la caché, el historial y el ESP32 sigue siendo `claude`, `codex`…
/// igual que cuando solo se admitía una cuenta (no hace falta migrar nada). Las
/// demás usan `proveedor.hueco`, con el hueco en base 36 a partir de la fecha
/// de alta: se ordenan por antigüedad y caben en los 15 caracteres de id del
/// firmware del ESP32 ("copilot.0abc123").
struct AccountKey: Hashable, Comparable, Codable, Identifiable, Sendable, CustomStringConvertible {
    var provider: ProviderID
    var slot: String

    init(provider: ProviderID, slot: String = "") {
        self.provider = provider
        self.slot = slot
    }

    init?(rawValue: String) {
        let parts = rawValue.split(separator: ".", maxSplits: 1, omittingEmptySubsequences: false)
        guard let first = parts.first, let provider = ProviderID(rawValue: String(first)) else { return nil }
        let slot = parts.count > 1 ? String(parts[1]) : ""
        if parts.count > 1, slot.isEmpty { return nil }
        self.init(provider: provider, slot: slot)
    }

    var rawValue: String { slot.isEmpty ? provider.rawValue : "\(provider.rawValue).\(slot)" }
    var id: String { rawValue }
    var description: String { rawValue }

    /// La cuenta que ocupa el hueco original del proveedor.
    var isPrimary: Bool { slot.isEmpty }

    static func < (a: AccountKey, b: AccountKey) -> Bool {
        if a.provider != b.provider {
            let order = ProviderID.allCases
            return (order.firstIndex(of: a.provider) ?? 0) < (order.firstIndex(of: b.provider) ?? 0)
        }
        return a.slot < b.slot
    }

    /// Hueco nuevo para una cuenta adicional que no choque con `taken`.
    static func newSlot(for provider: ProviderID, date: Date = Date(), avoiding taken: Set<AccountKey>) -> AccountKey {
        var seconds = Int(date.timeIntervalSince1970)
        while true {
            let base36 = String(seconds, radix: 36)
            let slot = String(repeating: "0", count: max(0, 7 - base36.count)) + base36
            let key = AccountKey(provider: provider, slot: slot)
            if !taken.contains(key) { return key }
            seconds += 1
        }
    }

    // Se codifica como texto ("claude.0abc123") para que sirva de clave en JSON.
    init(from decoder: Decoder) throws {
        let container = try decoder.singleValueContainer()
        let raw = try container.decode(String.self)
        guard let key = AccountKey(rawValue: raw) else {
            throw DecodingError.dataCorruptedError(in: container, debugDescription: "Cuenta no válida: \(raw)")
        }
        self = key
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.singleValueContainer()
        try container.encode(rawValue)
    }
}

/// Lo necesario para nombrar una cuenta.
struct AccountDescriptor: Hashable, Sendable {
    var key: AccountKey
    /// Apodo que le puso el usuario ("Trabajo").
    var nickname: String?
    /// Correo o usuario que devuelve el proveedor.
    var label: String?
}

/// Nombres visibles de las cuentas. Si solo hay una cuenta de un proveedor se
/// muestra el proveedor a secas ("Claude"); si hay varias, se añade un nombre
/// corto: el apodo, la parte del correo antes de la arroba ("ana") o, si no se
/// conoce, "cuenta 2".
enum AccountNaming {
    static func shortName(for key: AccountKey, in accounts: [AccountDescriptor]) -> String? {
        guard let me = accounts.first(where: { $0.key == key }) else { return nil }
        if let nickname = me.nickname?.trimmingCharacters(in: .whitespacesAndNewlines), !nickname.isEmpty {
            return nickname
        }
        let siblings = accounts.filter { $0.key.provider == key.provider }.sorted { $0.key < $1.key }
        guard siblings.count > 1 else { return nil }
        if let label = me.label, !label.isEmpty {
            // Solo choca con las que también se muestran por su correo (no por apodo).
            let short = localPart(label)
            let clash = siblings.contains { other in
                other.key != key && (other.nickname ?? "").isEmpty && localPart(other.label) == short
            }
            return clash ? label : short
        }
        let index = (siblings.firstIndex { $0.key == key } ?? 0) + 1
        return String(localized: "cuenta \(index)")
    }

    /// "Claude" o "Claude · ana".
    static func title(for key: AccountKey, in accounts: [AccountDescriptor]) -> String {
        guard let short = shortName(for: key, in: accounts) else { return key.provider.displayName }
        return "\(key.provider.displayName) · \(short)"
    }

    private static func localPart(_ label: String?) -> String? {
        guard let label, !label.isEmpty else { return nil }
        return label.split(separator: "@").first.map(String.init) ?? label
    }
}

extension ProviderUsage {
    var descriptor: AccountDescriptor {
        AccountDescriptor(key: key, nickname: nickname, label: account)
    }
}

extension Array where Element == ProviderUsage {
    /// Nombre de la cuenta dentro de esta lista ("Claude" o "Claude · ana").
    func title(for usage: ProviderUsage) -> String {
        AccountNaming.title(for: usage.key, in: map(\.descriptor))
    }

    /// Solo la parte que distingue la cuenta ("ana"), o `nil` si no hace falta.
    func shortName(for usage: ProviderUsage) -> String? {
        AccountNaming.shortName(for: usage.key, in: map(\.descriptor))
    }
}
