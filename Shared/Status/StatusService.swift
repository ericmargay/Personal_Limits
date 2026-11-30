import Foundation

/// Descarga `status.json`. Si algo falla se conserva el último estado conocido.
/// (No se compila en los targets de watchOS: el reloj lo recibe del iPhone.)
enum StatusService {
    private static let session: URLSession = {
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 8
        config.timeoutIntervalForResource = 12
        config.waitsForConnectivity = false
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        return URLSession(configuration: config)
    }()

    static func refresh() async {
        guard var components = URLComponents(url: AppConfig.statusURL, resolvingAgainstBaseURL: false) else { return }
        // GitHub Pages cachea ~10 min; el parámetro evita respuestas viejas.
        components.queryItems = [URLQueryItem(name: "t", value: String(Int(Date().timeIntervalSince1970)))]
        guard let url = components.url else { return }
        var request = URLRequest(url: url)
        request.cachePolicy = .reloadIgnoringLocalCacheData

        guard let result = try? await HTTP.data(for: request, session: session),
              (200...299).contains(result.1.statusCode),
              (try? JSONDecoder().decode(ServiceStatus.self, from: result.0)) != nil else { return }
        StatusCache.save(result.0)
    }
}
