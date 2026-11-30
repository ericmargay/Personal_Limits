import Foundation

/// Formatos de números del historial.
enum HistoryFormat {
    /// "42%" o "4,5%" (hasta un decimal).
    static func percent(_ value: Double) -> String {
        "\(number(value))%"
    }

    /// "+12%", "−3%", "0%".
    static func delta(_ value: Double) -> String {
        let rounded = (value * 10).rounded() / 10
        let sign = rounded > 0 ? "+" : (rounded < 0 ? "−" : "")
        return "\(sign)\(number(abs(rounded)))%"
    }

    static func amount(_ value: Double, currency: String?) -> String {
        value.formatted(.currency(code: currency ?? "USD"))
    }

    /// "4,2%/h" o "18%/día".
    static func rate(perHour: Double, perDay: Bool) -> String {
        perDay
            ? String(localized: "\(percent(perHour * 24))/día")
            : String(localized: "\(percent(perHour))/h")
    }

    private static func number(_ value: Double) -> String {
        value.formatted(.number.precision(.fractionLength(0...1)))
    }
}
