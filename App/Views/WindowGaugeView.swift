import SwiftUI

struct WindowGaugeView: View {
    let window: UsageWindow
    /// Cuánto subió en las últimas 24 h (historial), si se sabe.
    var trend: Double? = nil

    private var color: Color { UsageStyle.color(forPercent: window.percent) }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                Text(window.label)
                    .font(.subheadline.weight(.semibold))
                if let detail = window.detail {
                    Text(detail)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                Spacer()
                Text(UsageStyle.percentText(window.percent))
                    .font(.subheadline.weight(.bold).monospacedDigit())
                    .foregroundStyle(color)
            }
            ProgressView(value: window.fraction)
                .tint(color)
            HStack(spacing: 4) {
                Image(systemName: "arrow.counterclockwise")
                if let reset = window.resetsAt {
                    if reset > Date() {
                        Text("Se reinicia en ") + Text(reset, style: .relative)
                    } else {
                        Text("Reinicio pendiente")
                    }
                } else {
                    Text("Sin fecha de reinicio")
                }
                if let trend, trend >= 0.5 {
                    Spacer(minLength: 8)
                    Image(systemName: "chart.line.uptrend.xyaxis")
                    Text("\(HistoryFormat.delta(trend)) en 24 h")
                        .monospacedDigit()
                }
            }
            .font(.caption)
            .foregroundStyle(.secondary)
        }
    }
}
