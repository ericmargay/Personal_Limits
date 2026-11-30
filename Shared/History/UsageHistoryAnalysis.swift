import Foundation

/// Un punto de una serie del historial.
struct HistoryPoint: Hashable, Identifiable, Sendable {
    var date: Date
    /// 0–100.
    var percent: Double
    var resetsAt: Date?
    /// Solo en créditos: importe gastado.
    var amount: Double?
    /// Tramo entre reinicios. Cambia cada vez que la ventana se reinicia, así
    /// el gráfico corta la línea en vez de bajar en diagonal.
    var segment: Int

    var id: Date { date }
}

/// Evolución de una ventana ("Sesión", "Semana"…) o de los créditos.
struct HistorySeries: Identifiable, Sendable {
    enum Kind: Sendable { case window, credits }

    static let creditsID = "credits"

    var id: String
    var kind: Kind
    var label: String
    var detail: String?
    var currency: String?
    /// Ordenados por fecha.
    var points: [HistoryPoint]
    /// Momento estimado de cada reinicio.
    var resets: [Date]
}

/// Resumen de una serie en un periodo.
struct HistorySummary: Sendable {
    /// Punto de partida: la última lectura anterior al periodo o, si no hay, la primera dentro.
    var first: HistoryPoint?
    var last: HistoryPoint?
    /// Suma de lo que subió el uso. Tras un reinicio cuenta desde 0, así que
    /// puede pasar de 100 si hubo varias sesiones.
    var consumed: Double = 0
    /// Créditos: importe gastado en el periodo.
    var consumedAmount: Double?
    var peak: HistoryPoint?
    var resets = 0
    /// Lecturas dentro del periodo.
    var readings = 0

    var span: TimeInterval {
        guard let first, let last else { return 0 }
        return last.date.timeIntervalSince(first.date)
    }

    var netChange: Double? {
        guard let first, let last, first.date < last.date else { return nil }
        return last.percent - first.percent
    }

    /// Consumo medio por hora mientras hubo datos (mínimo 30 min de datos).
    var ratePerHour: Double? {
        span >= 1800 ? consumed / (span / 3600) : nil
    }
}

/// Consumo en una hora, un día o una semana.
struct HistoryBucket: Identifiable, Sendable {
    var start: Date
    var consumed: Double
    var id: Date { start }
}

/// Un cambio entre dos lecturas seguidas.
struct HistoryChange: Identifiable, Sendable {
    var date: Date
    var seriesID: String
    var label: String
    var from: Double
    var to: Double
    var fromAmount: Double?
    var toAmount: Double?
    var currency: String?
    var isReset: Bool

    var id: String { "\(seriesID)@\(date.timeIntervalSinceReferenceDate)" }
    var delta: Double { to - from }
}

/// A qué ritmo va la sesión actual y dónde acabará.
struct HistoryProjection: Sendable {
    var ratePerHour: Double
    var resetsAt: Date?
    /// Si a este ritmo se llega al 100 % antes del reinicio.
    var reachesLimitAt: Date?
    /// Si no se llega: porcentaje estimado al reiniciarse.
    var percentAtReset: Double?
}

// MARK: Series

