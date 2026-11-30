package com.ericmargay.limits.platform

import io.ktor.client.HttpClient

/** Almacén clave-valor multiplataforma (UserDefaults / SharedPreferences / prefs). */
interface KeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String?)
    fun remove(key: String)
}

expect fun nowMillis(): Long

/** Epoch millis de una fecha ISO-8601 (con o sin fracciones) o "yyyy-MM-dd". */
expect fun parseIsoMillis(text: String): Long?

expect fun formatClock(millis: Long): String
expect fun formatDayMonth(millis: Long): String
expect fun startOfDay(millis: Long): Long

expect fun createHttpClient(): HttpClient
expect fun createStore(): KeyValueStore
