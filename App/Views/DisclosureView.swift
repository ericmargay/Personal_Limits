import SwiftUI

/// Recuerda si el usuario ya leyó el aviso inicial.
enum DisclosureState {
    private static let key = "disclosure.seen.v1"
    static var hasSeen: Bool { UserDefaults.standard.bool(forKey: key) }
    static func markSeen() { UserDefaults.standard.set(true, forKey: key) }
}

/// Explica de dónde salen los datos y que pueden dejar de estar disponibles.
struct DisclosureView: View {
    enum Mode { case firstLaunch, info }

    let mode: Mode
    var onAccept: (() -> Void)? = nil

    var body: some View {
        if mode == .firstLaunch {
            NavigationStack {
                content
                    .navigationTitle("Antes de empezar")
                    .navigationBarTitleDisplayMode(.large)
            }
        } else {
            content
                .navigationTitle("Aviso sobre los datos")
                .navigationBarTitleDisplayMode(.inline)
        }
    }

    private var content: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                block("De dónde salen los datos", symbol: "antenna.radiowaves.left.and.right",
                      "Personal Limits lee los mismos límites que muestran las herramientas oficiales (Claude Code, Codex CLI, Cursor, Copilot, Grok CLI), a través de endpoints que sus proveedores no documentan ni garantizan a terceros.")
                block("Puede dejar de funcionar sin aviso", symbol: "exclamationmark.triangle",
                      "Cualquiera de ellos puede restringir esos endpoints o invalidar las sesiones en cualquier momento. Si ocurre, lo verás aquí, en el widget y en el Apple Watch, y publicaremos el estado en nuestra web. Buscaremos una alternativa, pero no podemos garantizar que el dato vuelva a estar disponible ni que sea igual de preciso.")
                block("Qué puede pedirte la app", symbol: "person.crop.circle.badge.exclamationmark",
                      "Si un proveedor invalida tu sesión, la app te pedirá volver a iniciar sesión desde Ajustes. Es normal y no afecta a tu cuenta.")
                block("Tu privacidad", symbol: "lock.shield",
                      "La app solo pide permisos de lectura, no muestra anuncios y no envía tus tokens a ningún servidor nuestro.")
                Link(destination: StoreLinks.status) {
                    Label("Ver el estado del servicio", systemImage: "waveform.path.ecg")
                }
                .font(.subheadline.weight(.semibold))
            }
            .padding()
            .frame(maxWidth: 640)
            .frame(maxWidth: .infinity)
        }
        .safeAreaInset(edge: .bottom) {
            if mode == .firstLaunch {
                Button {
                    onAccept?()
                } label: {
                    Text("Entendido")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.large)
                .padding()
                .background(.bar)
            }
        }
    }

    private func block(_ title: LocalizedStringKey, symbol: String, _ text: LocalizedStringKey) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Label(title, systemImage: symbol)
                .font(.headline)
            Text(text)
                .font(.subheadline)
                .foregroundStyle(.secondary)
        }
    }
}

#Preview {
    DisclosureView(mode: .firstLaunch) {}
}
