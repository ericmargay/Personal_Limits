import SwiftUI
import WidgetKit

struct ComplicationEntry: TimelineEntry {
    let date: Date
    let usages: [ProviderUsage]
    var alerts: [ProviderAlert] = []
}

/// Las complicaciones leen la caché que el iPhone sincroniza vía WatchConnectivity.
struct ComplicationProvider: TimelineProvider {
    func placeholder(in context: Context) -> ComplicationEntry {
        ComplicationEntry(date: Date(), usages: DemoData.usages)
    }

    func getSnapshot(in context: Context, completion: @escaping (ComplicationEntry) -> Void) {
        let cached = Self.cachedUsages()
        completion(ComplicationEntry(date: Date(),
                                     usages: (cached.isEmpty || context.isPreview) ? DemoData.usages : cached,
                                     alerts: context.isPreview ? [] : AlertCenter.currentAlerts()))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<ComplicationEntry>) -> Void) {
        let entry = ComplicationEntry(date: Date(), usages: Self.cachedUsages(), alerts: AlertCenter.currentAlerts())
        completion(Timeline(entries: [entry], policy: .after(Date().addingTimeInterval(30 * 60))))
    }

    static func cachedUsages() -> [ProviderUsage] {
        UsageCache.ordered()
    }
}

struct LimitsComplication: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "PersonalLimitsComplication", provider: ComplicationProvider()) { entry in
            ComplicationView(entry: entry)
                .containerBackground(.background, for: .widget)
        }
        .configurationDisplayName("Límites de IA")
        .description("Uso de tus herramientas de IA sincronizado desde el iPhone.")
        .supportedFamilies([.accessoryCircular, .accessoryRectangular, .accessoryInline, .accessoryCorner])
    }
}

struct ComplicationView: View {
    @Environment(\.widgetFamily) private var family
    let entry: ComplicationEntry

    /// Proveedor con la sesión más consumida: lo que más urge ver.
    private var featured: (ProviderUsage, UsageWindow)? {
        let pairs = entry.usages.compactMap { usage in usage.primary.map { (usage, $0) } }
        return pairs.max { $0.1.clampedPercent < $1.1.clampedPercent }
    }

    /// Aviso más relevante para espacios de un solo dato.
    private var headlineAlert: ProviderAlert? {
        if let (usage, _) = featured, let alert = entry.alerts.first(for: usage.key) { return alert }
        return entry.alerts.first
    }

    var body: some View {
        switch family {
        case .accessoryCircular:
            if let alert = headlineAlert {
                Gauge(value: 0) {
                    Image(systemName: alert.symbolName)
                } currentValueLabel: {
                    Text("!").font(.system(.body, design: .rounded).weight(.bold))
                }
                .gaugeStyle(.accessoryCircular)
            } else if let (usage, window) = featured {
                Gauge(value: window.fraction) {
                    Image(systemName: usage.provider.symbolName)
                } currentValueLabel: {
                    Text("\(Int(window.clampedPercent.rounded()))")
                        .font(.system(.body, design: .rounded).weight(.bold))
                }
                .gaugeStyle(.accessoryCircular)
            } else {
                Image(systemName: "gauge.with.dots.needle.0percent")
            }
        case .accessoryCorner:
            if let alert = headlineAlert {
                Text("!")
                    .font(.system(.title3, design: .rounded).weight(.bold))
                    .widgetCurvesContent()
                    .widgetLabel {
                        Text(alert.compactText)
                    }
            } else if let (usage, window) = featured {
                Text(UsageStyle.percentText(window.percent))
                    .font(.system(.title3, design: .rounded).weight(.bold))
                    .widgetCurvesContent()
                    .widgetLabel {
                        Gauge(value: window.fraction) {
                            Text(entry.usages.title(for: usage))
                        }
                        .gaugeStyle(.accessoryLinearCapacity)
                    }
            } else {
                Text("—")
            }
        case .accessoryInline:
            if let alert = entry.alerts.first {
                Label(alert.compactText, systemImage: alert.symbolName)
            } else {
                let parts = entry.usages.compactMap { usage -> String? in
                    guard let primary = usage.primary else { return nil }
                    return "\(entry.usages.title(for: usage)) \(UsageStyle.percentText(primary.percent))"
                }
                Text(parts.isEmpty ? String(localized: "Sin datos") : parts.joined(separator: " · "))
            }
        default:
            VStack(alignment: .leading, spacing: 3) {
                if let global = entry.alerts.global {
                    Label(global.title, systemImage: global.symbolName)
                        .font(.caption2.weight(.semibold))
                        .lineLimit(1)
                }
                ForEach(entry.usages.prefix(2)) { usage in
                    let alert = entry.alerts.first(for: usage.key)
                    HStack(spacing: 4) {
                        Text(entry.usages.title(for: usage)).font(.caption.weight(.bold))
                        if let alert {
                            Image(systemName: alert.symbolName).font(.caption2)
                            Text(alert.shortText).font(.caption2.weight(.semibold)).lineLimit(1)
                        } else {
                            if let primary = usage.primary {
                                Text(UsageStyle.percentText(primary.percent))
                                    .font(.caption.weight(.semibold).monospacedDigit())
                            }
                            if let secondary = usage.secondary {
                                Text("· \(secondary.label.lowercased()) \(UsageStyle.percentText(secondary.percent))")
                                    .font(.caption2)
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                        }
                        Spacer(minLength: 0)
                    }
                    if alert == nil, let primary = usage.primary {
                        ProgressView(value: primary.fraction)
                    }
                }
                if entry.usages.isEmpty {
                    Text(entry.alerts.first?.compactText ?? String(localized: "Abre Personal Limits en el iPhone")).font(.caption2)
                }
            }
            .widgetAccentable()
        }
    }
}
