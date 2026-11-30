package com.ericmargay.limits.core

import com.ericmargay.limits.platform.nowMillis
import kotlin.math.sin

/**
 * Datos de muestra para el modo demo y las capturas de diseño. Reproduce el tipo
 * de lecturas que devuelve el backend, con 8 días de historial coherente.
 */
object Demo {
    private const val MINUTE = 60_000L
    private const val HOUR = 3_600_000L
    private const val DAY = 86_400_000L

    fun usages(now: Long = nowMillis()): List<ProviderUsage> {
        val sessionReset = now + 2 * HOUR + 13 * MINUTE
        return listOf(
            ProviderUsage(
                provider = ProviderID.CLAUDE,
                account = "jimmy@estudio.mx",
                plan = "Max",
                windows = listOf(
                    UsageWindow("five_hour", "Sesión", "ventana de 5 h", 42.0, sessionReset),
                    UsageWindow("seven_day", "Semana", "7 días, todos los modelos", 68.0, now + 3 * DAY),
                    UsageWindow("model_scoped.opus", "Semana · Opus", "7 días · incluido en tu plan", 91.0, now + 3 * DAY),
                ),
                fetchedAt = now - 3 * MINUTE,
                credits = CreditInfo(used = 11.2, limit = 60.0, currency = "USD"),
            ),
            ProviderUsage(
                provider = ProviderID.CODEX,
                account = "jimmy@estudio.mx",
                plan = "Plus",
                windows = listOf(
                    UsageWindow("primary", "Sesión", "ventana de 5 h", 7.0, now + 4 * HOUR),
                    UsageWindow("secondary", "Semana", "7 días", 63.0, now + 5 * DAY),
                ),
                fetchedAt = now - 3 * MINUTE,
            ),
            ProviderUsage(
                provider = ProviderID.CURSOR,
                account = "ana@estudio.mx",
                plan = "Pro",
                nickname = "Trabajo",
                slot = "0m1kf2a",
                windows = listOf(
                    UsageWindow("plan", "Plan", "ciclo de facturación", 76.0, now + 11 * DAY),
                    UsageWindow("auto", "Auto", "modelo automático", 54.0, now + 11 * DAY),
                    UsageWindow("api", "Modelos de pago", "modelos con coste de API", 22.0, now + 11 * DAY),
                ),
                fetchedAt = now - 4 * MINUTE,
                credits = CreditInfo(used = 2.4, limit = 20.0, currency = "USD"),
            ),
        )
    }

    fun history(now: Long = nowMillis()): HistoryArchive {
        val usages = usages(now)
        val providers = mutableMapOf<String, ProviderHistory>()
        for (usage in usages) {
            var history = ProviderHistory()
            val points = 8 * 24
            val step = (8 * DAY) / points
            for (index in points downTo 0) {
                val date = now - index * step
                val windows = usage.windows.map { window ->
                    val value = synthetic(window, usage.provider, date, now, step, points)
                    HistoryValue(window.id, round(value), window.resetsAt)
                }
                val sample = HistorySample(
                    date = date,
                    windows = windows,
                    credits = usage.credits?.let { credit ->
                        val progress = 1.0 - (now - date).toDouble() / (8 * DAY)
                        HistoryCredit(
                            percent = round(credit.percentValue * progress),
                            used = credit.used?.let { round(it * progress) },
                            limit = credit.limit,
                        )
                    },
                )
                history = history.copy(
                    windowInfo = usage.windows.associate { it.id to HistoryWindowInfo(it.label, it.detail) },
                    windowOrder = usage.windows.map { it.id },
                    currency = usage.credits?.currency,
                    account = usage.account,
                    samples = history.samples + sample,
                )
            }
            providers[usage.key.rawValue] = history
        }
        return HistoryArchive(providers, now)
    }

    private fun synthetic(
        window: UsageWindow,
        provider: ProviderID,
        date: Long,
        now: Long,
        step: Long,
        points: Int,
    ): Double {
        val progress = points.toDouble().let { (it - (now - date).toDouble() / step) / it }
        val current = window.clampedPercent
        val base = when (window.id) {
            "five_hour", "primary" -> {
                // Diente de sierra limpio: sube dentro de cada ventana de 5 h y
                // cae a 0 en el reinicio, para que el gráfico corte en vertical.
                val hour = date / HOUR
                val cycle = hour % 5
                val currentCycle = (now / HOUR) % 5
                val step = current / (currentCycle + 1).coerceAtLeast(1)
                (cycle * step).coerceIn(0.0, 98.0)
            }
            "seven_day", "secondary" -> current * (0.32 + 0.68 * progress)
            "model_scoped.opus" -> (current * (0.55 + 0.45 * progress) + 4 * sin(date.toDouble() / (1.4 * DAY))).coerceIn(0.0, 99.0)
            "plan" -> (current * (0.44 + 0.56 * progress) + 3 * sin(date.toDouble() / (1.1 * DAY))).coerceIn(0.0, 99.0)
            else -> current * (0.5 + 0.5 * progress)
        }
        if (window.id == "five_hour" || window.id == "primary") return base
        val drift = if (provider == ProviderID.CODEX) 2.0 else 1.2
        return base + drift * sin(date.toDouble() / (6.5 * HOUR))
    }

    private fun round(value: Double): Double = kotlin.math.round(value * 10) / 10
}
