import Charts
import SwiftUI

// MARK: Gráfico principal

/// Evolución de una ventana en el periodo. Al deslizar el dedo, la cabecera
/// muestra el valor de esa lectura en vez del actual.
struct HistoryChartCard: View {
    let series: HistorySeries
    let start: Date
    let end: Date
    let summary: HistorySummary
    let tint: Color

    @State private var selection: Date?

    var body: some View {
        let range = series.rangePoints(from: start, to: end)
        let points = Self.chartPoints(range, start: start)
        let readings = range.filter { $0.date >= start }
        let selected = selection.flatMap { date in
            readings.min { abs($0.date.timeIntervalSince(date)) < abs($1.date.timeIntervalSince(date)) }
        }
        let isolated = Dictionary(grouping: points, by: \.segment).values.filter { $0.count == 1 }.flatMap { $0 }
        let resets = series.resets.filter { $0 >= start && $0 <= end }

        VStack(alignment: .leading, spacing: 12) {
            header(shown: selected ?? summary.last, isSelection: selected != nil)

            Chart {
                ForEach(points) { point in
                    AreaMark(x: .value("Fecha", point.date),
                             y: .value("Uso", point.percent),
                             series: .value("Tramo", point.segment),
                             stacking: .unstacked)
                        .foregroundStyle(LinearGradient(colors: [tint.opacity(0.3), tint.opacity(0.02)],
                                                        startPoint: .top, endPoint: .bottom))
                    LineMark(x: .value("Fecha", point.date),
                             y: .value("Uso", point.percent),
                             series: .value("Tramo", point.segment))
                        .foregroundStyle(tint)
                        .lineStyle(StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round))
                }
                ForEach(isolated) { point in
                    PointMark(x: .value("Fecha", point.date), y: .value("Uso", point.percent))
                        .foregroundStyle(tint)
                        .symbolSize(30)
                }
                ForEach(resets, id: \.self) { date in
                    RuleMark(x: .value("Reinicio", date))
                        .foregroundStyle(Color.secondary.opacity(0.5))
                        .lineStyle(StrokeStyle(lineWidth: 1, dash: [3, 3]))
                }
                if let selected {
                    RuleMark(x: .value("Fecha", selected.date))
                        .foregroundStyle(Color.secondary.opacity(0.35))
                    PointMark(x: .value("Fecha", selected.date), y: .value("Uso", selected.percent))
                        .foregroundStyle(tint)
                        .symbolSize(70)
                }
            }
            .chartXScale(domain: start...end)
            .chartXAxis {
                // Sin cuadrícula vertical: las líneas discontinuas son los reinicios.
                AxisMarks(values: .automatic(desiredCount: 4)) { _ in
                    AxisTick()
                    AxisValueLabel(format: xAxisFormat, collisionResolution: .greedy(minimumSpacing: 8))
                }
            }
            .chartYScale(domain: 0...100)
            .chartYAxis {
                AxisMarks(position: .leading, values: [0.0, 25.0, 50.0, 75.0, 100.0]) { value in
                    AxisGridLine()
                    AxisValueLabel {
                        if let percent = value.as(Double.self) {
                            Text(verbatim: "\(Int(percent))%")
                        }
                    }
                }
            }
            .chartXSelection(value: $selection)
            .frame(height: 200)

            if !resets.isEmpty {
                Label("Línea discontinua: reinicio de la ventana.", systemImage: "arrow.counterclockwise")
                    .font(.caption2)
                    .foregroundStyle(.secondary)
            }
            if let projection = series.projection(now: end) {
                ProjectionView(projection: projection)
            }
        }
        .historyCard()
    }

    private func header(shown point: HistoryPoint?, isSelection: Bool) -> some View {
        HStack(alignment: .firstTextBaseline) {
            VStack(alignment: .leading, spacing: 2) {
                Text(series.label)
                    .font(.headline)
                if let detail = series.detail {
                    Text(detail)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }
            Spacer()
            if let point {
                VStack(alignment: .trailing, spacing: 2) {
                    Text(valueText(point))
                        .font(.title2.weight(.bold).monospacedDigit())
                        .foregroundStyle(UsageStyle.color(forPercent: point.percent))
                    Group {
                        if isSelection {
                            Text(point.date, format: .dateTime.weekday(.abbreviated).day().hour().minute())
                        } else {
                            Text("Leído hace \(point.date, style: .relative)")
                        }
                    }
                    .font(.caption)
                    .foregroundStyle(.secondary)
                }
            }
        }
    }

    /// Horas si el periodo cabe en dos días; si no, día y mes.
    private var xAxisFormat: Date.FormatStyle {
        end.timeIntervalSince(start) <= 2 * 86_400
            ? .dateTime.hour()
            : .dateTime.day().month(.abbreviated)
    }

    private func valueText(_ point: HistoryPoint) -> String {
        if series.kind == .credits, let amount = point.amount {
            return HistoryFormat.amount(amount, currency: series.currency)
        }
        return HistoryFormat.percent(point.percent)
    }

    /// El punto de partida (anterior al periodo) se lleva al borde izquierdo,
    /// interpolando su valor si no hubo reinicio entre medias.
    static func chartPoints(_ range: ArraySlice<HistoryPoint>, start: Date) -> [HistoryPoint] {
        var points = Array(range)
        guard let anchor = points.first, anchor.date < start else { return points }
        if points.count >= 2 {
            let next = points[1]
            if next.date <= start {
                points.removeFirst()
                return points
            }
            if next.segment == anchor.segment {
                let fraction = start.timeIntervalSince(anchor.date) / next.date.timeIntervalSince(anchor.date)
                points[0].percent = anchor.percent + (next.percent - anchor.percent) * fraction
            }
        }
        points[0].date = start
        return points
    }
}

