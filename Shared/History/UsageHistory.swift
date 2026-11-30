import Foundation

// MARK: Modelo en disco

/// Una lectura de un proveedor tal como se guarda en el historial. Las claves
/// son de una letra para que el fichero ocupe poco: lo lee y escribe también el
/// widget en cada refresco.
struct HistorySample: Codable, Hashable, Sendable {
    var date: Date
    var windows: [HistoryValue]
    var credits: HistoryCredit?

    enum CodingKeys: String, CodingKey {
        case date = "t", windows = "w", credits = "c"
    }

    func value(for id: String) -> HistoryValue? {
        windows.first { $0.id == id }
    }
}

/// Porcentaje de una ventana ("five_hour", "seven_day"…) en una lectura.
struct HistoryValue: Codable, Hashable, Sendable {
    var id: String
    var percent: Double
    var resetsAt: Date?

    enum CodingKeys: String, CodingKey {
        case id = "i", percent = "p", resetsAt = "r"
    }
}

/// Créditos de uso extra en una lectura.
struct HistoryCredit: Codable, Hashable, Sendable {
    var percent: Double
    var used: Double?
    var limit: Double?

    enum CodingKeys: String, CodingKey {
        case percent = "p", used = "u", limit = "l"
    }
}

/// Nombre visible de una ventana. Se guarda aparte (no en cada lectura) y se
/// actualiza con la última lectura, así sigue el idioma actual de la app.
struct HistoryWindowInfo: Codable, Hashable, Sendable {
    var label: String
    var detail: String?
}

/// Historial de una cuenta.
struct ProviderHistory: Codable, Sendable {
    /// Ordenadas por fecha, sin repetidos.
    var samples: [HistorySample] = []
    /// Último correo o usuario de la cuenta. Sirve para nombrarla aunque ya esté
    /// desconectada y para volver a usar su hueco si se conecta de nuevo.
    var account: String?
    var windowInfo: [String: HistoryWindowInfo] = [:]
    /// Orden en que el proveedor devuelve sus ventanas (la de sesión primero).
    var windowOrder: [String] = []
    var currency: String?
}

struct HistoryArchive: Codable, Sendable {
    /// Por cuenta (`AccountKey.rawValue`). Se llama `providers` porque al
    /// principio había una cuenta por proveedor; la cuenta principal sigue usando
    /// el nombre del proveedor como clave.
    var providers: [String: ProviderHistory] = [:]
    var compactedAt: Date?

    func history(for account: AccountKey) -> ProviderHistory? {
        providers[account.rawValue]
    }

    /// Cuentas con lecturas guardadas, ordenadas.
    var accounts: [AccountKey] {
        providers.compactMap { key, history in
            history.samples.isEmpty ? nil : AccountKey(rawValue: key)
        }
        .sorted()
    }

    var sampleCount: Int {
        providers.values.reduce(0) { $0 + $1.samples.count }
    }
}

// MARK: Almacén

/// Historial de lecturas en un fichero JSON del App Group, compartido entre la
/// app y el widget. Solo vive en el dispositivo: no se sincroniza ni se envía.
///
/// Para que el fichero no crezca sin control:
/// - si una lectura repite los valores de las dos anteriores, se alarga ese
///   tramo en vez de añadir otra (las horas sin uso ocupan dos lecturas);
/// - las lecturas de más de una semana se reducen a una por hora, conservando
///   las de justo antes y justo después de cada reinicio para que el consumo
///   calculado no cambie;
/// - se borra lo que supera el plazo de conservación elegido en Ajustes.
enum UsageHistory {
    static let retentionChoices = [30, 90, 365]
    static let defaultRetentionDays = 90
    static let fullResolutionInterval: TimeInterval = 7 * 86_400
    static let maxSamplesPerProvider = 15_000

    private static let enabledKey = "history.enabled"
    private static let retentionKey = "history.retentionDays"

    static var isEnabled: Bool {
        get { SharedDefaults.store.object(forKey: enabledKey) as? Bool ?? true }
        set { SharedDefaults.store.set(newValue, forKey: enabledKey) }
    }

    static var retentionDays: Int {
        get {
            let days = SharedDefaults.store.integer(forKey: retentionKey)
            return days > 0 ? days : defaultRetentionDays
        }
        set { SharedDefaults.store.set(newValue, forKey: retentionKey) }
    }

    // MARK: Lectura

    /// Historial completo. Se decodifica una sola vez por versión del fichero.
    static func load() -> HistoryArchive {
        let stamp = currentStamp()
        cacheLock.lock()
        defer { cacheLock.unlock() }
        if let cached, cached.stamp == stamp { return cached.archive }
        let archive = (stamp == nil ? nil : readFromDisk()) ?? HistoryArchive()
        cached = (stamp, archive)
        return archive
    }

    /// Tamaño del fichero en bytes (para mostrarlo en Ajustes).
    static var fileSize: Int { currentStamp()?.size ?? 0 }

    // MARK: Escritura

