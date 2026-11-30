import AuthenticationServices
import Foundation
import UIKit

/// Ejecuta el OAuth completo: abre el puerto loopback, muestra Safari, captura
/// el redirect e intercambia el código. `ASWebAuthenticationSession` usa un
/// Safari real fuera de proceso, lo que permite pasar la comprobación anti-bot
/// de Claude (rechaza WKWebView embebidas).
@MainActor
final class ProviderSignIn: NSObject, ASWebAuthenticationPresentationContextProviding {

    enum Failure: LocalizedError {
        case cannotPresent
        case stateMismatch
        case portBusy(UInt16)

        var errorDescription: String? {
            switch self {
            case .cannotPresent:
                return String(localized: "No se pudo abrir la página de inicio de sesión.")
            case .stateMismatch:
                return String(localized: "La respuesta del proveedor no coincide con la petición. Inténtalo de nuevo.")
            case .portBusy(let port):
                return String(localized: "El puerto \(port) está ocupado y este proveedor lo exige para iniciar sesión.")
            }
        }
    }

    private var session: ASWebAuthenticationSession?

    /// OAuth con loopback (Claude, Codex, Grok) o aprobación con sondeo (Cursor).
    /// Copilot usa código de dispositivo y lo gestiona `UsageStore`.
    ///
    /// Devuelve la credencial sin guardarla: quien llama decide a qué cuenta
    /// pertenece. Con `privateSession` el navegador no usa las cookies de Safari,
    /// así se puede iniciar sesión con otra cuenta aunque ya haya una abierta.
    func signIn(_ provider: any UsageProvider, privateSession: Bool) async throws -> Credential {
        switch provider.signInMethod {
        case .oauth(let config):
            return try await signInOAuth(provider, config: config, privateSession: privateSession)
        case .browserPoll:
            guard let cursor = provider as? CursorProvider else { throw Failure.cannotPresent }
            return try await signInCursor(cursor, privateSession: privateSession)
        case .deviceCode:
            throw Failure.cannotPresent
        }
    }

    /// Abre la página de aprobación de Cursor y sondea en paralelo. Si el usuario
    /// cierra la hoja se da un margen breve por si acababa de aprobar.
    private func signInCursor(_ cursor: CursorProvider, privateSession: Bool) async throws -> Credential {
        let pending = cursor.beginLogin()
        let poll = Task { try await cursor.completeLogin(pending) }
        let session = ASWebAuthenticationSession(url: pending.url, callbackURLScheme: "personallimits") { _, error in
            guard error != nil else { return }
            Task {
                try? await Task.sleep(for: .seconds(5))
                poll.cancel()
            }
        }
        session.presentationContextProvider = self
        session.prefersEphemeralWebBrowserSession = privateSession
        self.session = session
        guard session.start() else {
            poll.cancel()
            throw Failure.cannotPresent
        }
        defer {
            session.cancel()
            self.session = nil
        }
        return try await poll.value
    }

    private func signInOAuth(_ provider: any UsageProvider, config: OAuthConfig,
                             privateSession: Bool) async throws -> Credential {
        let server = LoopbackServer()
        let port: UInt16
        do {
            port = try await server.start(fixedPort: config.fixedPort)
        } catch {
            if let fixed = config.fixedPort { throw Failure.portBusy(fixed) }
            throw error
        }
        defer { server.stop() }

        let request = await OAuthClient.shared.beginAuthorization(config: config, port: port)

        // El esquema propio nunca llega a dispararse: el redirect es
        // http://localhost y lo captura el servidor loopback. Este handler solo
        // sirve para saber que el usuario cerró la hoja.
        let session = ASWebAuthenticationSession(url: request.url, callbackURLScheme: "personallimits") { _, error in
            if let error { server.fail(error) }
        }
        session.presentationContextProvider = self
        // Normalmente reutiliza las cookies de Safari: si ya hay sesión, basta con
        // aprobar. Para añadir otra cuenta se abre sin cookies.
        session.prefersEphemeralWebBrowserSession = privateSession
        self.session = session
        guard session.start() else { throw Failure.cannotPresent }
        defer {
            session.cancel()
            self.session = nil
        }

        let callback = try await server.waitForCallback()
        guard callback.state == request.state else { throw Failure.stateMismatch }

        var credential = try await OAuthClient.shared.exchange(code: callback.code, state: callback.state,
                                                               request: request, config: config)
        if let info = await provider.accountInfo(token: credential.accessToken) {
            credential.accountLabel = info.label ?? credential.accountLabel
            credential.plan = info.plan ?? credential.plan
        }
        return credential
    }

    /// Cerrar la hoja no merece una alerta.
    static func isCancellation(_ error: Error) -> Bool {
        if error is CancellationError { return true }
        let nsError = error as NSError
        return nsError.domain == ASWebAuthenticationSessionErrorDomain
            && nsError.code == ASWebAuthenticationSessionError.canceledLogin.rawValue
    }

    // MARK: ASWebAuthenticationPresentationContextProviding

    func presentationAnchor(for session: ASWebAuthenticationSession) -> ASPresentationAnchor {
        let scene = UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .first { $0.activationState == .foregroundActive }
        return scene?.keyWindow ?? ASPresentationAnchor()
    }
}
