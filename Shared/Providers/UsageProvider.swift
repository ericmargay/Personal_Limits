import Foundation

struct AccountInfo: Sendable {
    var label: String?
    var plan: String?
}

/// Cómo se conecta un proveedor.
enum SignInMethod: Sendable {
    /// PKCE + redirect a un servidor loopback (Claude, Codex, Grok).
    case oauth(OAuthConfig)
    /// Se aprueba en la web del proveedor y la app sondea hasta recibir el token (Cursor).
    case browserPoll
    /// Código de dispositivo que el usuario introduce en la web (Copilot / GitHub).
    case deviceCode
}

/// Un origen de límites de uso.
protocol UsageProvider: Sendable {
    var id: ProviderID { get }
    var signInMethod: SignInMethod { get }

    /// Lee el uso con un token ya válido y lo convierte al modelo común.
    func fetchUsage(token: String, credential: Credential) async throws -> ProviderUsage

    /// Datos de cuenta opcionales tras iniciar sesión (etiqueta, plan).
    func accountInfo(token: String) async -> AccountInfo?
}

extension UsageProvider {
    func accountInfo(token: String) async -> AccountInfo? { nil }

    var oauth: OAuthConfig? {
        if case .oauth(let config) = signInMethod { return config }
        return nil
    }

    /// Flujo común para una cuenta: token válido → lectura → si 401, una
    /// renovación y reintento (solo para proveedores OAuth con refresh token).
    /// La lectura sale marcada con la cuenta y su apodo.
    func fetchUsage(account: AccountKey, allowTokenRefresh: Bool) async throws -> ProviderUsage {
        var usage = try await fetchRawUsage(account: account, allowTokenRefresh: allowTokenRefresh)
        usage.slot = account.isPrimary ? nil : account.slot
        usage.nickname = AccountNames.nickname(for: account)
        return usage
    }

    private func fetchRawUsage(account: AccountKey, allowTokenRefresh: Bool) async throws -> ProviderUsage {
        let client = OAuthClient.shared
        guard let stored = CredentialStore.load(account) else { throw ProviderError.notConnected }

        let token: String
        if let oauth {
            token = try await client.validAccessToken(account: account, config: oauth, allowRefresh: allowTokenRefresh)
        } else {
            guard !stored.isExpired else {
                throw stored.source == .manual ? ProviderError.manualTokenExpired : ProviderError.sessionExpired
            }
            token = stored.accessToken
        }
        let credential = CredentialStore.load(account) ?? stored

        do {
            return try await fetchUsage(token: token, credential: credential)
        } catch ProviderError.unauthorized {
            // Válido según nuestro reloj pero rechazado: una renovación forzada
            // cubre desfase horario y revocaciones del servidor.
            guard allowTokenRefresh, credential.canRefresh, let oauth else {
                throw credential.source == .manual ? ProviderError.manualTokenExpired : ProviderError.sessionExpired
            }
            let renewed = try await client.refresh(account: account, config: oauth, replacing: token)
            do {
                return try await fetchUsage(token: renewed.accessToken, credential: renewed)
            } catch ProviderError.unauthorized {
                throw ProviderError.sessionExpired
            }
        }
    }
}

enum ProviderRegistry {
    static let all: [any UsageProvider] = [
        ClaudeProvider(), CodexProvider(), CursorProvider(), CopilotProvider(), GrokProvider(),
    ]

    static func provider(for id: ProviderID) -> any UsageProvider {
        all.first { $0.id == id }!
    }
}
