package com.ericmargay.limits.core

import com.ericmargay.limits.platform.nowMillis
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Lectura tolerante de JSON, equivalente a los `[String: Any]` del cliente Swift. */

fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)
    ?.takeIf { it.isString }
    ?.content
    ?.takeIf { it.isNotEmpty() }

fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)
    ?.takeIf { !it.isString }
    ?.content
    ?.toBooleanStrictOrNull()

/** Número que puede llegar como entero, decimal o cadena numérica. */
fun JsonObject.num(key: String): Double? = this[key].asNum()

fun JsonElement?.asNum(): Double? {
    val primitive = this as? JsonPrimitive ?: return null
    if (primitive is JsonNull) return null
    primitive.content.toDoubleOrNull()?.let { return it }
    primitive.content.toBooleanStrictOrNull()?.let { return if (it) 1.0 else 0.0 }
    return null
}

/** Epoch millis a partir de epoch (segundos o milisegundos). */
fun epochMillis(value: Double?): Long? {
    if (value == null || value <= 0) return null
    val millis = if (value > 1e11) value else value * 1000.0
    return millis.toLong()
}

/** Duración relativa corta: "ahora", "en 3 min", "hace 2 h". */
fun relativeTime(targetMillis: Long, referenceMillis: Long = nowMillis()): String {
    val delta = targetMillis - referenceMillis
    val past = delta < 0
    val seconds = kotlin.math.abs(delta) / 1000
    val text = when {
        seconds < 45 -> return if (past) "ahora" else "en un momento"
        seconds < 3600 -> "${seconds / 60} min"
        seconds < 86_400 -> {
            val hours = seconds / 3600
            val minutes = (seconds % 3600) / 60
            if (minutes >= 5 && hours < 6) "$hours h $minutes min" else "$hours h"
        }
        seconds < 7 * 86_400L -> {
            val days = seconds / 86_400
            val hours = (seconds % 86_400) / 3600
            if (hours >= 6) "$days d $hours h" else "$days d"
        }
        else -> "${seconds / (30 * 86_400)} meses"
    }
    return if (past) "hace $text" else "en $text"
}

/** Cuenta atrás compacta: "2 h 13 min". */
fun countdownText(resetsAt: Long?, referenceMillis: Long = nowMillis()): String {
    if (resetsAt == null) return "sin fecha"
    val delta = resetsAt - referenceMillis
    if (delta <= 0) return "pendiente"
    val minutes = delta / 60_000
    return when {
        minutes < 1 -> "< 1 min"
        minutes < 60 -> "$minutes min"
        minutes < 1440 -> "${minutes / 60} h ${minutes % 60} min"
        else -> "${minutes / 1440} d ${(minutes % 1440) / 60} h"
    }
}

/** "42%" o "4,5%". */
fun percentText(value: Double): String = "${formatNumber(value.coerceIn(0.0, 100.0))}%"

fun formatNumber(value: Double, decimals: Int = 1): String {
    val factor = 10.0.pow(decimals)
    val rounded = kotlin.math.round(value * factor) / factor
    val negative = rounded < 0
    val absolute = kotlin.math.abs(rounded)
    val integerPart = absolute.toLong().toString()
    val grouped = integerPart.reversed().chunked(3).joinToString(".").reversed()
    val fraction = ((absolute - absolute.toLong()) * factor).toLong()
    val text = if (decimals > 0 && fraction > 0) {
        grouped + "," + fraction.toString().padStart(decimals, '0').trimEnd('0')
    } else {
        grouped
    }
    return if (negative) "-$text" else text
}

private fun Double.pow(exponent: Int): Double {
    var result = 1.0
    repeat(exponent) { result *= this }
    return result
}

/** "+12%", "−3%", "0%". */
fun deltaText(value: Double): String {
    val rounded = kotlin.math.round(value * 10) / 10
    val sign = when {
        rounded > 0 -> "+"
        rounded < 0 -> "−"
        else -> ""
    }
    return "$sign${formatNumber(kotlin.math.abs(rounded))}%"
}

fun amountText(value: Double, currency: String? = "USD"): String {
    val symbol = when (currency?.uppercase()) {
        "USD", null -> "US$"
        "EUR" -> "€"
        "GBP" -> "£"
        else -> "$currency "
    }
    val formatted = formatNumber(value, 2)
    return "$symbol$formatted"
}

fun planTitle(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    return raw.replaceFirstChar { it.uppercase() }
}
