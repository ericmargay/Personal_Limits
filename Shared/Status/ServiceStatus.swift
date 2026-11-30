import Foundation

/// Estado remoto publicado en `docs/status.json`.
///
/// ```json
/// {
///   "version": 1,
///   "updatedAt": "2026-09-23T12:00:00Z",
///   "global": { "state": "ok" },
///   "providers": {
///     "claude": { "state": "reauth", "title": "…", "message": "…", "url": "https://…" },
///     "codex":  { "state": "ok" }
///   }
/// }
/// ```
/// Estados: `ok`, `info`, `degraded` (datos poco fiables), `reauth` (hay que
/// volver a iniciar sesión), `blocked` (el proveedor cerró el acceso).
///
/// `title` y `message` aceptan un texto o un diccionario por idioma
/// (`{ "es": "…", "en": "…" }`); se usa el idioma del dispositivo, luego inglés,
/// luego español.
struct ServiceStatus: Codable, Sendable {
    enum State: String, Codable, Sendable {
        case ok, info, degraded, reauth, blocked

        init(from decoder: Decoder) throws {
            let raw = try decoder.singleValueContainer().decode(String.self)
            self = State(rawValue: raw.lowercased()) ?? .info
        }
    }

    struct Notice: Codable, Sendable, Hashable {
        var state: State
        var title: String?
        var message: String?
        var url: String?

        var isActive: Bool { state != .ok }

        init(state: State, title: String? = nil, message: String? = nil, url: String? = nil) {
            self.state = state
            self.title = title
            self.message = message
            self.url = url
        }

        init(from decoder: Decoder) throws {
            let container = try decoder.container(keyedBy: CodingKeys.self)
            state = try container.decodeIfPresent(State.self, forKey: .state) ?? .ok
            title = try container.decodeIfPresent(LocalizedText.self, forKey: .title)?.resolved
            message = try container.decodeIfPresent(LocalizedText.self, forKey: .message)?.resolved
            url = try container.decodeIfPresent(String.self, forKey: .url)
        }
    }

    var version: Int
    var updatedAt: String?
    var global: Notice?
    var providers: [String: Notice]

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        version = try container.decodeIfPresent(Int.self, forKey: .version) ?? 1
        updatedAt = try container.decodeIfPresent(String.self, forKey: .updatedAt)
        global = try container.decodeIfPresent(Notice.self, forKey: .global)
        providers = try container.decodeIfPresent([String: Notice].self, forKey: .providers) ?? [:]
    }

    var globalNotice: Notice? {
        guard let global, global.isActive else { return nil }
        return global
    }

    func notice(for provider: ProviderID) -> Notice? {
        guard let notice = providers[provider.rawValue], notice.isActive else { return nil }
        return notice
    }
}

/// Texto de `status.json`: una cadena o un diccionario idioma → cadena.
private struct LocalizedText: Decodable {
    var resolved: String?

    init(from decoder: Decoder) throws {
        let container = try decoder.singleValueContainer()
        if let plain = try? container.decode(String.self) {
            resolved = plain
            return
        }
        let variants = try container.decode([String: String].self)
        let preferred = Bundle.main.preferredLocalizations + Locale.preferredLanguages
        let candidates = preferred.flatMap { [$0.lowercased(), String($0.lowercased().prefix(2))] } + ["en", "es"]
        resolved = candidates.lazy.compactMap { variants[$0] }.first ?? variants.values.first
    }
}

/// Último `status.json` conocido, en el App Group para que widget y reloj lo lean.
enum StatusCache {
    private static let dataKey = "status.v1"
    private static let fetchedAtKey = "status.fetchedAt"

    static func rawData() -> Data? {
        SharedDefaults.store.data(forKey: dataKey)
    }

    static func load() -> ServiceStatus? {
        guard let data = rawData() else { return nil }
        return try? JSONDecoder().decode(ServiceStatus.self, from: data)
    }

    static func save(_ data: Data) {
        SharedDefaults.store.set(data, forKey: dataKey)
        SharedDefaults.store.set(Date(), forKey: fetchedAtKey)
    }

    static var fetchedAt: Date? {
        SharedDefaults.store.object(forKey: fetchedAtKey) as? Date
    }

    static func clear() {
        SharedDefaults.store.removeObject(forKey: dataKey)
        SharedDefaults.store.removeObject(forKey: fetchedAtKey)
    }
}
