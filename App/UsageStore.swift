import Foundation
import Observation
import WidgetKit

/// Estado observable de la pantalla principal y de ajustes.
@MainActor
@Observable
final class UsageStore {
    /// Una tarjeta del panel: una cuenta conectada.
    struct Card: Identifiable {
        let account: AccountKey
        var usage: ProviderUsage?
        var error: String?
        /// "Claude" o "Claude · ana" si hay varias cuentas de Claude.
        var title: String
        /// Apodo o, si no hay, el nombre corto que distingue la cuenta.
        var name: String?
        /// Correo o usuario que devuelve el proveedor.
        var label: String?

        var provider: ProviderID { account.provider }
        var id: AccountKey { account }
    }

    struct Connection {
        var label: String?
        var source: Credential.Source
        var expiresAt: Date?
        var nickname: String?
    }

    /// Resultado de un inicio de sesión que conviene explicar.
    struct ConnectNotice: Identifiable {
        var title: String
        var message: String
        var id: String { title + message }
    }

    /// Código de GitHub pendiente de introducir (Copilot); la UI lo muestra en una hoja.
    struct DeviceCodePrompt: Identifiable {
        var code: CopilotProvider.DeviceCode
        /// Ya hay otra cuenta de GitHub conectada: hay que avisar de cambiarla en el navegador.
        var hasOtherAccounts: Bool
        var id: String { code.id }
    }

    private(set) var cards: [Card] = []
    private(set) var connections: [AccountKey: Connection] = [:]
    private(set) var alerts: [ProviderAlert] = []
    private(set) var isRefreshing = false
    private(set) var lastRefresh: Date?
    /// Cuánto subió cada ventana en las últimas 24 h, según el historial.
    private(set) var trends: [AccountKey: [String: Double]] = [:]
    private(set) var deviceCodePrompt: DeviceCodePrompt?
    var connectNotice: ConnectNotice?

    private let browserSignIn = ProviderSignIn()
    private var deviceLoginTask: Task<Credential, Error>?

    init() {
        reloadFromCache()
    }

    // MARK: Lectura

    /// Relee caché, credenciales y avisos sin tocar la red.
    func reloadFromCache() {
        let usages = UsageCache.loadAll()
        let errors = UsageCache.errors()
        var connections: [AccountKey: Connection] = [:]
        for account in CredentialStore.accounts {
            guard let credential = CredentialStore.load(account) else { continue }
            connections[account] = Connection(label: credential.accountLabel ?? usages[account]?.account,
                                              source: credential.source,
                                              expiresAt: credential.expiresAt,
                                              nickname: AccountNames.nickname(for: account))
        }
        let names = Self.descriptors(connections)
        self.connections = connections
        cards = connections.keys.sorted().map { account in
            Card(account: account, usage: usages[account], error: errors[account],
                 title: AccountNaming.title(for: account, in: names),
                 name: AccountNaming.shortName(for: account, in: names),
                 label: connections[account]?.label)
        }
        alerts = AlertCenter.currentAlerts(connected: connections.keys.sorted())
        lastRefresh = UsageCache.lastRefresh
        trends = Self.dailyTrends(for: connections.keys.sorted())
    }

    /// Cuentas conectadas de un proveedor, de la más antigua a la más nueva.
    func accounts(for provider: ProviderID) -> [AccountKey] {
        connections.keys.filter { $0.provider == provider }.sorted()
    }

    func title(for account: AccountKey) -> String {
        AccountNaming.title(for: account, in: Self.descriptors(connections))
    }

    func shortName(for account: AccountKey) -> String? {
        AccountNaming.shortName(for: account, in: Self.descriptors(connections))
    }

    private static func descriptors(_ connections: [AccountKey: Connection]) -> [AccountDescriptor] {
        connections.map { AccountDescriptor(key: $0.key, nickname: $0.value.nickname, label: $0.value.label) }
    }

    private static func dailyTrends(for accounts: [AccountKey]) -> [AccountKey: [String: Double]] {
        let archive = UsageHistory.load()
        let now = Date()
        let start = now.addingTimeInterval(-86_400)
        var result: [AccountKey: [String: Double]] = [:]
        for account in accounts {
            guard let history = archive.history(for: account) else { continue }
            var values: [String: Double] = [:]
            for series in history.series(since: start) where series.kind == .window {
                let summary = series.summary(from: start, to: now)
                if summary.span > 0 { values[series.id] = summary.consumed }
            }
            result[account] = values
        }
        return result
    }

    var globalAlerts: [ProviderAlert] { alerts.filter { $0.provider == nil } }

    func alert(for account: AccountKey) -> ProviderAlert? {
        alerts.first(for: account)
    }

    func refresh() async {
        guard !isRefreshing else { return }
        isRefreshing = true
        defer { isRefreshing = false }
        await UsageRefresher.refreshAll(allowTokenRefresh: true)
        reloadFromCache()
        WatchBridge.shared.sendCurrentSnapshot()
    }

