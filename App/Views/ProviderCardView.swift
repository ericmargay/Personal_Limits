import SwiftUI

struct ProviderCardView: View {
    let card: UsageStore.Card
    var alert: ProviderAlert? = nil
    /// Subida de cada ventana en las últimas 24 h, por id de ventana.
    var trends: [String: Double] = [:]
    var onReconnect: (() -> Void)? = nil

    private var tint: Color { UsageStyle.tint(card.provider) }

    /// "Anthropic · ana@x.com", o "Trabajo · ana@x.com" si la cuenta tiene nombre.
    private var subtitle: String {
        let label = card.usage?.account ?? card.label
        let first = card.usage?.nickname ?? (label == nil ? card.name : nil) ?? card.provider.vendorName
        return [first, label].compactMap { $0 }.joined(separator: " · ")
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 12) {
                ZStack {
                    Circle().fill(tint.opacity(0.18))
                    Image(systemName: card.provider.symbolName)
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundStyle(tint)
                }
                .frame(width: 40, height: 40)

                VStack(alignment: .leading, spacing: 2) {
                    Text(card.provider.displayName)
                        .font(.title3.weight(.semibold))
                    Text(subtitle)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
                Spacer()
                if let plan = card.usage?.plan {
                    Text(plan)
                        .font(.caption.weight(.semibold))
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(Capsule().fill(tint.opacity(0.15)))
                        .foregroundStyle(tint)
                }
            }

            if let alert {
                AlertBannerView(alert: alert, onReconnect: onReconnect)
            }

            if let usage = card.usage {
                ForEach(usage.windows) { window in
                    WindowGaugeView(window: window, trend: trends[window.id])
                }
                if let credits = usage.credits {
                    CreditsRowView(credits: credits)
                }
                HStack {
                    Text("Leído hace \(usage.fetchedAt, style: .relative)")
                        .font(.caption2)
                        .foregroundStyle(.tertiary)
                    Spacer()
                    NavigationLink {
                        HistoryView(account: card.account)
                    } label: {
                        Label("Historial", systemImage: "chart.xyaxis.line")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(tint)
                    }
                }
            } else if card.error == nil {
                HStack(spacing: 8) {
                    ProgressView()
                    Text("Obteniendo datos…")
                        .foregroundStyle(.secondary)
                }
                .font(.footnote)
            }

            // El aviso ya explica los fallos de sesión; el resto se muestra tal cual.
            if alert == nil, let error = card.error {
                Label(error, systemImage: "exclamationmark.triangle.fill")
                    .font(.footnote)
                    .foregroundStyle(.orange)
            }
        }
        .padding(16)
        .background(
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .fill(Color(.secondarySystemGroupedBackground))
        )
    }
}

#Preview {
    ScrollView {
        VStack(spacing: 16) {
            ProviderCardView(card: .init(account: AccountKey(provider: .claude), usage: DemoData.usages[0],
                                         error: nil, title: "Claude", label: "tu@correo.com"))
            ProviderCardView(card: .init(account: AccountKey(provider: .codex), usage: DemoData.usages[1],
                                         error: "La sesión caducó.", title: "Codex", label: "tu@correo.com"),
                             alert: ProviderAlert(provider: .codex, kind: .reauth,
                                                  title: "Codex: vuelve a iniciar sesión",
                                                  message: "OpenAI invalidó la sesión.", url: nil)) {}
        }
        .padding()
    }
    .background(Color(.systemGroupedBackground))
}

/// Saldo de créditos de uso extra (lo que se paga fuera de los límites del plan).
struct CreditsRowView: View {
    let credits: CreditInfo

    private var color: Color { UsageStyle.color(forPercent: credits.percentValue) }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                Text("Uso extra")
                    .font(.subheadline.weight(.semibold))
                Text("créditos")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                Spacer()
                Text(credits.summary)
                    .font(.subheadline.weight(.bold).monospacedDigit())
                    .foregroundStyle(color)
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
            }
            ProgressView(value: credits.fraction)
                .tint(color)
            Text("Consumo por encima de los límites incluidos en tu plan.")
                .font(.caption)
                .foregroundStyle(.secondary)
        }
    }
}
