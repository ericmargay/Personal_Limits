import AppIntents

/// Una cuenta conectada, para elegirla al configurar el widget.
struct AccountEntity: AppEntity {
    static var typeDisplayRepresentation: TypeDisplayRepresentation = "Cuenta"
    static var defaultQuery = AccountEntityQuery()

    /// `AccountKey.rawValue`.
    var id: String
    /// "Claude · ana@empresa.com".
    var name: String

    var displayRepresentation: DisplayRepresentation {
        DisplayRepresentation(title: LocalizedStringResource(stringLiteral: name))
    }
}

struct AccountEntityQuery: EntityQuery {
    func entities(for identifiers: [AccountEntity.ID]) async throws -> [AccountEntity] {
        Self.all().filter { identifiers.contains($0.id) }
    }

    func suggestedEntities() async throws -> [AccountEntity] {
        Self.all()
    }

    /// Cuentas conectadas (y las que aún tienen lectura en caché), con el correo
    /// completo para distinguirlas en la lista.
    static func all() -> [AccountEntity] {
        let usages = UsageCache.loadAll()
        let keys = Set(CredentialStore.accounts).union(usages.keys).sorted()
        return keys.map { key in
            let nickname = AccountNames.nickname(for: key) ?? usages[key]?.nickname
            let label = usages[key]?.account ?? CredentialStore.load(key)?.accountLabel
            let detail = [nickname, label].compactMap { $0 }.joined(separator: " · ")
            let name = detail.isEmpty ? key.provider.displayName : "\(key.provider.displayName) · \(detail)"
            return AccountEntity(id: key.rawValue, name: name)
        }
    }
}
