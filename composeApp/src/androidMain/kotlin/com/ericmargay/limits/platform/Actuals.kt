package com.ericmargay.limits.platform

import android.content.Context
import android.content.SharedPreferences
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Date
import java.util.Locale

/** Contexto de aplicación para el almacén y el cliente HTTP. */
object AndroidApp {
    lateinit var context: Context
        private set

    fun init(context: Context) {
        if (!this::context.isInitialized) this.context = context.applicationContext
    }
}

actual fun nowMillis(): Long = System.currentTimeMillis()

actual fun parseIsoMillis(text: String): Long? {
    if (text.isBlank()) return null
    return runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
        ?: runCatching {
            LocalDate.parse(text.take(10)).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }.getOrNull()
}

actual fun formatClock(millis: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

actual fun formatDayMonth(millis: Long): String =
    SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(millis))

actual fun startOfDay(millis: Long): Long =
    Instant.ofEpochMilli(millis)
        .atZone(ZoneId.systemDefault())
        .toLocalDate()
        .atStartOfDay(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli()

actual fun createHttpClient(): HttpClient = HttpClient(CIO) {
    install(HttpTimeout) {
        requestTimeoutMillis = 20_000
        connectTimeoutMillis = 12_000
        socketTimeoutMillis = 20_000
    }
}

actual fun createStore(): KeyValueStore =
    PrefsStore(AndroidApp.context.getSharedPreferences("limits.store", Context.MODE_PRIVATE))

private class PrefsStore(private val prefs: SharedPreferences) : KeyValueStore {
    override fun getString(key: String): String? = prefs.getString(key, null)
    override fun putString(key: String, value: String?) {
        prefs.edit().apply { if (value == null) remove(key) else putString(key, value) }.apply()
    }
    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }
}