    /// Refresca solo si la última lectura tiene más de `maxAge` segundos.
    func refreshIfStale(maxAge: TimeInterval = 180) async {
        reloadFromCache()
        if let last = lastRefresh, Date().timeIntervalSince(last) < maxAge, !cards.contains(where: { $0.usage == nil }),
           UsageCache.language == UsageCache.currentLanguage {
            return
        }
        await refresh()
    }

    // MARK: Cuentas

    /// Conecta una cuenta del proveedor: la primera o una más.
    func addAccount(_ provider: ProviderID) async throws {
        try await performSignIn(provider, reconnecting: nil)
    }

    /// Vuelve a iniciar sesión en una cuenta (sesión caducada).
    func reconnect(_ account: AccountKey) async throws {
        try await performSignIn(account.provider, reconnecting: account)
    }

    /// Inicia sesión, decide a qué cuenta corresponde y lee el uso.
    ///
    /// Si el proveedor ya tiene otra cuenta conectada, el navegador se abre sin
    /// cookies: si no, reutilizaría esa sesión y no habría forma de entrar con
    /// otra cuenta.
    private func performSignIn(_ provider: ProviderID, reconnecting target: AccountKey?) async throws {
        let implementation = ProviderRegistry.provider(for: provider)
        let hasOtherAccounts = CredentialStore.accounts(for: provider).contains { $0 != target }
        let credential: Credential
        if case .deviceCode = implementation.signInMethod, let copilot = implementation as? CopilotProvider {
            let code = try await copilot.requestDeviceCode()
            deviceCodePrompt = DeviceCodePrompt(code: code, hasOtherAccounts: hasOtherAccounts)
            defer {
                deviceCodePrompt = nil
                deviceLoginTask = nil
            }
            let task = Task { try await copilot.pollForToken(code) }
            deviceLoginTask = task
            credential = try await task.value
        } else {
            credential = try await browserSignIn.signIn(implementation, privateSession: hasOtherAccounts)
        }

        let resolution = AccountResolver.resolve(credential, provider: provider, preferred: target)
        CredentialStore.save(credential, for: resolution.key)
        connectNotice = Self.notice(for: resolution, target: target, provider: provider, credential: credential)

        // Buen momento para pedir permiso: acaba de conectar algo que puede dejar de funcionar.
        await AlertNotifier.requestAuthorizationIfNeeded()
        await refresh()
    }

    private static func notice(for resolution: AccountResolver.Resolution, target: AccountKey?,
                               provider: ProviderID, credential: Credential) -> ConnectNotice? {
        let label = credential.accountLabel ?? provider.displayName
        if resolution.alreadyConnected, resolution.key != target {
            return ConnectNotice(
                title: String(localized: "Esa cuenta ya estaba conectada"),
                message: String(localized: "La cuenta \(label) de \(provider.displayName) ya estaba conectada y se ha renovado su sesión. Para añadir otra, inicia sesión con una cuenta distinta."))
        }
        if let target, resolution.key != target {
            return ConnectNotice(
                title: String(localized: "Se añadió otra cuenta"),
                message: String(localized: "Iniciaste sesión con \(label), que no es la cuenta que había que reconectar, así que se ha añadido como cuenta nueva."))
        }
        return nil
    }

    func cancelDeviceLogin() {
        deviceLoginTask?.cancel()
    }

    /// Guarda una credencial pegada desde otro equipo y la prueba. Si falla, deja
    /// todo como estaba (incluida la cuenta que hubiera en ese hueco) y devuelve el error.
    func importCredential(_ credential: Credential, provider: ProviderID) async -> String? {
        let resolution = AccountResolver.resolve(credential, provider: provider, preferred: nil)
        let previous = CredentialStore.load(resolution.key)
        CredentialStore.save(credential, for: resolution.key)
        await refresh()
        guard let error = UsageCache.errors()[resolution.key] else { return nil }
        if let previous {
            CredentialStore.save(previous, for: resolution.key)
            await refresh()
        } else {
            disconnect(resolution.key)
        }
        return error
    }

    /// Apodo de la cuenta ("Trabajo"); vacío para volver a usar el correo.
    func rename(_ account: AccountKey, to name: String?) {
        AccountNames.setNickname(name, for: account)
        let nickname = AccountNames.nickname(for: account)
        UsageCache.update(account) { $0.nickname = nickname }
        reloadFromCache()
        WidgetCenter.shared.reloadAllTimelines()
        WatchBridge.shared.sendCurrentSnapshot()
    }

    /// Borra el token y la caché de la cuenta. El historial se conserva.
    func disconnect(_ account: AccountKey) {
        CredentialStore.clear(account)
        UsageCache.remove(account)
        AccountNames.setNickname(nil, for: account)
        reloadFromCache()
        WidgetCenter.shared.reloadAllTimelines()
        WatchBridge.shared.sendCurrentSnapshot()
    }
}
