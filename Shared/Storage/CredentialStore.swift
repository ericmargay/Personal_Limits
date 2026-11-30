import Foundation
import Security

/// Almacén de credenciales por cuenta, compartido con el widget.
///
/// Cada cuenta es una entrada propia cuyo nombre es `AccountKey.rawValue`
/// ("claude", "claude.0abc123"); la primera cuenta de cada proveedor conserva el
/// nombre de siempre, así que las credenciales guardadas por versiones
/// anteriores se leen sin migrar.
///
/// En dispositivo real usa el llavero con el App Group como grupo de acceso.
/// El simulador no tiene perfil de aprovisionamiento y los grupos de acceso
/// fallan ahí, así que en simulador se guarda en el contenedor del App Group
/// para poder probar app y widget juntos mientras se desarrolla.
enum CredentialStore {

    #if targetEnvironment(simulator)

    private static let prefix = "credential."

    private static func key(_ account: AccountKey) -> String { prefix + account.rawValue }

    static func save(_ credential: Credential, for account: AccountKey) {
        guard let data = try? JSONEncoder().encode(credential) else { return }
        SharedDefaults.store.set(data, forKey: key(account))
    }

    static func load(_ account: AccountKey) -> Credential? {
        guard let data = SharedDefaults.store.data(forKey: key(account)) else { return nil }
        return try? JSONDecoder().decode(Credential.self, from: data)
    }

    static func clear(_ account: AccountKey) {
        SharedDefaults.store.removeObject(forKey: key(account))
    }

    /// Todas las cuentas con credencial, ordenadas.
    static var accounts: [AccountKey] {
        SharedDefaults.store.dictionaryRepresentation().keys
            .filter { $0.hasPrefix(prefix) }
            .compactMap { AccountKey(rawValue: String($0.dropFirst(prefix.count))) }
            .sorted()
    }

    #else

    private static func baseQuery(_ account: AccountKey? = nil) -> [String: Any] {
        var query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: AppConfig.keychainService,
            kSecAttrAccessGroup as String: AppConfig.keychainAccessGroup,
        ]
        if let account { query[kSecAttrAccount as String] = account.rawValue }
        return query
    }

    static func save(_ credential: Credential, for account: AccountKey) {
        guard let data = try? JSONEncoder().encode(credential) else { return }
        var query = baseQuery(account)
        SecItemDelete(query as CFDictionary)
        query[kSecValueData as String] = data
        // Legible tras el primer desbloqueo: necesario para la actualización en
        // segundo plano y para el widget con el teléfono bloqueado.
        query[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlock
        SecItemAdd(query as CFDictionary, nil)
    }

    static func load(_ account: AccountKey) -> Credential? {
        var query = baseQuery(account)
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: AnyObject?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess,
              let data = result as? Data else { return nil }
        return try? JSONDecoder().decode(Credential.self, from: data)
    }

    static func clear(_ account: AccountKey) {
        SecItemDelete(baseQuery(account) as CFDictionary)
    }

    /// Todas las cuentas con credencial, ordenadas. Solo lee los nombres de las
    /// entradas, no los tokens.
    static var accounts: [AccountKey] {
        var query = baseQuery()
        query[kSecReturnAttributes as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitAll
        var result: AnyObject?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess,
              let items = result as? [[String: Any]] else { return [] }
        return items
            .compactMap { ($0[kSecAttrAccount as String] as? String).flatMap(AccountKey.init(rawValue:)) }
            .sorted()
    }

    #endif

    static func accounts(for provider: ProviderID) -> [AccountKey] {
        accounts.filter { $0.provider == provider }
    }

    static func isConnected(_ account: AccountKey) -> Bool {
        load(account) != nil
    }

    static func clearAll() {
        accounts.forEach(clear)
    }
}
