import SwiftUI
import WidgetKit

struct LimitsWidgetEntryView: View {
    @Environment(\.widgetFamily) private var family
    let entry: LimitsEntry

    /// La cuenta elegida al configurar el widget o, si no hay (o ya no está
    /// conectada), las del proveedor elegido.
    private var usages: [ProviderUsage] {
        if let id = entry.accountID, let usage = entry.usages.first(where: { $0.id == id }) {
            return [usage]
        }
        return entry.choice.filter(entry.usages)
    }

    /// Avisos globales más los de las cuentas que este widget muestra.
    private var alerts: [ProviderAlert] {
        entry.alerts.filter { alert in
            if let account = alert.account { return usages.contains { $0.key == account } }
            guard let provider = alert.provider else { return true }
            return usages.contains { $0.provider == provider }
        }
    }

    var body: some View {
        content
            .environment(\.accountNames, entry.usages.map(\.descriptor))
    }

    @ViewBuilder
    private var content: some View {
        if usages.isEmpty {
            EmptyWidgetView(family: family, alert: alerts.first)
        } else {
            switch family {
            case .systemSmall:
                SmallWidgetView(usages: usages, alerts: alerts)
            case .accessoryCircular:
                CircularWidgetView(usages: usages, alerts: alerts)
            case .accessoryRectangular:
                RectangularWidgetView(usages: usages, alerts: alerts)
            case .accessoryInline:
                InlineWidgetView(usages: usages, alerts: alerts)
            case .systemLarge:
                LargeWidgetView(usages: usages, alerts: alerts)
            case .systemExtraLarge:
                MediumWidgetView(usages: usages, alerts: alerts, maxWindows: 4)
            default:
                MediumWidgetView(usages: usages, alerts: alerts)
            }
        }
    }
}

// MARK: Piezas

struct RingView: View {
    let fraction: Double
    let color: Color
    var lineWidth: CGFloat = 8

    var body: some View {
        ZStack {
            Circle().stroke(color.opacity(0.2), lineWidth: lineWidth)
            Circle()
                .trim(from: 0, to: max(0.002, min(fraction, 1)))
                .stroke(color, style: StrokeStyle(lineWidth: lineWidth, lineCap: .round))
                .rotationEffect(.degrees(-90))
        }
    }
}

struct MiniBar: View {
    let window: UsageWindow
    var showReset = false

    private var color: Color { UsageStyle.color(forPercent: window.percent) }

    var body: some View {
        VStack(alignment: .leading, spacing: 3) {
            HStack(spacing: 4) {
                Text(window.label)
                    .font(.caption2.weight(.semibold))
                if showReset, let reset = window.resetsAt, reset > Date() {
                    Text(reset, style: .relative)
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
                Spacer(minLength: 2)
                Text(UsageStyle.percentText(window.percent))
                    .font(.caption2.weight(.bold).monospacedDigit())
                    .foregroundStyle(color)
            }
            ProgressView(value: window.fraction)
                .tint(color)
        }
    }
}

struct ProviderHeader: View {
    @Environment(\.accountNames) private var names
    let usage: ProviderUsage
    var showAccount = false
    var alert: ProviderAlert? = nil

    var body: some View {
        HStack(spacing: 5) {
            Image(systemName: usage.provider.symbolName)
                .font(.caption.weight(.bold))
            Text(names.title(for: usage))
                .font(.caption.weight(.bold))
                .lineLimit(1)
            if let alert {
                Image(systemName: alert.symbolName)
                    .font(.caption2.weight(.bold))
                    .foregroundStyle(alert.tint)
            } else if showAccount, let plan = usage.plan {
                Text(plan)
                    .font(.caption2)
                    .foregroundStyle(.secondary)
            }
            Spacer(minLength: 0)
        }
        .foregroundStyle(UsageStyle.tint(usage.provider))
    }
}

/// Línea de aviso para widgets medianos y grandes.
struct AlertLine: View {
    let alert: ProviderAlert

    var body: some View {
        Label(alert.compactText, systemImage: alert.symbolName)
            .font(.caption2.weight(.semibold))
            .foregroundStyle(alert.tint)
            .lineLimit(1)
    }
}

// MARK: Familias

struct SmallWidgetView: View {
    let usages: [ProviderUsage]
    var alerts: [ProviderAlert] = []

