package com.ericmargay.limits.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Proveedores que la app sabe leer. */
@Serializable
enum class ProviderID(val displayName: String, val vendorName: String) {
    @SerialName("claude") CLAUDE("Claude", "Anthropic"),
    @SerialName("codex") CODEX("Codex", "OpenAI"),
    @SerialName("cursor") CURSOR("Cursor", "Anysphere"),
    @SerialName("copilot") COPILOT("Copilot", "GitHub"),
    @SerialName("grok") GROK("Grok", "xAI"),
    ;

    val id: String get() = name.lowercase()

    companion object {
        fun from(raw: String?): ProviderID? {
            if (raw == null) return null
            val needle = raw.trim().lowercase()
            return entries.firstOrNull { it.id == needle }
        }
    }
}

/** Una ventana de límite ("sesión", "semana", ...) de un proveedor. */
@Serializable
data class UsageWindow(
    val id: String,
    val label: String,
    val detail: String? = null,
    /** Porcentaje ya consumido de la ventana, 0-100. */
    val percent: Double,
    /** Epoch millis. */
    val resetsAt: Long? = null,
) {
    val clampedPercent: Double get() = percent.coerceIn(0.0, 100.0)
    val fraction: Double get() = clampedPercent / 100.0
}

/** Saldo de créditos de uso extra (lo que se cobra fuera de los límites del plan). */
@Serializable
data class CreditInfo(
    val used: Double? = null,
    val limit: Double? = null,
    val percent: Double? = null,
    val currency: String = "USD",
) {
    /** Porcentaje consumido, 0-100, calculado de los importes si no viene dado. */
    val percentValue: Double
        get() {
            percent?.let { return it.coerceIn(0.0, 100.0) }
            val u = used
            val l = limit
            if (u != null && l != null && l > 0) return (u / l * 100).coerceIn(0.0, 100.0)
            return 0.0
        }

    val fraction: Double get() = percentValue / 100.0
}

/** Lectura completa de un proveedor. */
@Serializable
data class ProviderUsage(
    val provider: ProviderID,
    val account: String? = null,
    val plan: String? = null,
    val windows: List<UsageWindow> = emptyList(),
    val fetchedAt: Long = 0L,
    val credits: CreditInfo? = null,
    /** Hueco de la cuenta dentro del proveedor (null = la primera). */
    val slot: String? = null,
    /** Apodo que el usuario dio a la cuenta. */
    val nickname: String? = null,
) {
    val key: AccountKey get() = AccountKey(provider, slot ?: "")
    val highest: UsageWindow? get() = windows.maxByOrNull { it.clampedPercent }
}

/** Una cuenta conectada: proveedor + hueco dentro de él. */
data class AccountKey(val provider: ProviderID, val slot: String = "") : Comparable<AccountKey> {
    val rawValue: String get() = if (slot.isEmpty()) provider.id else "${provider.id}.$slot"
    val isPrimary: Boolean get() = slot.isEmpty()

    override fun compareTo(other: AccountKey): Int {
        val byProvider = provider.ordinal.compareTo(other.provider.ordinal)
        return if (byProvider != 0) byProvider else slot.compareTo(other.slot)
    }

    companion object {
        fun parse(raw: String): AccountKey? {
            val parts = raw.split(".", limit = 2)
            val provider = ProviderID.from(parts.first()) ?: return null
            if (parts.size == 1) return AccountKey(provider)
            if (parts[1].isEmpty()) return null
            return AccountKey(provider, parts[1])
        }

        /**
         * Hueco nuevo que no choque con `taken`, en base 36 a partir de la fecha de alta.
         * Se ordena por antigüedad y cabe en los 15 caracteres de id del firmware ESP32.
         */
        fun newSlot(provider: ProviderID, taken: Set<AccountKey>, epochSeconds: Long): AccountKey {
            var seconds = epochSeconds
            while (true) {
                val base36 = seconds.toString(36)
                val slot = "0".repeat(maxOf(0, 7 - base36.length)) + base36
                val key = AccountKey(provider, slot)
                if (key !in taken) return key
                seconds += 1
            }
        }
    }
}

/** Lo necesario para nombrar una cuenta. */
data class AccountDescriptor(val key: AccountKey, val nickname: String?, val label: String?)

/**
 * Nombres visibles de las cuentas. Si solo hay una cuenta de un proveedor se
 * muestra el proveedor a secas ("Claude"); si hay varias, se añade un nombre
 * corto: el apodo, la parte del correo antes de la arroba ("ana") o "cuenta 2".
 */
object AccountNaming {
    fun shortName(key: AccountKey, accounts: List<AccountDescriptor>): String? {
        val me = accounts.firstOrNull { it.key == key } ?: return null
        me.nickname?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        val siblings = accounts.filter { it.key.provider == key.provider }.sortedBy { it.key }
        if (siblings.size <= 1) return null
        me.label?.takeIf { it.isNotEmpty() }?.let { label ->
            val short = localPart(label)
            val clash = siblings.any { other ->
                other.key != key && other.nickname.isNullOrBlank() && localPart(other.label) == short
            }
            return if (clash) label else short
        }
        val index = (siblings.indexOfFirst { it.key == key }).coerceAtLeast(0) + 1
        return "cuenta $index"
    }

    fun title(key: AccountKey, accounts: List<AccountDescriptor>): String {
        val short = shortName(key, accounts) ?: return key.provider.displayName
        return "${key.provider.displayName} · $short"
    }

    private fun localPart(label: String?): String? {
        if (label.isNullOrEmpty()) return null
        return label.substringBefore("@")
    }
}

fun List<ProviderUsage>.descriptors(): List<AccountDescriptor> =
    map { AccountDescriptor(it.key, it.nickname, it.account) }

fun List<ProviderUsage>.titleFor(usage: ProviderUsage): String =
    AccountNaming.title(usage.key, descriptors())

fun List<ProviderUsage>.shortNameFor(usage: ProviderUsage): String? =
    AccountNaming.shortName(usage.key, descriptors())

/** Nivel de consumo, usado por la UI para el color de los medidores. */
enum class LimitLevel {
    SAFE, MODERATE, HIGH, CRITICAL;

    companion object {
        fun of(percent: Double): LimitLevel = when {
            percent < 50 -> SAFE
            percent < 75 -> MODERATE
            percent < 90 -> HIGH
            else -> CRITICAL
        }
    }
}

/** Fallos de lectura, con una clasificación estable para avisos y widgets. */
sealed class ProviderError(message: String) : Exception(message) {
    class NotConnected : ProviderError("Proveedor no conectado.")
    class SessionExpired : ProviderError("La sesión caducó. Vuelve a conectar el proveedor.")
    class ManualTokenExpired : ProviderError("El token pegado caducó. Pega uno nuevo.")
    class Unauthorized : ProviderError("El proveedor rechazó las credenciales.")
    class RateLimited(val retryAfterSeconds: Long?) : ProviderError(
        retryAfterSeconds?.let { "Demasiadas consultas. Reintenta en $it s." }
            ?: "Demasiadas consultas. Reintenta en unos minutos.",
    )
    class Network(detail: String) : ProviderError("Sin conexión: $detail")
    class BadResponse(detail: String) : ProviderError("Respuesta inesperada: $detail")

    val alertKind: String
        get() = when (this) {
            is NotConnected, is SessionExpired, is ManualTokenExpired, is Unauthorized -> "reauth"
            is RateLimited -> "rateLimited"
            is Network -> "network"
            is BadResponse -> "error"
        }
}
