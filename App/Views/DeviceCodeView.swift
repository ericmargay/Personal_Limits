import SwiftUI

/// Muestra el código que el usuario debe introducir en GitHub para conectar Copilot.
struct DeviceCodeView: View {
    let code: CopilotProvider.DeviceCode
    /// Ya hay otra cuenta de GitHub conectada en la app.
    var hasOtherAccounts = false
    let onCancel: () -> Void
    @Environment(\.openURL) private var openURL
    @State private var copied = false

    var body: some View {
        NavigationStack {
            VStack(spacing: 24) {
                Image(systemName: ProviderID.copilot.symbolName)
                    .font(.system(size: 40, weight: .semibold))
                    .foregroundStyle(UsageStyle.tint(.copilot))
                Text("Introduce este código en GitHub")
                    .font(.title3.weight(.semibold))
                    .multilineTextAlignment(.center)
                Text(code.userCode)
                    .font(.system(size: 40, weight: .bold, design: .monospaced))
                    .textSelection(.enabled)
                    .padding(.horizontal, 24)
                    .padding(.vertical, 12)
                    .background(RoundedRectangle(cornerRadius: 14).fill(Color(.secondarySystemBackground)))
                Button {
                    UIPasteboard.general.string = code.userCode
                    copied = true
                    openURL(code.verificationURL)
                } label: {
                    Label("Copiar código y abrir GitHub", systemImage: "arrow.up.forward.app")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.large)
                if copied {
                    Label("Código copiado", systemImage: "checkmark.circle.fill")
                        .font(.footnote)
                        .foregroundStyle(.green)
                }
                HStack(spacing: 8) {
                    ProgressView()
                    Text("Esperando la autorización…")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
                Text("Cuando autorices el acceso en GitHub, vuelve a la app: se conectará sola.")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                if hasOtherAccounts {
                    Label("Para añadir otra cuenta, comprueba en GitHub que tienes abierta esa cuenta (menú de tu foto › Cambiar de cuenta) antes de introducir el código.",
                          systemImage: "person.2")
                        .font(.footnote)
                        .foregroundStyle(.orange)
                }
                Spacer()
            }
            .padding(24)
            .navigationTitle("Conectar Copilot")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancelar", action: onCancel)
                }
            }
        }
        .presentationDetents([.medium, .large])
        .interactiveDismissDisabled()
    }
}