    /// Añade las lecturas recién obtenidas. Llamar solo con datos frescos, no
    /// con los de la caché.
    static func record(_ usages: [ProviderUsage], now: Date = Date()) {
        guard isEnabled, !usages.isEmpty else { return }
        mutate { archive in
            for usage in usages {
                var history = archive.providers[usage.key.rawValue] ?? ProviderHistory()
                history.append(usage)
                archive.providers[usage.key.rawValue] = history
            }
            archive.prune(now: now, retentionDays: retentionDays)
        }
    }

    /// Borra el historial de una cuenta o, sin argumento, todo.
    static func clear(_ account: AccountKey? = nil) {
        mutate { archive in
            if let account {
                archive.providers[account.rawValue] = nil
            } else {
                archive.providers = [:]
            }
        }
    }

    /// Aplica de inmediato un plazo de conservación nuevo.
    static func applyRetention(now: Date = Date()) {
        mutate { $0.prune(now: now, retentionDays: retentionDays, force: true) }
    }

    // MARK: Fichero

    private static let directory: URL = {
        if let group = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: AppConfig.appGroup) {
            return group
        }
        return FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
    }()

    private static var fileURL: URL { directory.appendingPathComponent("usage-history.v1.json") }
    private static var backupURL: URL { directory.appendingPathComponent("usage-history.v1.unreadable.json") }
    private static var lockURL: URL { directory.appendingPathComponent("usage-history.lock") }

    private struct FileStamp: Equatable {
        var modified: Date
        var size: Int
    }

    private static let cacheLock = NSLock()
    nonisolated(unsafe) private static var cached: (stamp: FileStamp?, archive: HistoryArchive)?

    private static func currentStamp() -> FileStamp? {
        guard let attributes = try? FileManager.default.attributesOfItem(atPath: fileURL.path),
              let modified = attributes[.modificationDate] as? Date,
              let size = (attributes[.size] as? NSNumber)?.intValue else { return nil }
        return FileStamp(modified: modified, size: size)
    }

    /// `nil` si no hay fichero. Si existe pero no se entiende, se aparta una
    /// copia para no machacarlo al escribir la siguiente lectura.
    private static func readFromDisk() -> HistoryArchive? {
        guard let data = try? Data(contentsOf: fileURL) else { return nil }
        if let archive = try? JSONDecoder().decode(HistoryArchive.self, from: data) { return archive }
        try? FileManager.default.removeItem(at: backupURL)
        try? FileManager.default.copyItem(at: fileURL, to: backupURL)
        return nil
    }

    private static func mutate(_ change: (inout HistoryArchive) -> Void) {
        withFileLock {
            var archive = readFromDisk() ?? HistoryArchive()
            change(&archive)
            if archive.providers.isEmpty {
                try? FileManager.default.removeItem(at: fileURL)
            } else if let data = try? JSONEncoder().encode(archive) {
                try? data.write(to: fileURL, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
            }
            cacheLock.lock()
            cached = (currentStamp(), archive)
            cacheLock.unlock()
        }
    }

    /// Serializa las escrituras entre la app y el widget con `flock`. El bloqueo
    /// dura milisegundos; si otro proceso lo retiene más de ~1 s se escribe igual
    /// (la escritura es atómica, como mucho se pierde una lectura).
    private static func withFileLock(_ body: () -> Void) {
        try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let fd = open(lockURL.path, O_CREAT | O_RDWR, 0o600)
        guard fd >= 0 else { return body() }
        defer { close(fd) }   // cerrar el descriptor libera el bloqueo
        var attempts = 0
        while flock(fd, LOCK_EX | LOCK_NB) != 0, attempts < 50 {
            attempts += 1
            usleep(20_000)
        }
        body()
    }
}

// MARK: Añadir y podar

extension HistorySample {
    init(_ usage: ProviderUsage) {
        date = usage.fetchedAt.wholeSeconds
        windows = usage.windows.map {
            HistoryValue(id: $0.id, percent: $0.clampedPercent.roundedToTenth, resetsAt: $0.resetsAt?.wholeSeconds)
        }
        credits = usage.credits.map {
            HistoryCredit(percent: $0.percentValue.roundedToTenth,
                          used: $0.used.map { ($0 * 100).rounded() / 100 },
                          limit: $0.limit)
        }
    }

    /// Mismos valores que `other`. Ignora variaciones de hasta 2 min en la hora
    /// de reinicio (algunos proveedores la calculan a partir de "segundos que faltan").
    func hasSameValues(as other: HistorySample) -> Bool {
        guard windows.count == other.windows.count,
              credits?.percent == other.credits?.percent,
              credits?.used == other.credits?.used else { return false }
        for (a, b) in zip(windows, other.windows) {
            guard a.id == b.id, a.percent == b.percent else { return false }
            switch (a.resetsAt, b.resetsAt) {
            case (nil, nil): continue
            case let (x?, y?) where abs(x.timeIntervalSince(y)) <= 120: continue
            default: return false
            }
        }
        return true
    }
}

