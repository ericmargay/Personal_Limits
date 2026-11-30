import Foundation

/// Convierte la respuesta de `api/oauth/usage` en ventanas y créditos,
/// imitando lo que hace el propio Claude Code en `/usage`:
///
/// - `five_hour` y `seven_day` siempre.
/// - Ventanas por modelo (Fable, Opus, …) desde la lista `model_scoped`, cada
///   entrada con `display_name`, `utilization` y `resets_at`. Solo se muestran en
///   planes que las incluyen (Max/Team); en Pro esos modelos se pagan con
///   créditos y aparecen en "Uso extra".
/// - `seven_day_sonnet` / `seven_day_opus` (claves antiguas) con la misma regla.
/// - Claves desconocidas (buckets experimentales con nombre en clave) se ignoran,
///   igual que hace Claude Code.
/// - `spend` (o el antiguo `extra_usage`) se convierte en `CreditInfo`.
enum ClaudeUsageParser {

    static func windows(from json: [String: Any], plan: String?) -> [UsageWindow] {
        var result: [UsageWindow] = []
        if let window = window(json["five_hour"], id: "five_hour", label: String(localized: "Sesión"), detail: String(localized: "ventana de 5 h")) {
            result.append(window)
        }
        if let window = window(json["seven_day"], id: "seven_day", label: String(localized: "Semana"), detail: String(localized: "7 días, todos los modelos")) {
            result.append(window)
        }
        guard includesModelWindows(plan: plan) else { return result }

        // Formato actual: lista de buckets por modelo con display_name.
        if let scoped = json["model_scoped"] as? [[String: Any]] {
            for (index, entry) in scoped.enumerated() {
                let name = (entry["display_name"] as? String) ?? String(localized: "Modelo \(index + 1)")
                if let window = modelWindow(entry, name: name), !result.contains(where: { $0.id == window.id }) {
                    result.append(window)
                }
            }
        }
        // Formato alternativo: ventanas con kind == "weekly_scoped" y scope.model.display_name.
        for (_, value) in json {
            guard let list = value as? [[String: Any]] else { continue }
            for entry in list where (entry["kind"] as? String) == "weekly_scoped" {
                guard let scope = entry["scope"] as? [String: Any],
                      let model = scope["model"] as? [String: Any],
                      let name = model["display_name"] as? String else { continue }
                if let window = modelWindow(entry, name: name), !result.contains(where: { $0.id == window.id }) {
                    result.append(window)
                }
            }
        }
        // Claves clásicas por modelo.
        if let window = window(json["seven_day_opus"], id: "seven_day_opus", label: String(localized: "Semana · Opus"), detail: String(localized: "7 días")) {
            result.append(window)
        }
        if let window = window(json["seven_day_sonnet"], id: "seven_day_sonnet", label: String(localized: "Semana · Sonnet"), detail: String(localized: "7 días")) {
            result.append(window)
        }
        return result
    }

    /// Los modelos con ventana propia solo están incluidos en Max/Team. Con plan
    /// desconocido se muestran (misma regla que Claude Code con `subscription_type == null`).
    static func includesModelWindows(plan: String?) -> Bool {
        guard let plan, !plan.isEmpty else { return true }
        let lower = plan.lowercased()
        return lower.contains("max") || lower.contains("team") || lower.contains("enterprise")
    }

    static func credits(from json: [String: Any]) -> CreditInfo? {
        func major(_ minor: Double, _ exponent: Int) -> Double {
            minor / pow(10, Double(max(exponent, 0)))
        }
        if let spend = json["spend"] as? [String: Any], (spend["enabled"] as? Bool) ?? true {
            let used = spend["used"] as? [String: Any]
            let limit = spend["limit"] as? [String: Any]
            let currency = (limit?["currency"] as? String) ?? (used?["currency"] as? String) ?? "USD"
            if let usedMinor = number(used?["amount_minor"]), let limitMinor = number(limit?["amount_minor"]), limitMinor > 0 {
                let exponent = (limit?["exponent"] as? NSNumber)?.intValue ?? (used?["exponent"] as? NSNumber)?.intValue ?? 2
                return CreditInfo(used: major(usedMinor, exponent), limit: major(limitMinor, exponent),
                                  percent: number(spend["utilization"]) ?? number(spend["percent"]), currency: currency)
            }
            if let percent = number(spend["utilization"]) ?? number(spend["percent"]) {
                return CreditInfo(used: nil, limit: nil, percent: percent, currency: currency)
            }
        }
        if let extra = json["extra_usage"] as? [String: Any], (extra["is_enabled"] as? Bool) == true,
           let limitMinor = number(extra["monthly_limit"]), limitMinor > 0 {
            let exponent = (extra["decimal_places"] as? NSNumber)?.intValue ?? 2
            let usedMinor = number(extra["used_credits"]) ?? 0
            return CreditInfo(used: major(usedMinor, exponent), limit: major(limitMinor, exponent),
                              percent: nil, currency: (extra["currency"] as? String) ?? "USD")
        }
        return nil
    }

    // MARK: Helpers

    private static func modelWindow(_ entry: [String: Any], name: String) -> UsageWindow? {
        window(entry, id: "model_scoped.\(slug(name))", label: String(localized: "Semana · \(name)"), detail: String(localized: "7 días · incluido en tu plan"))
    }

    private static func window(_ raw: Any?, id: String, label: String, detail: String?) -> UsageWindow? {
        guard let dict = raw as? [String: Any],
              let percent = number(dict["utilization"]) ?? number(dict["percent"]) else { return nil }
        return UsageWindow(id: id, label: label, detail: detail, percent: percent,
                           resetsAt: HTTP.date(iso: dict["resets_at"] as? String))
    }

    private static func number(_ value: Any?) -> Double? {
        if let number = value as? NSNumber { return number.doubleValue }
        if let string = value as? String { return Double(string) }
        return nil
    }

    private static func slug(_ name: String) -> String {
        name.lowercased().replacingOccurrences(of: "[^a-z0-9]+", with: "_", options: .regularExpression)
    }
}