extension ProviderHistory {
    /// Una serie por ventana (en el orden del proveedor) y otra de créditos si
    /// los hay. Con `since`, solo las lecturas desde esa fecha más la anterior.
    func series(since: Date? = nil) -> [HistorySeries] {
        var start = 0
        if let since {
            start = max(0, lowerBound(samples, since) { $0.date } - 1)
        }
        let samples = self.samples[start...]

        var ids = windowOrder
        for sample in samples {
            for value in sample.windows where !ids.contains(value.id) { ids.append(value.id) }
        }

        var result: [HistorySeries] = ids.compactMap { id in
            var points: [HistoryPoint] = []
            var resets: [Date] = []
            var previous: (value: HistoryValue, date: Date)?
            var segment = 0
            for sample in samples {
                guard let value = sample.value(for: id) else { continue }
                if let previous, HistoryMath.isReset(from: previous.value, at: previous.date, to: value, at: sample.date) {
                    segment += 1
                    resets.append(HistoryMath.resetDate(previous: previous.value, from: previous.date, to: sample.date))
                }
                points.append(HistoryPoint(date: sample.date, percent: value.percent,
                                           resetsAt: value.resetsAt, segment: segment))
                previous = (value, sample.date)
            }
            guard !points.isEmpty else { return nil }
            let info = windowInfo[id]
            return HistorySeries(id: id, kind: .window, label: info?.label ?? id, detail: info?.detail,
                                 currency: nil, points: points, resets: resets)
        }

        var creditPoints: [HistoryPoint] = []
        var creditResets: [Date] = []
        var previousCredit: (value: HistoryCredit, date: Date)?
        var creditSegment = 0
        for sample in samples {
            guard let credit = sample.credits else { continue }
            if let previousCredit, HistoryMath.isReset(from: previousCredit.value, to: credit) {
                creditSegment += 1
                creditResets.append(HistoryMath.resetDate(previous: nil, from: previousCredit.date, to: sample.date))
            }
            creditPoints.append(HistoryPoint(date: sample.date, percent: credit.percent, amount: credit.used,
                                             segment: creditSegment))
            previousCredit = (credit, sample.date)
        }
        if !creditPoints.isEmpty {
            result.append(HistorySeries(id: HistorySeries.creditsID, kind: .credits,
                                        label: String(localized: "Uso extra"), detail: String(localized: "créditos"),
                                        currency: currency, points: creditPoints, resets: creditResets))
        }
        return result
    }
}

extension HistorySeries {
    /// Lecturas dentro de `[start, end]` precedidas de la última anterior a
    /// `start`, que hace de punto de partida.
    func rangePoints(from start: Date, to end: Date) -> ArraySlice<HistoryPoint> {
        let lower = max(0, lowerBound(points, start) { $0.date } - 1)
        let upper = upperBound(points, end) { $0.date }
        guard lower < upper else { return [] }
        return points[lower..<upper]
    }

    private static func increment(from a: HistoryPoint, to b: HistoryPoint) -> Double {
        b.segment != a.segment ? b.percent : max(0, b.percent - a.percent)
    }

    private static func amountIncrement(from a: HistoryPoint, to b: HistoryPoint) -> Double? {
        guard let to = b.amount else { return nil }
        if b.segment != a.segment { return to }
        guard let from = a.amount else { return nil }
        return max(0, to - from)
    }

    func summary(from start: Date, to end: Date) -> HistorySummary {
        let range = rangePoints(from: start, to: end)
        var summary = HistorySummary()
        guard let first = range.first, let last = range.last else { return summary }
        summary.first = first
        summary.last = last
        let inside = range.filter { $0.date >= start }
        summary.readings = inside.count
        summary.peak = (inside.isEmpty ? Array(range) : inside).max { $0.percent < $1.percent }
        var amount: Double? = kind == .credits ? 0 : nil
        for (a, b) in zip(range, range.dropFirst()) {
            summary.consumed += Self.increment(from: a, to: b)
            if b.segment != a.segment { summary.resets += 1 }
            if let increment = Self.amountIncrement(from: a, to: b) { amount? += increment }
        }
        summary.consumedAmount = amount
        return summary
    }

    /// Consumo repartido en horas, días o semanas, incluidos los que no tuvieron uso.
    func buckets(from start: Date, to end: Date, unit: Calendar.Component,
                 calendar: Calendar = .current) -> [HistoryBucket] {
        let range = rangePoints(from: start, to: end)
        var totals: [Date: Double] = [:]
        for (a, b) in zip(range, range.dropFirst()) {
            let increment = Self.increment(from: a, to: b)
            guard increment > 0, let key = calendar.dateInterval(of: unit, for: b.date)?.start else { continue }
            totals[key, default: 0] += increment
        }
        guard var cursor = calendar.dateInterval(of: unit, for: start)?.start else { return [] }
        var result: [HistoryBucket] = []
        while cursor <= end, result.count < 400 {
            result.append(HistoryBucket(start: cursor, consumed: totals[cursor] ?? 0))
            guard let next = calendar.date(byAdding: unit, value: 1, to: cursor) else { break }
            cursor = next
        }
        return result
    }

