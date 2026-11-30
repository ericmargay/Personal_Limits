package com.ericmargay.limits.platform

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.HttpTimeout
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSISO8601DateFormatter
import platform.Foundation.NSISO8601DateFormatWithFractionalSeconds
import platform.Foundation.NSISO8601DateFormatWithInternetDateTime
import platform.Foundation.NSCalendar
import platform.Foundation.NSLocale
import platform.Foundation.NSUserDefaults
import platform.Foundation.currentLocale
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeIntervalSince1970

actual fun nowMillis(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

private val isoFractional: NSISO8601DateFormatter by lazy {
    NSISO8601DateFormatter().apply {
        formatOptions = NSISO8601DateFormatWithInternetDateTime or
            NSISO8601DateFormatWithFractionalSeconds
    }
}

private val iso: NSISO8601DateFormatter by lazy {
    NSISO8601DateFormatter().apply {
        formatOptions = NSISO8601DateFormatWithInternetDateTime
    }
}

actual fun parseIsoMillis(text: String): Long? {
    if (text.isBlank()) return null
    isoFractional.dateFromString(text)?.let { return (it.timeIntervalSince1970 * 1000.0).toLong() }
    iso.dateFromString(text)?.let { return (it.timeIntervalSince1970 * 1000.0).toLong() }
    // Solo fecha ("2026-10-01"): se interpreta como medianoche UTC.
    iso.dateFromString(text.take(10) + "T00:00:00Z")?.let {
        return (it.timeIntervalSince1970 * 1000.0).toLong()
    }
    return null
}

private fun formatter(pattern: String): NSDateFormatter = NSDateFormatter().apply {
    locale = NSLocale.currentLocale
    dateFormat = pattern
}

actual fun formatClock(millis: Long): String =
    formatter("HH:mm").stringFromDate(NSDate.dateWithTimeIntervalSince1970(millis / 1000.0))

actual fun formatDayMonth(millis: Long): String =
    formatter("d MMM").stringFromDate(NSDate.dateWithTimeIntervalSince1970(millis / 1000.0))

actual fun startOfDay(millis: Long): Long {
    val date = NSDate.dateWithTimeIntervalSince1970(millis / 1000.0)
    val start = NSCalendar.currentCalendar.startOfDayForDate(date)
    return (start.timeIntervalSince1970 * 1000.0).toLong()
}

actual fun createHttpClient(): HttpClient = HttpClient(Darwin) {
    install(HttpTimeout) {
        requestTimeoutMillis = 20_000
        connectTimeoutMillis = 12_000
        socketTimeoutMillis = 20_000
    }
}

actual fun createStore(): KeyValueStore = DefaultsStore(NSUserDefaults.standardUserDefaults)

private class DefaultsStore(private val defaults: NSUserDefaults) : KeyValueStore {
    override fun getString(key: String): String? = defaults.stringForKey(key)
    override fun putString(key: String, value: String?) {
        if (value == null) defaults.removeObjectForKey(key) else defaults.setObject(value, key)
    }
    override fun remove(key: String) = defaults.removeObjectForKey(key)
}
