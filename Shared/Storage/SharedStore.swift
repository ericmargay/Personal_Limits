import Foundation

enum SharedDefaults {
    static let store: UserDefaults = UserDefaults(suiteName: AppConfig.appGroup) ?? .standard
}

/// Última lectura correcta por cuenta, compartida con el widget a través del
/// App Group para que pueda pintarse al instante y sin red. Las claves son las
/// de `AccountKey` ("claude", "claude.0abc123"), así que las cachés de cuando
/// solo había una cuenta por proveedor se siguen leyendo igual.
enum UsageCache {
    private static let usagesKey = "usages.v1"
    private static let errorsKey = "errors.v1"
    private static let errorKindsKey = "errorKinds.v1"
    private static let lastRefreshKey = "lastRefresh.v1"
    private static let languageKey = "language.v1"

    static func loadAll() -> [AccountKey: ProviderUsage] {
        guard let data = SharedDefaults.store.data(forKey: usagesKey),
              let raw = try? JSONDecoder().decode([String: ProviderUsage].self, from: data) else {
            return [:]
        }
        var result: [AccountKey: ProviderUsage] = [:]
        for (key, var value) in raw {
            guard let account = AccountKey(rawValue: key), account.provider == value.provider else { continue }
            value.slot = account.isPrimary ? nil : account.slot
            result[account] = value
        }
        return result
    }

    /// Lecturas ordenadas por proveedor y antigüedad de la cuenta.
    static func ordered() -> [ProviderUsage] {
        loadAll().sorted { $0.key < $1.key }.map(\.value)
    }

    static func load(_ account: AccountKey) -> ProviderUsage? {
        loadAll()[account]
    }

    static func save(_ usage: ProviderUsage) {
        var all = loadAll()
        all[usage.key] = usage
        persist(all)
    }

    /// Cambia una lectura guardada sin volver a pedirla (p. ej. al renombrar).
    static func update(_ account: AccountKey, _ change: (inout ProviderUsage) -> Void) {
        var all = loadAll()
        guard var usage = all[account] else { return }
        change(&usage)
        all[account] = usage
        persist(all)
    }

    static func remove(_ account: AccountKey) {
        var all = loadAll()
        all[account] = nil
        persist(all)
        setError(nil, for: account)
    }

    private static func persist(_ all: [AccountKey: ProviderUsage]) {
        let raw = Dictionary(uniqueKeysWithValues: all.map { ($0.key.rawValue, $0.value) })
        guard let data = try? JSONEncoder().encode(raw) else { return }
        SharedDefaults.store.set(data, forKey: usagesKey)
    }

    // MARK: Errores

    private static func stringMap(_ key: String) -> [AccountKey: String] {
        guard let raw = SharedDefaults.store.dictionary(forKey: key) as? [String: String] else { return [:] }
        var result: [AccountKey: String] = [:]
        for (key, value) in raw {
            if let account = AccountKey(rawValue: key) { result[account] = value }
        }
        return result
    }

    /// Mensaje legible del último fallo por cuenta.
    static func errors() -> [AccountKey: String] { stringMap(errorsKey) }

    /// Tipo del último fallo (`reauth`, `rateLimited`, `network`, `error`).
    static func errorKinds() -> [AccountKey: String] { stringMap(errorKindsKey) }

    static func setError(_ message: String?, kind: String? = nil, for account: AccountKey) {
        var messages = (SharedDefaults.store.dictionary(forKey: errorsKey) as? [String: String]) ?? [:]
        var kinds = (SharedDefaults.store.dictionary(forKey: errorKindsKey) as? [String: String]) ?? [:]
        messages[account.rawValue] = message
        kinds[account.rawValue] = message == nil ? nil : (kind ?? "error")
        SharedDefaults.store.set(messages, forKey: errorsKey)
        SharedDefaults.store.set(kinds, forKey: errorKindsKey)
    }

    /// Mapas tal como se guardan, para enviarlos al reloj.
    static func rawErrors() -> (messages: [String: String], kinds: [String: String]) {
        ((SharedDefaults.store.dictionary(forKey: errorsKey) as? [String: String]) ?? [:],
         (SharedDefaults.store.dictionary(forKey: errorKindsKey) as? [String: String]) ?? [:])
    }

    /// Sustituye todos los errores (lo usa el reloj con lo que envía el iPhone).
    static func replaceErrors(messages: [String: String], kinds: [String: String]) {
        SharedDefaults.store.set(messages, forKey: errorsKey)
        SharedDefaults.store.set(kinds, forKey: errorKindsKey)
    }

    /// Idioma en que se guardaron las etiquetas de la última lectura ("Sesión",
    /// "Semana"…). Si el usuario cambia de idioma se vuelve a leer al abrir la app.
    static var language: String? {
        get { SharedDefaults.store.string(forKey: languageKey) }
        set { SharedDefaults.store.set(newValue, forKey: languageKey) }
    }

    static var currentLanguage: String { Bundle.main.preferredLocalizations.first ?? "es" }

    static var lastRefresh: Date? {
        get { SharedDefaults.store.object(forKey: lastRefreshKey) as? Date }
        set { SharedDefaults.store.set(newValue, forKey: lastRefreshKey) }
    }

    static func clearAll() {
        for key in [usagesKey, errorsKey, errorKindsKey, lastRefreshKey, languageKey] {
            SharedDefaults.store.removeObject(forKey: key)
        }
    }
}

/// Apodos de las cuentas ("Trabajo", "Personal"). Viven en el App Group para que
/// el widget los vea; al reloj y al ESP32 les llegan dentro de cada lectura.
enum AccountNames {
    private static let key = "accounts.nicknames.v1"

    private static var all: [String: String] {
        (SharedDefaults.store.dictionary(forKey: key) as? [String: String]) ?? [:]
    }

    static func nickname(for account: AccountKey) -> String? {
        all[account.rawValue]
    }

    static func setNickname(_ name: String?, for account: AccountKey) {
        var names = all
        let trimmed = name?.trimmingCharacters(in: .whitespacesAndNewlines)
        names[account.rawValue] = (trimmed?.isEmpty ?? true) ? nil : trimmed
        SharedDefaults.store.set(names, forKey: key)
    }
}

/// Ajustes del ESP32, también en el App Group para que el widget pueda enviar.
enum DeviceSettings {
    private static let enabledKey = "device.enabled"
    private static let hostKey = "device.host"
    private static let lastPushKey = "device.lastPush"
    private static let lastErrorKey = "device.lastError"

    static var isEnabled: Bool {
        get { SharedDefaults.store.bool(forKey: enabledKey) }
        set { SharedDefaults.store.set(newValue, forKey: enabledKey) }
    }

    static var host: String {
        get { SharedDefaults.store.string(forKey: hostKey) ?? "limits.local" }
        set { SharedDefaults.store.set(newValue, forKey: hostKey) }
    }

    static var lastPushAt: Date? {
        get { SharedDefaults.store.object(forKey: lastPushKey) as? Date }
        set { SharedDefaults.store.set(newValue, forKey: lastPushKey) }
    }

    static var lastPushError: String? {
        get { SharedDefaults.store.string(forKey: lastErrorKey) }
        set { SharedDefaults.store.set(newValue, forKey: lastErrorKey) }
    }
}
