import AppIntents
import SwiftUI
import WidgetKit

// MARK: Configuración

enum ProviderChoice: String, AppEnum {
    case all
    case claude
    case codex
    case cursor
    case copilot
    case grok

    static var typeDisplayRepresentation: TypeDisplayRepresentation = "Proveedor"
    static var caseDisplayRepresentations: [ProviderChoice: DisplayRepresentation] = [
        .all: "Todos",
        .claude: "Claude",
        .codex: "Codex",
        .cursor: "Cursor",
        .copilot: "Copilot",
        .grok: "Grok",
    ]

    func filter(_ usages: [ProviderUsage]) -> [ProviderUsage] {
        guard let provider = ProviderID(rawValue: rawValue) else { return usages }
        return usages.filter { $0.provider == provider }
    }
}

struct LimitsWidgetIntent: WidgetConfigurationIntent {
    static var title: LocalizedStringResource = "Límites"
    static var description = IntentDescription("Elige qué proveedor mostrar.")

    @Parameter(title: "Proveedor", default: .all)
    var provider: ProviderChoice

    /// Opcional: una cuenta concreta. Manda sobre el proveedor.
    @Parameter(title: "Cuenta")
    var account: AccountEntity?
}

// MARK: Timeline

struct LimitsEntry: TimelineEntry {
    let date: Date
    let usages: [ProviderUsage]
    let choice: ProviderChoice
    var alerts: [ProviderAlert] = []
    /// Cuenta elegida en la configuración (`AccountKey.rawValue`).
    var accountID: String? = nil
}

struct LimitsTimelineProvider: AppIntentTimelineProvider {
    func placeholder(in context: Context) -> LimitsEntry {
        LimitsEntry(date: Date(), usages: DemoData.usages, choice: .all)
    }

    func snapshot(for configuration: LimitsWidgetIntent, in context: Context) async -> LimitsEntry {
        let cached = Self.cachedUsages()
        let usages = (cached.isEmpty || context.isPreview) ? DemoData.usages : cached
        return LimitsEntry(date: Date(), usages: usages, choice: configuration.provider,
                           alerts: context.isPreview ? [] : Self.currentAlerts(),
                           accountID: configuration.account?.id)
    }

    func timeline(for configuration: LimitsWidgetIntent, in context: Context) async -> Timeline<LimitsEntry> {
        // El widget consulta la red por su cuenta y renueva tokens si hace falta;
        // OAuthClient serializa la renovación con la app mediante un bloqueo de
        // fichero, así que no hay carreras con la rotación de refresh tokens.
        if !CredentialStore.accounts.isEmpty {
            await withTimeout(seconds: 20) {
                await UsageRefresher.refreshAll(allowTokenRefresh: true, reloadWidgets: false)
            }
        } else {
            await withTimeout(seconds: 10) {
                await StatusService.refresh()
                await AlertNotifier.notifyNewAlerts(connected: [])
            }
        }
        // WidgetKit concede ~40-70 recargas al día a un widget visible: pedir
        // 15 min significa en la práctica una lectura nueva cada 15-30 min.
        let entry = LimitsEntry(date: Date(), usages: Self.cachedUsages(), choice: configuration.provider,
                                alerts: Self.currentAlerts(), accountID: configuration.account?.id)
        return Timeline(entries: [entry], policy: .after(Date().addingTimeInterval(15 * 60)))
    }

    static func cachedUsages() -> [ProviderUsage] {
        UsageCache.ordered()
    }

    static func currentAlerts() -> [ProviderAlert] {
        AlertCenter.currentAlerts(connected: CredentialStore.accounts)
    }
}

/// Ejecuta `operation` y vuelve como muy tarde a los `seconds` segundos.
private func withTimeout(seconds: TimeInterval, _ operation: @escaping @Sendable () async -> Void) async {
    await withTaskGroup(of: Void.self) { group in
        group.addTask { await operation() }
        group.addTask { try? await Task.sleep(for: .seconds(seconds)) }
        await group.next()
        group.cancelAll()
    }
}

// MARK: Widget

struct PersonalLimitsWidget: Widget {
    var body: some WidgetConfiguration {
        AppIntentConfiguration(kind: AppConfig.widgetKind,
                               intent: LimitsWidgetIntent.self,
                               provider: LimitsTimelineProvider()) { entry in
            LimitsWidgetEntryView(entry: entry)
                .containerBackground(.background, for: .widget)
        }
        .configurationDisplayName("Límites de IA")
        .description("Uso de tus herramientas de IA con cuenta atrás hasta el reinicio.")
        .supportedFamilies([.systemSmall, .systemMedium, .systemLarge, .systemExtraLarge,
                            .accessoryCircular, .accessoryRectangular, .accessoryInline])
    }
}

private let previewAlert = ProviderAlert(provider: .claude, kind: .reauth,
                                         title: "Claude: vuelve a iniciar sesión",
                                         message: "", url: nil)

#Preview("Pequeño", as: .systemSmall) {
    PersonalLimitsWidget()
} timeline: {
    LimitsEntry(date: .now, usages: DemoData.usages, choice: .all)
    LimitsEntry(date: .now, usages: DemoData.usages, choice: .claude)
    LimitsEntry(date: .now, usages: DemoData.usages, choice: .claude, alerts: [previewAlert])
}

#Preview("Mediano", as: .systemMedium) {
    PersonalLimitsWidget()
} timeline: {
    LimitsEntry(date: .now, usages: DemoData.usages, choice: .all)
    LimitsEntry(date: .now, usages: DemoData.usages, choice: .all, alerts: [previewAlert])
}

#Preview("Grande", as: .systemLarge) {
    PersonalLimitsWidget()
} timeline: {
    LimitsEntry(date: .now, usages: DemoData.usages, choice: .all, alerts: [previewAlert])
}

#Preview("Rectangular", as: .accessoryRectangular) {
    PersonalLimitsWidget()
} timeline: {
    LimitsEntry(date: .now, usages: DemoData.usages, choice: .all)
    LimitsEntry(date: .now, usages: DemoData.usages, choice: .all, alerts: [previewAlert])
}

#Preview("Circular", as: .accessoryCircular) {
    PersonalLimitsWidget()
} timeline: {
    LimitsEntry(date: .now, usages: DemoData.usages, choice: .claude)
    LimitsEntry(date: .now, usages: DemoData.usages, choice: .claude, alerts: [previewAlert])
}