    var body: some View {
        if usages.count == 1, let usage = usages.first {
            single(usage)
        } else {
            VStack(alignment: .leading, spacing: 10) {
                ForEach(usages.prefix(2)) { usage in
                    let alert = alerts.first(for: usage.key)
                    VStack(alignment: .leading, spacing: 4) {
                        ProviderHeader(usage: usage, alert: alert)
                        if let primary = usage.primary { MiniBar(window: primary) }
                        if let alert {
                            Text(alert.shortText)
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(alert.tint)
                                .lineLimit(1)
                        } else if let secondary = usage.secondary {
                            HStack {
                                Text(secondary.label)
                                Spacer()
                                Text(UsageStyle.percentText(secondary.percent)).monospacedDigit()
                            }
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                        }
                    }
                }
            }
        }
    }

    private func single(_ usage: ProviderUsage) -> some View {
        let alert = alerts.first(for: usage.key) ?? alerts.global
        return VStack(alignment: .leading, spacing: 8) {
            ProviderHeader(usage: usage, showAccount: true, alert: alert)
            if let primary = usage.primary {
                HStack(spacing: 10) {
                    RingView(fraction: primary.fraction, color: UsageStyle.color(forPercent: primary.percent))
                        .frame(width: 54, height: 54)
                        .overlay(
                            Text(UsageStyle.percentText(primary.percent))
                                .font(.caption.weight(.bold).monospacedDigit())
                        )
                    VStack(alignment: .leading, spacing: 2) {
                        Text(primary.label)
                            .font(.caption.weight(.semibold))
                        if let alert {
                            Text(alert.shortText)
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(alert.tint)
                                .lineLimit(2)
                        } else if let reset = primary.resetsAt, reset > Date() {
                            Text(reset, style: .timer)
                                .font(.caption2.monospacedDigit())
                                .foregroundStyle(.secondary)
                        }
                    }
                }
            }
            if let secondary = usage.secondary {
                MiniBar(window: secondary)
            }
        }
    }
}

struct MediumWidgetView: View {
    let usages: [ProviderUsage]
    var alerts: [ProviderAlert] = []
    var maxWindows = 2