    /// Cambios de al menos `threshold` puntos (y todos los reinicios) dentro del periodo.
    func changes(from start: Date, to end: Date, threshold: Double = 0.5) -> [HistoryChange] {
        let range = rangePoints(from: start, to: end)
        var result: [HistoryChange] = []
        for (a, b) in zip(range, range.dropFirst()) where b.date >= start {
            let reset = b.segment != a.segment
            let amountChanged = (a.amount ?? 0) != (b.amount ?? 0)
            guard reset || abs(b.percent - a.percent) >= threshold || amountChanged else { continue }
            result.append(HistoryChange(date: b.date, seriesID: id, label: label,
                                        from: a.percent, to: b.percent,
                                        fromAmount: a.amount, toAmount: b.amount,
                                        currency: currency, isReset: reset))
        }
        return result
    }

    /// Proyección de la ventana actual según el ritmo desde su último reinicio.
    /// `nil` si no hay datos recientes suficientes, el uso no está subiendo o la
    /// ventana no anuncia cuándo se reinicia.
    func projection(now: Date = Date()) -> HistoryProjection? {
        guard kind == .window, let last = points.last, last.percent < 100,
              let reset = last.resetsAt, reset > now,
              now.timeIntervalSince(last.date) < 3 * 3600 else { return nil }
        let current = points.reversed().prefix { $0.segment == last.segment }
        guard let first = current.last else { return nil }
        let elapsed = last.date.timeIntervalSince(first.date)
        guard elapsed >= 15 * 60 else { return nil }
        let rate = (last.percent - first.percent) / (elapsed / 3600)
        guard rate > 0.05 else { return nil }

        var projection = HistoryProjection(ratePerHour: rate, resetsAt: reset)
        let hitsLimit = last.date.addingTimeInterval((100 - last.percent) / rate * 3600)
        if hitsLimit < reset {
            projection.reachesLimitAt = hitsLimit
        } else {
            projection.percentAtReset = min(100, last.percent + rate * reset.timeIntervalSince(last.date) / 3600)
        }
        return projection
    }
}

// MARK: Búsqueda binaria

/// Primer índice cuyo elemento tiene fecha >= `date`.
func lowerBound<C: RandomAccessCollection>(_ items: C, _ date: Date, _ key: (C.Element) -> Date) -> Int where C.Index == Int {
    var low = items.startIndex, high = items.endIndex
    while low < high {
        let mid = (low + high) / 2
        if key(items[mid]) < date { low = mid + 1 } else { high = mid }
    }
    return low
}

/// Primer índice cuyo elemento tiene fecha > `date`.
func upperBound<C: RandomAccessCollection>(_ items: C, _ date: Date, _ key: (C.Element) -> Date) -> Int where C.Index == Int {
    var low = items.startIndex, high = items.endIndex
    while low < high {
        let mid = (low + high) / 2
        if key(items[mid]) <= date { low = mid + 1 } else { high = mid }
    }
    return low
}

// MARK: Exportar

/// CSV con todas las lecturas guardadas (una fila por ventana y lectura).
/// Columnas en inglés y números con punto para abrirlo en cualquier hoja de cálculo.
enum HistoryCSV {
    static func make(_ archive: HistoryArchive) -> String {
        let iso = ISO8601DateFormatter()
        iso.timeZone = .current
        var lines = ["date,provider,account,window,label,percent,resets_at,used,limit,currency"]
        for key in archive.accounts {
            guard let history = archive.history(for: key) else { continue }
            let provider = key.provider
            let account = AccountNames.nickname(for: key) ?? history.account ?? key.rawValue
            for sample in history.samples {
                let date = iso.string(from: sample.date)
                for value in sample.windows {
                    let label = history.windowInfo[value.id]?.label ?? value.id
                    lines.append([date, provider.rawValue, account, value.id, label, number(value.percent),
                                  value.resetsAt.map(iso.string(from:)) ?? "", "", "", ""]
                        .map(field).joined(separator: ","))
                }
                if let credits = sample.credits {
                    lines.append([date, provider.rawValue, account, HistorySeries.creditsID, String(localized: "Uso extra"),
                                  number(credits.percent), "", credits.used.map(number) ?? "",
                                  credits.limit.map(number) ?? "", history.currency ?? ""]
                        .map(field).joined(separator: ","))
                }
            }
        }
        return lines.joined(separator: "\n") + "\n"
    }

    private static func number(_ value: Double) -> String {
        String(format: "%.2f", value)
    }

    private static func field(_ text: String) -> String {
        guard text.contains(where: { $0 == "," || $0 == "\"" || $0 == "\n" }) else { return text }
        return "\"" + text.replacingOccurrences(of: "\"", with: "\"\"") + "\""
    }
}
