import SwiftUI

struct WatchDashboardView: View {
    @Environment(WatchSessionManager.self) private var session

    var body: some View {
        NavigationStack {
            Group {
                if session.usages.isEmpty {
                    ScrollView {
                        VStack(spacing: 10) {
                            ForEach(session.alerts) { alert in
                                WatchAlertView(alert: alert)
                            }
                            Image(systemName: "iphone.and.arrow.forward")
                                .font(.title2)
                                .foregroundStyle(.secondary)
                            Text("Conecta un proveedor en el iPhone y abre allí la app una vez.")
                                .font(.footnote)
                                .multilineTextAlignment(.center)
                            Button("Pedir datos al iPhone") { session.requestRefresh() }
                            if let error = session.errorMessage {
                                Text(error).font(.footnote).foregroundStyle(.orange)
                            }
                        }
                        .padding(.top, 8)
                    }
                } else {
                    List {
                        if !session.alerts.isEmpty {
                            Section {
                                ForEach(session.alerts) { alert in
                                    WatchAlertView(alert: alert)
                                }
                            }
                        }
                        ForEach(session.usages) { usage in
                            WatchProviderSection(usage: usage, title: session.usages.title(for: usage),
                                                 alert: session.alerts.first(for: usage.key))
                        }
                        Section {
                            Button {
                                session.requestRefresh()
                            } label: {
                                if session.isRefreshing {
                                    ProgressView()
                                } else {
                                    Label("Actualizar desde iPhone", systemImage: "arrow.clockwise")
                                }
                            }
                            if let last = session.lastSync {
                                Text("Sincronizado hace \(last, style: .relative)")
                                    .font(.footnote)
                                    .foregroundStyle(.secondary)
                            }
                            if let error = session.errorMessage {
                                Text(error).font(.footnote).foregroundStyle(.orange)
                            }
                        }
                    }
                }
            }
            .navigationTitle("Límites")
        }
    }
}

/// Aviso en el reloj: no puede iniciar sesión, remite al iPhone.
struct WatchAlertView: View {
    let alert: ProviderAlert

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Label(alert.title, systemImage: alert.symbolName)
                .font(.footnote.weight(.semibold))
                .foregroundStyle(alert.tint)
            if alert.needsSignIn {
                Text("Vuelve a conectar desde Ajustes en el iPhone.")
                    .font(.caption2)
                    .foregroundStyle(.secondary)
            } else if !alert.message.isEmpty {
                Text(alert.message)
                    .font(.caption2)
                    .foregroundStyle(.secondary)
                    .lineLimit(4)
            }
        }
        .padding(.vertical, 2)
    }
}

struct WatchProviderSection: View {
    let usage: ProviderUsage
    /// "Claude" o "Claude · ana".
    var title: String
    var alert: ProviderAlert? = nil

    var body: some View {
        Section {
            ForEach(usage.windows) { window in
                VStack(alignment: .leading, spacing: 4) {
                    Gauge(value: window.fraction) {
                        Text(window.label)
                    } currentValueLabel: {
                        Text(UsageStyle.percentText(window.percent))
                    }
                    .gaugeStyle(.accessoryLinearCapacity)
                    .tint(UsageStyle.color(forPercent: window.percent))
                    if let reset = window.resetsAt, reset > Date() {
                        (Text("Reinicio en ") + Text(reset, style: .relative))
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                }
            }
        } header: {
            HStack(spacing: 4) {
                Label(title, systemImage: usage.provider.symbolName)
                    .lineLimit(1)
                    .foregroundStyle(UsageStyle.tint(usage.provider))
                if let alert {
                    Image(systemName: alert.symbolName)
                        .foregroundStyle(alert.tint)
                }
            }
        }
    }
}
