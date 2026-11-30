import SwiftUI

/// Logotipo "Límites": palo seco ancho y muy grueso con el degradado de los
/// colores de los proveedores. Se usa como título de la pantalla principal.
struct LogoWordmark: View {
    var size: CGFloat = 22

    static let gradient = LinearGradient(
        colors: [UsageStyle.tint(.claude), UsageStyle.tint(.copilot), UsageStyle.tint(.cursor)],
        startPoint: .leading, endPoint: .trailing
    )

    var body: some View {
        Text("Límites")
            .font(.system(size: size, weight: .heavy))
            .fontWidth(.expanded)
            .tracking(-0.4)
            .foregroundStyle(Self.gradient)
            .lineLimit(1)
            .minimumScaleFactor(0.7)
            .accessibilityAddTraits(.isHeader)
    }
}

#Preview {
    VStack(spacing: 20) {
        LogoWordmark()
        LogoWordmark(size: 34)
    }
}