extension ProviderHistory {
    mutating func append(_ usage: ProviderUsage) {
        for window in usage.windows {
            windowInfo[window.id] = HistoryWindowInfo(label: window.label, detail: window.detail)
        }
        let ids = usage.windows.map(\.id)
        windowOrder = ids + windowOrder.filter { !ids.contains($0) }
        if let credits = usage.credits { currency = credits.currency }
        if let label = usage.account, !label.isEmpty { account = label }

        let sample = HistorySample(usage)
        guard let last = samples.last else {
            samples.append(sample)
            return
        }
        // Lectura repetida o más antigua (la app y el widget pueden solaparse).
        guard sample.date > last.date else { return }
        if samples.count >= 2, sample.hasSameValues(as: last), samples[samples.count - 2].hasSameValues(as: last) {
            samples[samples.count - 1] = sample
        } else {
            samples.append(sample)
        }
    }

    /// Deja como mucho una lectura por hora antes de `date`, pero conserva la
    /// primera, y las de justo antes y justo después de cada reinicio.
    mutating func compact(before date: Date) {
        let end = samples.firstIndex { $0.date >= date } ?? samples.count
        guard end > 2 else { return }
        func hour(_ sample: HistorySample) -> Int { Int(sample.date.timeIntervalSinceReferenceDate / 3600) }
        var kept: [HistorySample] = []
        kept.reserveCapacity(end)
        for index in 0..<end {
            let sample = samples[index]
            let next = index + 1 < samples.count ? samples[index + 1] : nil
            let previous = index > 0 ? samples[index - 1] : nil
            let lastOfHour = next.map { hour($0) != hour(sample) } ?? true
            let beforeReset = next.map { HistoryMath.isReset(from: sample, to: $0) } ?? false
            let afterReset = previous.map { HistoryMath.isReset(from: $0, to: sample) } ?? false
            if index == 0 || lastOfHour || beforeReset || afterReset {
                kept.append(sample)
            }
        }
        samples = kept + samples[end...]
    }
}

extension HistoryArchive {
    mutating func prune(now: Date, retentionDays: Int, force: Bool = false) {
        let cutoff = now.addingTimeInterval(-Double(retentionDays) * 86_400)
        let compactBefore = now.addingTimeInterval(-UsageHistory.fullResolutionInterval)
        let shouldCompact = force || compactedAt.map { now.timeIntervalSince($0) > 12 * 3600 } ?? true
        for (key, var history) in providers {
            history.samples.removeAll { $0.date < cutoff }
            if shouldCompact { history.compact(before: compactBefore) }
            let overflow = history.samples.count - UsageHistory.maxSamplesPerProvider
            if overflow > 0 { history.samples.removeFirst(overflow) }
            providers[key] = history.samples.isEmpty ? nil : history
        }
        if shouldCompact { compactedAt = now }
    }
}

// MARK: Reinicios

enum HistoryMath {
    /// ¿Se reinició la ventana entre dos lecturas seguidas? Sí si el porcentaje
    /// bajó, o si ya pasó la hora de reinicio anterior y la nueva es posterior.
    /// Una ventana que estaba a 0 no cuenta: no había nada que reiniciar.
    static func isReset(from a: HistoryValue, at aDate: Date, to b: HistoryValue, at bDate: Date) -> Bool {
        if b.percent < a.percent - 0.5 { return true }
        if a.percent > 0, let previousReset = a.resetsAt, previousReset <= bDate,
           let nextReset = b.resetsAt, nextReset.timeIntervalSince(previousReset) > 600 {
            return true
        }
        return false
    }

    static func isReset(from a: HistoryCredit, to b: HistoryCredit) -> Bool {
        if b.percent < a.percent - 0.5 { return true }
        if let usedA = a.used, let usedB = b.used, usedB < usedA - 0.005 { return true }
        return false
    }

    /// Alguna ventana (o los créditos) se reinició entre `a` y `b`.
    static func isReset(from a: HistorySample, to b: HistorySample) -> Bool {
        for value in b.windows {
            if let previous = a.value(for: value.id), isReset(from: previous, at: a.date, to: value, at: b.date) {
                return true
            }
        }
        if let creditsA = a.credits, let creditsB = b.credits, isReset(from: creditsA, to: creditsB) {
            return true
        }
        return false
    }

    /// Momento estimado del reinicio: la hora anunciada si cae entre las dos
    /// lecturas; si no, el punto medio.
    static func resetDate(previous: HistoryValue?, from aDate: Date, to bDate: Date) -> Date {
        if let announced = previous?.resetsAt, announced >= aDate, announced <= bDate { return announced }
        return aDate.addingTimeInterval(bDate.timeIntervalSince(aDate) / 2)
    }
}

// MARK: Utilidades

extension Date {
    var wholeSeconds: Date { Date(timeIntervalSinceReferenceDate: timeIntervalSinceReferenceDate.rounded()) }
}

extension Double {
    var roundedToTenth: Double { (self * 10).rounded() / 10 }
}