    private var oldestRead: Date? { usages.map(\.fetchedAt).min() }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            if let alert = alerts.first {
                AlertLine(alert: alert)
            }
            columns
            if let oldestRead {
                Text("Leído hace \(oldestRead, style: .relative)")
                    .font(.caption2)
                    .foregroundStyle(.tertiary)
            }
        }
    }

    private var columns: some View {
        HStack(alignment: .top, spacing: 16) {
            ForEach(usages.prefix(2)) { usage in
                VStack(alignment: .leading, spacing: 8) {
                    ProviderHeader(usage: usage, showAccount: true, alert: alerts.first(for: usage.key))
                    ForEach(usage.windows.prefix(usages.count == 1 ? max(maxWindows, 3) : maxWindows)) { window in
                        MiniBar(window: window, showReset: true)
                    }
                    Spacer(minLength: 0)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
    }
}

/// Widget grande: todos los proveedores con todas sus ventanas si caben. Si no,
/// va recortando ventanas por proveedor hasta que el contenido entra en el alto
/// del widget, en vez de desbordar y cortarse por arriba y por abajo.
struct LargeWidgetView: View {
    let usages: [ProviderUsage]
    var alerts: [ProviderAlert] = []

    private var oldestRead: Date? { usages.map(\.fetchedAt).min() }

    var body: some View {
        ViewThatFits(in: .vertical) {
            layout(maxWindows: nil, spacing: 10, showFooter: true)
            layout(maxWindows: 2, spacing: 8, showFooter: true)
            layout(maxWindows: 2, spacing: 6, showFooter: false)
            layout(maxWindows: 1, spacing: 8, showFooter: true)
            layout(maxWindows: 1, spacing: 5, showFooter: false)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
    }

    private func layout(maxWindows: Int?, spacing: CGFloat, showFooter: Bool) -> some View {
        VStack(alignment: .leading, spacing: spacing) {
            ForEach(alerts.prefix(showFooter ? 2 : 1)) { alert in
                AlertLine(alert: alert)
            }
            ForEach(usages) { usage in
                VStack(alignment: .leading, spacing: min(spacing, 6)) {
                    ProviderHeader(usage: usage, showAccount: true, alert: alerts.first(for: usage.key))
                    ForEach(usage.windows.prefix(maxWindows ?? usage.windows.count)) { window in
                        MiniBar(window: window, showReset: true)
                    }
                }
                if usage.id != usages.last?.id {
                    Divider()
                }
            }
            Spacer(minLength: 0)
            if showFooter, let oldestRead {
                Text("Leído hace \(oldestRead, style: .relative)")
                    .font(.caption2)
                    .foregroundStyle(.tertiary)
            }
        }
    }
}

struct RectangularWidgetView: View {
    @Environment(\.accountNames) private var names
    let usages: [ProviderUsage]
    var alerts: [ProviderAlert] = []

    var body: some View {
        VStack(alignment: .leading, spacing: 3) {
            if let global = alerts.global {
                Label(global.title, systemImage: global.symbolName)
                    .font(.caption2.weight(.semibold))
                    .lineLimit(1)
            }
            ForEach(usages.prefix(2)) { usage in
                let alert = alerts.first(for: usage.key)
                HStack(spacing: 4) {
                    Text(names.title(for: usage))
                        .font(.caption.weight(.bold))
                        .lineLimit(1)
                    if let alert {
                        Image(systemName: alert.symbolName)
                            .font(.caption2)
                        Text(alert.shortText)
                            .font(.caption2.weight(.semibold))
                            .lineLimit(1)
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
        }
        .widgetAccentable()
    }
}

struct CircularWidgetView: View {
    let usages: [ProviderUsage]
    var alerts: [ProviderAlert] = []

    private var featured: (ProviderUsage, UsageWindow)? {
        let pairs = usages.compactMap { usage in usage.primary.map { (usage, $0) } }
        return pairs.max { $0.1.clampedPercent < $1.1.clampedPercent }
    }

    var body: some View {
        if let (usage, window) = featured {
            let alert = alerts.first(for: usage.key) ?? alerts.global
            Gauge(value: alert == nil ? window.fraction : 0) {
                Image(systemName: alert?.symbolName ?? usage.provider.symbolName)
            } currentValueLabel: {
                Text(alert == nil ? "\(Int(window.clampedPercent.rounded()))" : "!")
                    .font(.system(.body, design: .rounded).weight(.bold))
            }
            .gaugeStyle(.accessoryCircular)
            .widgetAccentable()
        } else {
            Text("—")
        }
    }
}

struct InlineWidgetView: View {
    @Environment(\.accountNames) private var names
    let usages: [ProviderUsage]
    var alerts: [ProviderAlert] = []

    var body: some View {
        if let alert = alerts.first {
            Label(alert.compactText, systemImage: alert.symbolName)
        } else {
            let parts = usages.compactMap { usage -> String? in
                guard let primary = usage.primary else { return nil }
                return "\(names.title(for: usage)) \(UsageStyle.percentText(primary.percent))"
            }
            Text(parts.joined(separator: " · "))
        }
    }
}

struct EmptyWidgetView: View {
    let family: WidgetFamily
    var alert: ProviderAlert? = nil

    var body: some View {
        switch family {
        case .accessoryCircular:
            Image(systemName: alert?.symbolName ?? "gauge.with.dots.needle.0percent")
        case .accessoryInline:
            Text(alert?.compactText ?? String(localized: "Sin proveedores"))
        default:
            VStack(spacing: 6) {
                Image(systemName: alert?.symbolName ?? "gauge.with.dots.needle.0percent")
                    .font(.title2)
                    .foregroundStyle(alert?.tint ?? .secondary)
                Text(alert?.title ?? String(localized: "Conecta un proveedor en Personal Limits"))
                    .font(.caption)
                    .multilineTextAlignment(.center)
            }
            .foregroundStyle(.secondary)
        }
    }
}