/// "A este ritmo llegarás al límite…" según el ritmo desde el último reinicio.
struct ProjectionView: View {
    let projection: HistoryProjection

    private var warns: Bool { projection.reachesLimitAt != nil }

    var body: some View {
        Label {
            VStack(alignment: .leading, spacing: 2) {
                message
                Text("Ritmo actual: \(HistoryFormat.rate(perHour: projection.ratePerHour, perDay: false)).")
                    .foregroundStyle(.secondary)
            }
        } icon: {
            Image(systemName: warns ? "exclamationmark.triangle.fill" : "speedometer")
                .foregroundStyle(warns ? .orange : .secondary)
        }
        .font(.footnote)
        .padding(10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 12, style: .continuous)
            .fill((warns ? Color.orange : Color.secondary).opacity(0.1)))
    }

    @ViewBuilder
    private var message: some View {
        if let limit = projection.reachesLimitAt {
            if Calendar.current.isDate(limit, inSameDayAs: Date()) {
                Text("A este ritmo llegarás al límite a las \(limit.formatted(date: .omitted, time: .shortened)), antes del reinicio.")
            } else {
                Text("A este ritmo llegarás al límite el \(limit.formatted(.dateTime.weekday(.wide).hour().minute())), antes del reinicio.")
            }
        } else if let percent = projection.percentAtReset {
            Text("A este ritmo llegarás al reinicio con un \(HistoryFormat.percent(percent.rounded())) de uso.")
        }
    }
}

// MARK: Cifras

struct HistoryStatsGrid: View {
    let series: HistorySeries
    let summary: HistorySummary
    let range: HistoryRange

    private var consumedValue: String {
        if series.kind == .credits, let amount = summary.consumedAmount {
            return HistoryFormat.amount(amount, currency: series.currency)
        }
        return HistoryFormat.delta(summary.consumed)
    }

    private var netCaption: String? {
        guard let first = summary.first, let last = summary.last, summary.netChange != nil else { return nil }
        return String(localized: "de \(HistoryFormat.percent(first.percent)) a \(HistoryFormat.percent(last.percent))")
    }

    var body: some View {
        LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)], spacing: 12) {
            StatTile(title: "Consumido", value: consumedValue,
                     caption: String(localized: "lo que subió, contando reinicios"))
            StatTile(title: "Cambio neto", value: summary.netChange.map(HistoryFormat.delta) ?? "—",
                     caption: netCaption)
            StatTile(title: "Pico", value: summary.peak.map { HistoryFormat.percent($0.percent) } ?? "—",
                     caption: summary.peak?.date.formatted(.dateTime.day().month(.abbreviated).hour().minute()))
            StatTile(title: "Ritmo medio",
                     value: summary.ratePerHour.map { HistoryFormat.rate(perHour: $0, perDay: range.ratePerDay) } ?? "—",
                     caption: String(localized: "mientras hubo lecturas"))
            StatTile(title: "Reinicios", value: "\(summary.resets)", caption: nil)
            StatTile(title: "Lecturas", value: "\(summary.readings)", caption: nil)
        }
    }
}

struct StatTile: View {
    let title: LocalizedStringKey
    let value: String
    let caption: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title)
                .font(.caption.weight(.semibold))
                .foregroundStyle(.secondary)
            Text(value)
                .font(.title3.weight(.bold).monospacedDigit())
                .lineLimit(1)
                .minimumScaleFactor(0.6)
            Text(caption ?? " ")
                .font(.caption2)
                .foregroundStyle(.secondary)
                .lineLimit(2, reservesSpace: true)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(12)
        .background(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .fill(Color(.secondarySystemGroupedBackground))
        )
        .accessibilityElement(children: .combine)
    }
}

// MARK: Consumo por periodo

struct HistoryBucketsCard: View {
    let buckets: [HistoryBucket]
    let unit: Calendar.Component
    let tint: Color

    private var title: LocalizedStringKey {
        switch unit {
        case .hour: return "Consumo por hora"
        case .day: return "Consumo por día"
        default: return "Consumo por semana"
        }
    }

    private var axisFormat: Date.FormatStyle {
        unit == .hour ? .dateTime.hour() : .dateTime.day().month(.abbreviated)
    }

