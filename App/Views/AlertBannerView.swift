import SwiftUI

/// Aviso de estado (remoto o local) con acción de reconexión cuando procede.
struct AlertBannerView: View {
    let alert: ProviderAlert
    var onReconnect: (() -> Void)? = nil

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Label(alert.title, systemImage: alert.symbolName)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(alert.tint)
            if !alert.message.isEmpty {
                Text(alert.message)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
            if alert.needsSignIn && onReconnect != nil || alert.url != nil {
                HStack(spacing: 12) {
                    if alert.needsSignIn, let onReconnect {
                        Button("Volver a conectar", action: onReconnect)
                            .buttonStyle(.borderedProminent)
                            .controlSize(.small)
                    }
                    if let url = alert.url {
                        Link("Más información", destination: url)
                            .font(.footnote.weight(.semibold))
                    }
                }
                .padding(.top, 2)
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(alert.tint.opacity(0.12)))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(alert.tint.opacity(0.35)))
    }
}

#Preview {
    VStack {
        AlertBannerView(alert: ProviderAlert(provider: .claude, kind: .reauth,
                                             title: "Claude: vuelve a iniciar sesión",
                                             message: "Anthropic invalidó las sesiones.", url: nil)) {}
        AlertBannerView(alert: ProviderAlert(provider: nil, kind: .blocked,
                                             title: "Codex no disponible",
                                             message: "OpenAI ha cerrado el endpoint.",
                                             url: URL(string: "https://example.com")))
    }
    .padding()
}
