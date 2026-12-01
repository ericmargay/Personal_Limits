import Foundation

/// Identificadores compartidos por la app, el widget y el reloj.
///
/// El App Group no está escrito aquí: sale de `PL_APP_GROUP` en
/// Config/*.xcconfig, que llega a cada target por la clave `PLAppGroup` de su
/// Info.plist (y a los `.entitlements` por la misma variable). Así cualquiera
/// puede compilar con sus propios identificadores sin tocar el código.
enum AppConfig {
    /// App Group: comparte la caché de uso, el historial y los tokens entre
    /// app y widget.
    static let appGroup: String = {
        if let group = Bundle.main.object(forInfoDictionaryKey: "PLAppGroup") as? String,
           !group.isEmpty, !group.contains("$(") {
            return group
        }
        return "group.com.example.personallimits"
    }()

    /// Un App Group también sirve como grupo de acceso al llavero sin prefijo de
    /// Team ID, así que app y widget comparten tokens solo con el entitlement de
    /// App Groups (no hace falta "Keychain Sharing").
    static let keychainAccessGroup = appGroup
    static let keychainService = "PersonalLimits"

    /// Debe coincidir con `BGTaskSchedulerPermittedIdentifiers` del Info.plist
    /// de la app, que también se deriva del identificador.
    static let backgroundRefreshTaskID = (Bundle.main.bundleIdentifier ?? "personallimits") + ".refresh"

    /// Varios hosts de tokens están detrás de Cloudflare y responden 403 a
    /// clientes sin User-Agent reconocible.
    static let userAgent = "PersonalLimits/1.0 (iOS; monitor personal de uso)"

    /// Servicio Bonjour que anuncia el firmware del ESP32.
    static let deviceServiceType = "_limits._tcp"

    static let widgetKind = "PersonalLimitsWidget"

    /// Estado remoto (docs/status.json en GitHub Pages). Permite avisar a todos
    /// los usuarios en minutos si un proveedor bloquea el endpoint o exige volver
    /// a iniciar sesión, sin esperar a una revisión de la App Store.
    static let statusURL = URL(string: "https://ericmargay.github.io/Personal_Limits/status.json")!
}
