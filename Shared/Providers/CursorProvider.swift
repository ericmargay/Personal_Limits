import CryptoKit
import Foundation

/// Cursor.
///
/// El CLI de Cursor no usa redirect: abre `cursor.com/loginDeepControl` con un
/// reto PKCE, el usuario pulsa "Yes, Log In" y el cliente sondea
/// `api2.cursor.sh/auth/poll` hasta recibir el token. El uso se lee de la API web
/// del panel (`/api/usage-summary`), que autentica con la cookie de sesión
/// `WorkosCursorSessionToken = <userId>::<token>`.
///
/// Todo está deducido del cliente de Cursor y no está documentado.
struct CursorProvider: UsageProvider {
    let id: ProviderID = .cursor
    var signInMethod: SignInMethod { .browserPoll }

    static let loginURL = URL(string: "https://cursor.com/loginDeepControl")!
    static let pollURL = URL(string: "https://api2.cursor.sh/auth/poll")!
    static let usageURL = URL(string: "https://cursor.com/api/usage-summary")!
    static let meURL = URL(string: "https://cursor.com/api/auth/me")!

    // MARK: Inicio de sesión

    struct PendingLogin: Sendable {
        let url: URL
        let uuid: String
        let verifier: String
    }

    func beginLogin() -> PendingLogin {
        func base64URL(_ data: Data) -> String {
            data.base64EncodedString()
                .replacingOccurrences(of: "+", with: "-")
                .replacingOccurrences(of: "/", with: "_")
                .replacingOccurrences(of: "=", with: "")
        }
        var bytes = Data(count: 32)
        _ = bytes.withUnsafeMutableBytes { SecRandomCopyBytes(kSecRandomDefault, 32, $0.baseAddress!) }
        let verifier = base64URL(bytes)
        let challenge = base64URL(Data(SHA256.hash(data: Data(verifier.utf8))))
        let uuid = UUID().uuidString.lowercased()

        var components = URLComponents(url: Self.loginURL, resolvingAgainstBaseURL: false)!
        components.queryItems = [
            URLQueryItem(name: "challenge", value: challenge),
            URLQueryItem(name: "uuid", value: uuid),
            URLQueryItem(name: "mode", value: "login"),
        ]
        return PendingLogin(url: components.url!, uuid: uuid, verifier: verifier)
    }

    /// Sondea hasta que el usuario aprueba (máx. 3 min) y devuelve la credencial
    /// (sin guardarla). Se detiene si la tarea se cancela.
    func completeLogin(_ pending: PendingLogin) async throws -> Credential {
        let deadline = Date().addingTimeInterval(180)
        while Date() < deadline {
            try Task.checkCancellation()
            var components = URLComponents(url: Self.pollURL, resolvingAgainstBaseURL: false)!
            components.queryItems = [
                URLQueryItem(name: "uuid", value: pending.uuid),
                URLQueryItem(name: "verifier", value: pending.verifier),
            ]
            if let data = try? await HTTP.json(URLRequest(url: components.url!)),
               let obj = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
               let token = obj["accessToken"] as? String, !token.isEmpty {
                let claims = JWT.claims(token)
                var credential = Credential(accessToken: token,
                                            expiresAt: JWT.expiry(in: claims),
                                            accountLabel: obj["email"] as? String,
                                            accountID: Self.userID(authID: obj["authId"] as? String, claims: claims),
                                            source: .oauth)
                if let info = await accountInfo(token: token, userID: credential.accountID) {
                    credential.accountLabel = info.label ?? credential.accountLabel
                    credential.plan = info.plan
                }
                return credential
            }
            try await Task.sleep(for: .seconds(2))
        }
        throw ProviderError.badResponse(String(localized: "Se agotó el tiempo esperando la aprobación en Cursor."))
    }

    /// "auth0|user_01ABC" -> "user_01ABC".
    private static func userID(authID: String?, claims: [String: Any]?) -> String? {
        let raw = authID ?? (claims?["sub"] as? String)
        return raw?.split(separator: "|").last.map(String.init)
    }

    // MARK: Uso