    private func bucketLabel(_ date: Date) -> String {
        switch unit {
        case .hour: return date.formatted(.dateTime.weekday(.abbreviated).hour().minute())
        case .day: return date.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated))
        default: return date.formatted(.dateTime.day().month(.abbreviated))
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(title)
                .font(.headline)
            Chart(buckets) { bucket in
                BarMark(x: .value("Periodo", bucket.start, unit: unit),
                        y: .value("Consumido", bucket.consumed))
                    .foregroundStyle(tint.gradient)
                    .cornerRadius(3)
            }
            .chartXAxis {
                AxisMarks(values: .automatic(desiredCount: 4)) { _ in
                    AxisGridLine()
                    AxisValueLabel(format: axisFormat, collisionResolution: .greedy(minimumSpacing: 8))
                }
            }
            .chartYAxis {
                AxisMarks(position: .leading) { value in
                    AxisGridLine()
                    AxisValueLabel {
                        if let percent = value.as(Double.self) {
                            Text(verbatim: "\(Int(percent))%")
                        }
                    }
                }
            }
            .frame(height: 140)

            if let busiest = buckets.max(by: { $0.consumed < $1.consumed }), busiest.consumed > 0 {
                Text("Máximo: \(HistoryFormat.delta(busiest.consumed)) · \(bucketLabel(busiest.start))")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            } else {
                Text("Sin consumo en este periodo.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
        .historyCard()
    }
}

// MARK: Lista de cambios

/// Qué cambió en cada lectura, de la más reciente a la más antigua.
struct HistoryChangesCard: View {
    let changes: [HistoryChange]
    let showsLabels: Bool
    let tint: Color

    private static let maxReadings = 60

    private struct Reading: Identifiable {
        var date: Date
        var changes: [HistoryChange]
        var id: Date { date }
    }

    private struct Day: Identifiable {
        var day: Date
        var readings: [Reading]
        var id: Date { day }
    }

    var body: some View {
        let readings = Dictionary(grouping: changes, by: \.date)
            .map { Reading(date: $0.key, changes: $0.value.sorted { $0.label < $1.label }) }
            .sorted { $0.date > $1.date }
        let shown = Array(readings.prefix(Self.maxReadings))
        let calendar = Calendar.current
        let days = Dictionary(grouping: shown) { calendar.startOfDay(for: $0.date) }
            .map { Day(day: $0.key, readings: $0.value.sorted { $0.date > $1.date }) }
            .sorted { $0.day > $1.day }

        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .firstTextBaseline) {
                Text("Cambios")
                    .font(.headline)
                Spacer()
                if !readings.isEmpty {
                    Text("\(readings.count) lecturas con cambios")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }

            if readings.isEmpty {
                Text("Sin cambios en este periodo.")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }

            ForEach(days) { day in
                VStack(alignment: .leading, spacing: 8) {
                    Text(day.day, format: .dateTime.weekday(.wide).day().month(.wide))
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.secondary)
                        .textCase(.uppercase)
                    ForEach(day.readings) { reading in
                        row(reading)
                        if reading.id != day.readings.last?.id {
                            Divider()
                        }
                    }
                }
            }

            if readings.count > shown.count {
                Text("Se muestran las \(shown.count) más recientes. Exporta el CSV para verlas todas.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
        .historyCard()
    }

    private func row(_ reading: Reading) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            Text(reading.date, format: .dateTime.hour().minute())
                .font(.subheadline.monospacedDigit())
                .foregroundStyle(.secondary)
                .frame(minWidth: 48, alignment: .leading)
            VStack(alignment: .leading, spacing: 4) {
                ForEach(reading.changes) { change in
                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                        if showsLabels {
                            Text(change.label)
                                .font(.subheadline)
                                .lineLimit(1)
                        }
                        Text(valuesText(change))
                            .font(.subheadline.monospacedDigit())
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                            .minimumScaleFactor(0.8)
                        Spacer(minLength: 4)
                        if change.isReset {
                            Label("Reinicio", systemImage: "arrow.counterclockwise")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(.blue)
                        } else {
                            Text(deltaText(change))
                                .font(.subheadline.weight(.semibold).monospacedDigit())
                                .foregroundStyle(change.delta > 0 ? tint : .green)
                        }
                    }
                }
            }
        }
        .accessibilityElement(children: .combine)
    }

    private func valuesText(_ change: HistoryChange) -> String {
        if let from = change.fromAmount, let to = change.toAmount {
            return "\(HistoryFormat.amount(from, currency: change.currency)) → \(HistoryFormat.amount(to, currency: change.currency))"
        }
        return "\(HistoryFormat.percent(change.from)) → \(HistoryFormat.percent(change.to))"
    }

    private func deltaText(_ change: HistoryChange) -> String {
        if let from = change.fromAmount, let to = change.toAmount {
            let delta = to - from
            return (delta >= 0 ? "+" : "−") + HistoryFormat.amount(abs(delta), currency: change.currency)
        }
        return HistoryFormat.delta(change.delta)
    }
}
