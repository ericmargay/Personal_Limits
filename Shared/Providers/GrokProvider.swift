import Foundation

/// Grok (xAI).
///
/// OAuth loopback como Claude. Los endpoints de autorización salen del documento
/// OIDC de xAI; el cliente es el público de grok-cli y el endpoint de
/// facturación no está documentado.
struct GrokProvider: UsageProvider {
    let id: ProviderID = .grok
    var signInMethod: SignInMethod { .oauth(Self.oauthConfig) }

    static let usageURL = URL(string: "https://cli-chat-proxy.grok.com/v1/billing?format=credits")!

    static let oauthConfig = OAuthConfig(
        clientID: "b1a00492-073a-47ea-816f-4c329264a828",
        authorizeURL: "https://auth.x.ai/oauth2/authorize",
        tokenURL: "https://auth.x.ai/oauth2/token",
        // Mismo conjunto que grok-cli; nada de permisos de escritura.
        scopes: "openid profile email offline_access grok-cli:access api:access",
        // Redirect registrado para el cliente de grok-cli: http://127.0.0.1:56121/callback.
        fixedPort: 56121,
        callbackPath: "/callback",
        extraAuthorizeParams: ["plan": "generic"],
        exchangeHeaders: [:],
        formEncodedTokenRequests: true,
        redirectHost: "127.0.0.1",
        sendsNonce: true
    )

    func fetchUsage(token: String, credential: Credential) async throws -> ProviderUsage {
        var request = URLRequest(url: Self.usageURL)
        request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        request.setValue("xai-grok-cli", forHTTPHeaderField: "x-xai-token-auth")
        let data = try await HTTP.json(request)
        guard let obj = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else {
            throw ProviderError.badResponse(String(localized: "JSON de Grok no reconocido"))
        }
        let config = obj["config"] as? [String: Any]
        let used = Self.amount(obj["onDemandUsed"])
        let cap = Self.amount(obj["onDemandCap"])

        var percent = Self.amount(config?["creditUsagePercent"])
        if percent == nil, let used, let cap, cap > 0 { percent = used / cap * 100 }

        let period = config?["currentPeriod"] as? [String: Any]
        let resetsAt = Self.date(period?["end"]) ?? Self.date(config?["billingPeriodEnd"])

        var windows: [UsageWindow] = []
        if let percent {
            windows.append(UsageWindow(id: "credits", label: String(localized: "Créditos"),
                                       detail: String(localized: "periodo de facturación"),
                                       percent: percent, resetsAt: resetsAt))
        }
        guard !windows.isEmpty else { throw ProviderError.badResponse(String(localized: "sin ventanas de uso")) }

        var credits: CreditInfo?
        if let used, let cap, cap > 0 {
            credits = CreditInfo(used: used, limit: cap, percent: nil, currency: "USD")
        }
        return ProviderUsage(provider: id, account: credential.accountLabel, plan: credential.plan,
                             windows: windows, fetchedAt: Date(), credits: credits)
    }

    /// Los importes llegan como número o envueltos en `{ "val": n }`.
    private static func amount(_ raw: Any?) -> Double? {
        if let number = raw as? NSNumber { return number.doubleValue }
        if let dict = raw as? [String: Any] { return (dict["val"] as? NSNumber)?.doubleValue }
        return nil
    }

    private static func date(_ raw: Any?) -> Date? {
        if let string = raw as? String { return HTTP.date(isoOrDay: string) }
        return HTTP.date(epochSecondsOrMillis: (raw as? NSNumber)?.doubleValue)
    }
}
