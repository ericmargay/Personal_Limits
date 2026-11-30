import Foundation

/// Decide en qué cuenta se guarda una credencial recién obtenida.
///
/// Hasta iniciar sesión no se sabe con qué cuenta entró el usuario (el navegador
/// puede reutilizar una sesión abierta), así que el hueco se elige después:
/// 1. Si es una cuenta ya conectada (mismo id o mismo correo), se actualiza esa.
/// 2. Si se estaba reconectando una cuenta y no consta que sea otra, se usa esa.
/// 3. Si coincide con una cuenta desconectada que dejó historial, se reutiliza su
///    hueco para que el historial siga en el mismo sitio.
/// 4. Si el hueco principal del proveedor está libre y no tiene historial de otra
///    cuenta, se usa ese (la primera cuenta conserva las claves de siempre).
/// 5. Si no, un hueco nuevo.
enum AccountResolver {
    struct Identity: Equatable, Sendable {
        var label: String?
        var accountID: String?

        init(label: String?, accountID: String?) {
            self.label = label
            self.accountID = accountID
        }

        init(_ credential: Credential) {
            self.init(label: credential.accountLabel, accountID: credential.accountID)
        }

        var isKnown: Bool { normalizedLabel != nil || accountID != nil }

        var normalizedLabel: String? {
            guard let label = label?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased(),
                  !label.isEmpty else { return nil }
            return label
        }

        /// Mismo id de cuenta si ambos lo tienen (Codex distingue espacios de
        /// trabajo con el mismo correo); si no, mismo correo o usuario.
        func matches(_ other: Identity) -> Bool {
            if let a = accountID, let b = other.accountID { return a == b }
            guard let a = normalizedLabel, let b = other.normalizedLabel else { return false }
            return a == b
        }
    }

    struct Resolution: Equatable, Sendable {
        var key: AccountKey
        /// La cuenta ya estaba conectada: se actualizó en vez de añadir otra.
        var alreadyConnected: Bool
    }

    /// Núcleo sin efectos, para poder probarlo.
    /// - `connected`: cuentas del proveedor con credencial y su identidad.
    /// - `historical`: cuentas del proveedor con historial y su último correo.
    static func resolve(provider: ProviderID, identity: Identity, preferred: AccountKey?,
                        connected: [AccountKey: Identity], historical: [AccountKey: String?],
                        now: Date = Date()) -> Resolution {
        let connected = connected.filter { $0.key.provider == provider }
        let historical = historical.filter { $0.key.provider == provider }

        if let match = connected.keys.sorted().first(where: { connected[$0]!.matches(identity) }) {
            return Resolution(key: match, alreadyConnected: true)
        }

        if let preferred, preferred.provider == provider {
            let known = connected[preferred] ?? Identity(label: historical[preferred] ?? nil, accountID: nil)
            if !known.isKnown || !identity.isKnown {
                return Resolution(key: preferred, alreadyConnected: connected[preferred] != nil)
            }
        }

        let free = historical.keys.filter { connected[$0] == nil }.sorted()
        if let reused = free.first(where: { Identity(label: historical[$0] ?? nil, accountID: nil).matches(identity) }) {
            return Resolution(key: reused, alreadyConnected: false)
        }

        let primary = AccountKey(provider: provider)
        if connected[primary] == nil, (historical[primary] ?? nil) == nil {
            return Resolution(key: primary, alreadyConnected: false)
        }

        let taken = Set(connected.keys).union(historical.keys)
        return Resolution(key: AccountKey.newSlot(for: provider, date: now, avoiding: taken), alreadyConnected: false)
    }

    /// Lo mismo leyendo el llavero y el historial reales.
    static func resolve(_ credential: Credential, provider: ProviderID, preferred: AccountKey?) -> Resolution {
        var connected: [AccountKey: Identity] = [:]
        for key in CredentialStore.accounts(for: provider) {
            if let stored = CredentialStore.load(key) { connected[key] = Identity(stored) }
        }
        var historical: [AccountKey: String?] = [:]
        for (raw, history) in UsageHistory.load().providers {
            guard let key = AccountKey(rawValue: raw), key.provider == provider else { continue }
            historical[key] = history.account
        }
        return resolve(provider: provider, identity: Identity(credential), preferred: preferred,
                       connected: connected, historical: historical)
    }
}
