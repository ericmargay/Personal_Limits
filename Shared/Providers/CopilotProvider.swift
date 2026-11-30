import Foundation

/// GitHub Copilot.
///
/// Inicio de sesión con el flujo de dispositivo de GitHub usando el cliente
/// público de la extensión de Copilot para editores: la app muestra un código,
/// el usuario lo introduce en github.com/login/device y la app sondea hasta
/// recibir el token. La cuota se lee de `api.github.com/copilot_internal/user`,
/// el mismo endpoint (no documentado) que usa VS Code.
struct CopilotProvider: UsageProvider {
    let id: ProviderID = .copilot
    var signInMethod: SignInMethod { .deviceCode }

    static let clientID = "Iv1.b507a08c87ecfe98"
    static let deviceCodeURL = URL(string: "https://github.com/login/device/code")!
    static let tokenURL = URL(string: "https://github.com/login/oauth/access_token")!
    static let usageURL = URL(string: "https://api.github.com/copilot_internal/user")!
    static let userURL = URL(string: "https://api.github.com/user")!

    // MARK: Código de dispositivo

    struct DeviceCode: Sendable, Identifiable {
        let deviceCode: String
        let userCode: String
        let verificationURL: URL
        let interval: TimeInterval
        let expiresAt: Date
        var id: String { userCode }
    }

    func requestDeviceCode() async throws -> DeviceCode {
        var request = URLRequest(url: Self.deviceCodeURL)
        request.httpMethod = "POST"
        request.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")
        request.httpBody = HTTP.formBody(["client_id": Self.clientID, "scope": "read:user"])
        let data = try await HTTP.json(request)
        guard let obj = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
              let deviceCode = obj["device_code"] as? String,
              let userCode = obj["user_code"] as? String else {
            throw ProviderError.badResponse(String(localized: "GitHub no devolvió un código de dispositivo"))
        }
        let url = (obj["verification_uri"] as? String).flatMap(URL.init(string:))
            ?? URL(string: "https://github.com/login/device")!
        return DeviceCode(deviceCode: deviceCode, userCode: userCode, verificationURL: url,
                          interval: (obj["interval"] as? Double) ?? 5,
                          expiresAt: Date().addingTimeInterval((obj["expires_in"] as? Double) ?? 900))
    }

    /// Sondea hasta que el usuario introduce el código y devuelve la credencial
    /// (sin guardarla).
    func pollForToken(_ code: DeviceCode) async throws -> Credential {
        var interval = code.interval
        while Date() < code.expiresAt {
            try await Task.sleep(for: .seconds(interval))
            var request = URLRequest(url: Self.tokenURL)
            request.httpMethod = "POST"
            request.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")
            request.httpBody = HTTP.formBody([
                "client_id": Self.clientID,
                "device_code": code.deviceCode,
                "grant_type": "urn:ietf:params:oauth:grant-type:device_code",
            ])
            guard let (data, _) = try? await HTTP.data(for: request),
                  let obj = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else { continue }

            if let token = obj["access_token"] as? String {
                var credential = Credential(accessToken: token, source: .oauth)
                if let info = await accountInfo(token: token) {
                    credential.accountLabel = info.label
                }
                return credential
            }
            switch obj["error"] as? String {
            case "authorization_pending": continue
            case "slow_down": interval += 5
            case "access_denied": throw CancellationError()
            case "expired_token": break
            default: continue
            }
        }
        throw ProviderError.badResponse(String(localized: "El código de GitHub caducó. Vuelve a intentarlo."))
    }

    // MARK: Uso

    private func authorized(_ url: URL, token: String) -> URLRequest {
        var request = URLRequest(url: url)
        request.setValue("token \(token)", forHTTPHeaderField: "Authorization")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.setValue("vscode/1.99.0", forHTTPHeaderField: "Editor-Version")
        request.setValue("copilot-chat/0.26.0", forHTTPHeaderField: "Editor-Plugin-Version")
        request.setValue("2025-04-01", forHTTPHeaderField: "X-GitHub-Api-Version")
        return request
    }

    func fetchUsage(token: String, credential: Credential) async throws -> ProviderUsage {
        let data = try await HTTP.json(authorized(Self.usageURL, token: token))
        guard let obj = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else {
            throw ProviderError.badResponse(String(localized: "JSON de Copilot no reconocido"))
        }
        let windows = Self.windows(from: obj)
        guard !windows.isEmpty else {
            throw ProviderError.badResponse(String(localized: "Esta cuenta no tiene cuotas de Copilot"))
        }
        let plan = (obj["copilot_plan"] as? String).map(Self.planName)
        return ProviderUsage(provider: id, account: credential.accountLabel, plan: plan,
                             windows: windows, fetchedAt: Date())
    }

    static func windows(from obj: [String: Any]) -> [UsageWindow] {
        let order: [(String, String)] = [
            ("premium_interactions", String(localized: "Premium")),
            ("chat", String(localized: "Chat")),
            ("completions", String(localized: "Autocompletado")),
        ]
        var result: [UsageWindow] = []

        // Planes de pago: quota_snapshots con percent_remaining.
        if let snapshots = obj["quota_snapshots"] as? [String: Any] {
            let reset = HTTP.date(isoOrDay: (obj["quota_reset_date_utc"] as? String) ?? (obj["quota_reset_date"] as? String))
            for (key, label) in order {
                guard let snap = snapshots[key] as? [String: Any],
                      (snap["unlimited"] as? Bool) != true,
                      (snap["has_quota"] as? Bool) ?? true else { continue }
                let percent: Double?
                if let remaining = number(snap["percent_remaining"]) {
                    percent = 100 - remaining
                } else if let entitlement = number(snap["entitlement"]), entitlement > 0,
                          let remaining = number(snap["remaining"] ?? snap["quota_remaining"]) {
                    percent = (entitlement - remaining) / entitlement * 100
                } else {
                    percent = nil
                }
                if let percent {
                    result.append(UsageWindow(id: key, label: label, detail: String(localized: "este mes"),
                                              percent: percent, resetsAt: reset))
                }
            }
        }

        // Plan gratuito: monthly_quotas + limited_user_quotas (restantes).
        if result.isEmpty,
           let monthly = obj["monthly_quotas"] as? [String: Any],
           let remaining = obj["limited_user_quotas"] as? [String: Any] {
            let reset = HTTP.date(isoOrDay: obj["limited_user_reset_date"] as? String)
            for (key, label) in order {
                guard let total = number(monthly[key]), total > 0, let left = number(remaining[key]) else { continue }
                result.append(UsageWindow(id: key, label: label, detail: String(localized: "este mes"),
                                          percent: (total - left) / total * 100, resetsAt: reset))
            }
        }
        return result
    }

    private static func planName(_ raw: String) -> String {
        switch raw.lowercased() {
        case "individual": return "Pro"
        case "individual_pro": return "Pro+"
        case "free": return "Free"
        case "business": return "Business"
        case "enterprise": return "Enterprise"
        default: return raw.prefix(1).uppercased() + raw.dropFirst()
        }
    }

    func accountInfo(token: String) async -> AccountInfo? {
        var request = URLRequest(url: Self.userURL)
        request.setValue("token \(token)", forHTTPHeaderField: "Authorization")
        guard let data = try? await HTTP.json(request),
              let obj = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else { return nil }
        return AccountInfo(label: (obj["login"] as? String).map { "@\($0)" }, plan: nil)
    }

    private static func number(_ value: Any?) -> Double? {
        if let number = value as? NSNumber { return number.doubleValue }
        if let string = value as? String { return Double(string) }
        return nil
    }
}