    private func request(_ url: URL, token: String, userID: String?) -> URLRequest {
        var request = URLRequest(url: url)
        let cookieValue = userID.map { "\($0)%3A%3A\(token)" } ?? token
        request.setValue("WorkosCursorSessionToken=\(cookieValue)", forHTTPHeaderField: "Cookie")
        request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        request.setValue("https://cursor.com", forHTTPHeaderField: "Origin")
        return request
    }

    func fetchUsage(token: String, credential: Credential) async throws -> ProviderUsage {
        let data = try await HTTP.json(request(Self.usageURL, token: token, userID: credential.accountID))
        guard let obj = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else {
            throw ProviderError.badResponse(String(localized: "JSON de Cursor no reconocido"))
        }
        let resetsAt = Self.cycleEnd(obj)
        let individual = obj["individualUsage"] as? [String: Any]
        let plan = individual?["plan"] as? [String: Any]

        var windows: [UsageWindow] = []
        let planPercent = Self.number(plan?["totalPercentUsed"])
            ?? Self.ratio(plan?["used"], plan?["limit"])
            ?? Self.number(obj["planUsagePercent"]) ?? Self.number(obj["usagePercent"])
        if let planPercent {
            windows.append(UsageWindow(id: "plan", label: String(localized: "Plan"),
                                       detail: String(localized: "ciclo de facturación"),
                                       percent: planPercent, resetsAt: resetsAt))
        }
        if let auto = Self.number(plan?["autoPercentUsed"]) {
            windows.append(UsageWindow(id: "auto", label: String(localized: "Auto"),
                                       detail: String(localized: "modelo automático"), percent: auto, resetsAt: resetsAt))
        }
        if let api = Self.number(plan?["apiPercentUsed"]) {
            windows.append(UsageWindow(id: "api", label: String(localized: "Modelos de pago"),
                                       detail: String(localized: "modelos con coste de API"), percent: api, resetsAt: resetsAt))
        }
        guard !windows.isEmpty else { throw ProviderError.badResponse(String(localized: "sin ventanas de uso")) }

        // Uso bajo demanda (importes en céntimos).
        var credits: CreditInfo?
        if let onDemand = individual?["onDemand"] as? [String: Any],
           (onDemand["enabled"] as? Bool) ?? true,
           let limit = Self.number(onDemand["limit"]), limit > 0 {
            credits = CreditInfo(used: (Self.number(onDemand["used"]) ?? 0) / 100, limit: limit / 100,
                                 percent: nil, currency: "USD")
        }

        let membership = (obj["membershipType"] as? String).map { $0.prefix(1).uppercased() + $0.dropFirst() }
        return ProviderUsage(provider: id, account: credential.accountLabel, plan: membership ?? credential.plan,
                             windows: windows, fetchedAt: Date(), credits: credits)
    }

    func accountInfo(token: String) async -> AccountInfo? {
        await accountInfo(token: token, userID: Self.userID(authID: nil, claims: JWT.claims(token)))
    }

    private func accountInfo(token: String, userID: String?) async -> AccountInfo? {
        guard let data = try? await HTTP.json(request(Self.meURL, token: token, userID: userID)),
              let obj = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else { return nil }
        return AccountInfo(label: obj["email"] as? String, plan: nil)
    }

    // MARK: Helpers

    private static func number(_ value: Any?) -> Double? {
        if let number = value as? NSNumber { return number.doubleValue }
        if let string = value as? String { return Double(string) }
        return nil
    }

    private static func ratio(_ used: Any?, _ limit: Any?) -> Double? {
        guard let used = number(used), let limit = number(limit), limit > 0 else { return nil }
        return used / limit * 100
    }

    private static func cycleEnd(_ obj: [String: Any]) -> Date? {
        for key in ["billingCycleEnd", "nextResetTimestampUtc", "periodEnd"] {
            if let string = obj[key] as? String, let date = HTTP.date(isoOrDay: string) { return date }
            if let date = HTTP.date(epochSecondsOrMillis: number(obj[key])) { return date }
        }
        return nil
    }
}
