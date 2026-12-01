import Foundation

/// Enlaces públicos del proyecto (web en GitHub Pages y repositorio).
/// Si publicas tu propia versión, cámbialos por los tuyos.
enum StoreLinks {
    /// Sitio en GitHub Pages (Settings → Pages → rama master, carpeta /docs).
    static let website = URL(string: "https://ericmargay.github.io/Personal_Limits/")!
    static let privacyPolicy = URL(string: "https://ericmargay.github.io/Personal_Limits/privacy.html")!
    static let terms = URL(string: "https://ericmargay.github.io/Personal_Limits/terms.html")!
    static let support = URL(string: "https://ericmargay.github.io/Personal_Limits/support.html")!
    static let status = URL(string: "https://ericmargay.github.io/Personal_Limits/status.html")!
    static let firmware = URL(string: "https://github.com/ericmargay/Personal_Limits/tree/master/firmware")!
    /// Código fuente (licencia MIT).
    static let sourceCode = URL(string: "https://github.com/ericmargay/Personal_Limits")!
    /// Ficha en la App Store (rellena cuando esté publicada).
    static let appStore: URL? = nil
}
