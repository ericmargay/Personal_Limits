package com.ericmargay.limits.core

import com.ericmargay.limits.platform.KeyValueStore
import com.ericmargay.limits.platform.nowMillis
import com.ericmargay.limits.platform.startOfDay
import kotlinx.serialization.Serializable

// ------------------------------------------------------------------- Modelo

/** Una lectura tal como se guarda en el historial. */
@Serializable
data class HistorySample(
    val date: Long,
    val windows: List<HistoryValue> = emptyList(),
    val credits: HistoryCredit? = null,
) {
    fun value(id: String): HistoryValue? = windows.firstOrNull { it.id == id }
}

@Serializable
data class HistoryValue(val id: String, val percent: Double, val resetsAt: Long? = null)

@Serializable
data class HistoryCredit(val percent: Double, val used: Double? = null, val limit: Double? = null)

@Serializable
data class HistoryWindowInfo(val label: String, val detail: String? = null)

/** Historial de una cuenta. */
@Serializable
data class ProviderHistory(
    val samples: List<HistorySample> = emptyList(),
    val account: String? = null,
    val windowInfo: Map<String, HistoryWindowInfo> = emptyMap(),
    val windowOrder: List<String> = emptyList(),
    val currency: String? = null,
)

@Serializable
data class HistoryArchive(
    /** Por cuenta (`AccountKey.rawValue`). */
    val providers: Map<String, ProviderHistory> = emptyMap(),
    val compactedAt: Long? = null,
) {
    fun history(key: AccountKey): ProviderHistory? = providers[key.rawValue]

    val accounts: List<AccountKey>
        get() = providers.filter { it.value.samples.isNotEmpty() }
            .mapNotNull { AccountKey.parse(it.key) }
            .sorted()

    val sampleCount: Int get() = providers.values.sumOf { it.samples.size }
}

// ---------------------------------------------------------------- Análisis

data class HistoryPoint(
    val date: Long,
    val percent: Double,
    val resetsAt: Long?,
    val amount: Double?,
    val segment: Int,
)

data class HistorySeries(
    val id: String,
    val kind: Kind,
    val label: String,
    val detail: String?,
    val currency: String?,
    val points: List<HistoryPoint>,
    val resets: List<Long>,
) {
    enum class Kind { WINDOW, CREDITS }

    companion object {
        const val CREDITS_ID = "credits"
    }
}

data class HistorySummary(
    var first: HistoryPoint? = null,
    var last: HistoryPoint? = null,
    var consumed: Double = 0.0,
    var consumedAmount: Double? = null,
    var peak: HistoryPoint? = null,
    var resets: Int = 0,
    var readings: Int = 0,
) {
    val span: Long get() = if (first != null && last != null) last!!.date - first!!.date else 0L
    val netChange: Double?
        get() {
            val a = first ?: return null
            val b = last ?: return null
            return if (a.date < b.date) b.percent - a.percent else null
        }
    val ratePerHour: Double?
        get() = if (span >= 1_800_000) consumed / (span / 3_600_000.0) else null
}

data class HistoryBucket(val start: Long, val consumed: Double)

data class HistoryChange(
    val date: Long,
    val seriesId: String,
    val label: String,
    val from: Double,
    val to: Double,
    val fromAmount: Double?,
    val toAmount: Double?,
    val currency: String?,
    val isReset: Boolean,
) {
    val delta: Double get() = to - from
}

data class HistoryProjection(
    val ratePerHour: Double,
    val resetsAt: Long?,
    val reachesLimitAt: Long?,
    val percentAtReset: Double?,
)

enum class BucketUnit { HOUR, DAY }

object HistoryMath {
    fun isReset(a: HistoryValue, aDate: Long, b: HistoryValue, bDate: Long): Boolean {
        if (b.percent < a.percent - 0.5) return true
        if (a.percent > 0) {
            val previousReset = a.resetsAt
            val nextReset = b.resetsAt
            if (previousReset != null && previousReset <= bDate && nextReset != null &&
                nextReset - previousReset > 600_000
            ) {
                return true
            }
        }
        return false
    }

    fun isReset(a: HistoryCredit, b: HistoryCredit): Boolean {
        if (b.percent < a.percent - 0.5) return true
        val usedA = a.used
        val usedB = b.used
        return usedA != null && usedB != null && usedB < usedA - 0.005
    }

    fun isReset(a: HistorySample, b: HistorySample): Boolean {
        for (value in b.windows) {
            val previous = a.value(value.id) ?: continue
            if (isReset(previous, a.date, value, b.date)) return true
        }
        val creditsA = a.credits
        val creditsB = b.credits
        return creditsA != null && creditsB != null && isReset(creditsA, creditsB)
    }

    fun resetDate(announced: Long?, aDate: Long, bDate: Long): Long {
        if (announced != null && announced in aDate..bDate) return announced
        return aDate + (bDate - aDate) / 2
    }
}

/** Una serie por ventana (en el orden del proveedor) y otra de créditos si los hay. */
fun ProviderHistory.series(since: Long? = null): List<HistorySeries> {
    val startIndex = if (since != null) {
        (lowerBound(samples, since) { it.date } - 1).coerceAtLeast(0)
    } else {
        0
    }
    val visible = samples.subList(startIndex, samples.size)

    val ids = windowOrder.toMutableList()
    visible.forEach { sample ->
        sample.windows.forEach { value -> if (value.id !in ids) ids.add(value.id) }
    }

    val result = mutableListOf<HistorySeries>()
    for (id in ids) {
        val points = mutableListOf<HistoryPoint>()
        val resets = mutableListOf<Long>()
        var previous: Pair<HistoryValue, Long>? = null
        var segment = 0
        for (sample in visible) {
            val value = sample.value(id) ?: continue
            val prior = previous
            if (prior != null && HistoryMath.isReset(prior.first, prior.second, value, sample.date)) {
                segment += 1
                resets.add(HistoryMath.resetDate(prior.first.resetsAt, prior.second, sample.date))
            }
            points.add(HistoryPoint(sample.date, value.percent, value.resetsAt, null, segment))
            previous = value to sample.date
        }
        if (points.isEmpty()) continue
        val info = windowInfo[id]
        result.add(
            HistorySeries(id, HistorySeries.Kind.WINDOW, info?.label ?: id, info?.detail, null, points, resets),
        )
    }

    val creditPoints = mutableListOf<HistoryPoint>()
    val creditResets = mutableListOf<Long>()
    var previousCredit: Pair<HistoryCredit, Long>? = null
    var creditSegment = 0
    for (sample in visible) {
        val credit = sample.credits ?: continue
        val prior = previousCredit
        if (prior != null && HistoryMath.isReset(prior.first, credit)) {
            creditSegment += 1
            creditResets.add(HistoryMath.resetDate(null, prior.second, sample.date))
        }
        creditPoints.add(HistoryPoint(sample.date, credit.percent, null, credit.used, creditSegment))
        previousCredit = credit to sample.date
    }
    if (creditPoints.isNotEmpty()) {
        result.add(
            HistorySeries(
                HistorySeries.CREDITS_ID,
                HistorySeries.Kind.CREDITS,
                "Uso extra",
                "créditos",
                currency,
                creditPoints,
                creditResets,
            ),
        )
    }
    return result
}

/** Lecturas dentro de `[start, end]` precedidas de la última anterior a `start`. */
private fun HistorySeries.rangePoints(start: Long, end: Long): List<HistoryPoint> {
    val lower = (lowerBound(points, start) { it.date } - 1).coerceAtLeast(0)
    val upper = upperBound(points, end) { it.date }
    if (lower >= upper) return emptyList()
    return points.subList(lower, upper)
}

private fun increment(a: HistoryPoint, b: HistoryPoint): Double =
    if (b.segment != a.segment) b.percent else maxOf(0.0, b.percent - a.percent)

private fun amountIncrement(a: HistoryPoint, b: HistoryPoint): Double? {
    val to = b.amount ?: return null
    if (b.segment != a.segment) return to
    val from = a.amount ?: return null
    return maxOf(0.0, to - from)
}

fun HistorySeries.summary(start: Long, end: Long): HistorySummary {
    val range = rangePoints(start, end)
    val summary = HistorySummary()
    if (range.isEmpty()) return summary
    summary.first = range.first()
    summary.last = range.last()
    val inside = range.filter { it.date >= start }
    summary.readings = inside.size
    summary.peak = (inside.ifEmpty { range }).maxByOrNull { it.percent }
    var amount: Double? = if (kind == HistorySeries.Kind.CREDITS) 0.0 else null
    for (index in 1 until range.size) {
        val a = range[index - 1]
        val b = range[index]
        summary.consumed += increment(a, b)
        if (b.segment != a.segment) summary.resets += 1
        amountIncrement(a, b)?.let { inc -> amount = (amount ?: 0.0) + inc }
    }
    summary.consumedAmount = amount
    return summary
}

/** Consumo repartido en horas o días, incluidos los que no tuvieron uso. */
fun HistorySeries.buckets(start: Long, end: Long, unit: BucketUnit): List<HistoryBucket> {
    val range = rangePoints(start, end)
    val bucketOf: (Long) -> Long = if (unit == BucketUnit.HOUR) ::hourStart else ::startOfDay

    val totals = mutableMapOf<Long, Double>()
    for (index in 1 until range.size) {
        val inc = increment(range[index - 1], range[index])
        if (inc <= 0) continue
        val key = bucketOf(range[index].date)
        totals[key] = (totals[key] ?: 0.0) + inc
    }

    val result = mutableListOf<HistoryBucket>()
    var cursor = bucketOf(start)
    while (cursor <= end && result.size < 200) {
        result.add(HistoryBucket(cursor, totals[cursor] ?: 0.0))
        cursor = if (unit == BucketUnit.HOUR) {
            cursor + 3_600_000L
        } else {
            // +12 h para no caer en el borde de un cambio de hora.
            startOfDay(cursor + 86_400_000L + 12 * 3_600_000L)
        }
    }
    return result
}

/** Cambios de al menos `threshold` puntos (y todos los reinicios) dentro del periodo. */
fun HistorySeries.changes(start: Long, end: Long, threshold: Double = 0.5): List<HistoryChange> {
    val range = rangePoints(start, end)
    val result = mutableListOf<HistoryChange>()
    for (index in 1 until range.size) {
        val a = range[index - 1]
        val b = range[index]
        if (b.date < start) continue
        val reset = b.segment != a.segment
        val amountChanged = (a.amount ?: 0.0) != (b.amount ?: 0.0)
        if (!reset && kotlin.math.abs(b.percent - a.percent) < threshold && !amountChanged) continue
        result.add(
            HistoryChange(
                b.date, id, label, a.percent, b.percent, a.amount, b.amount, currency, reset,
            ),
        )
    }
    return result.reversed()
}

/** Proyección de la ventana actual según el ritmo desde su último reinicio. */
fun HistorySeries.projection(now: Long = nowMillis()): HistoryProjection? {
    if (kind != HistorySeries.Kind.WINDOW) return null
    val last = points.lastOrNull() ?: return null
    if (last.percent >= 100) return null
    val reset = last.resetsAt ?: return null
    if (reset <= now) return null
    if (now - last.date >= 3 * 3_600_000L) return null
    val current = points.reversed().takeWhile { it.segment == last.segment }
    val first = current.lastOrNull() ?: return null
    val elapsed = last.date - first.date
    if (elapsed < 15 * 60_000L) return null
    val rate = (last.percent - first.percent) / (elapsed / 3_600_000.0)
    if (rate <= 0.05) return null
    val hitsLimit = last.date + (((100 - last.percent) / rate) * 3_600_000).toLong()
    return if (hitsLimit < reset) {
        HistoryProjection(rate, reset, hitsLimit, null)
    } else {
        HistoryProjection(rate, reset, null, minOf(100.0, last.percent + rate * (reset - last.date) / 3_600_000.0))
    }
}

private fun hourStart(millis: Long): Long {
    val day = startOfDay(millis)
    return day + ((millis - day) / 3_600_000L) * 3_600_000L
}

/** Primer índice cuyo elemento tiene fecha >= `date`. */
fun <T> lowerBound(items: List<T>, date: Long, key: (T) -> Long): Int {
    var low = 0
    var high = items.size
    while (low < high) {
        val mid = (low + high) / 2
        if (key(items[mid]) < date) low = mid + 1 else high = mid
    }
    return low
}

/** Primer índice cuyo elemento tiene fecha > `date`. */
fun <T> upperBound(items: List<T>, date: Long, key: (T) -> Long): Int {
    var low = 0
    var high = items.size
    while (low < high) {
        val mid = (low + high) / 2
        if (key(items[mid]) <= date) low = mid + 1 else high = mid
    }
    return low
}

// ---------------------------------------------------------------- Almacén

/**
 * Historial de lecturas en el almacén local. Para que no crezca sin control:
 * - si una lectura repite los valores de las dos anteriores, se alarga el tramo;
 * - las lecturas de más de una semana se reducen a una por hora;
 * - se borra lo que supera el plazo elegido en Ajustes.
 */
class HistoryStore(
    private val store: KeyValueStore,
    private val settings: SettingsStore,
) {
    fun load(): HistoryArchive {
        val raw = store.getString(KEY) ?: return HistoryArchive()
        return runCatching { StoreJson.decodeFromString<HistoryArchive>(raw) }.getOrNull()
            ?: HistoryArchive()
    }

    fun record(usages: List<ProviderUsage>, now: Long = nowMillis()) {
        if (!settings.historyEnabled || usages.isEmpty()) return
        val archive = load()
        val providers = archive.providers.toMutableMap()
        for (usage in usages) {
            val current = providers[usage.key.rawValue] ?: ProviderHistory()
            providers[usage.key.rawValue] = current.append(usage)
        }
        val pruned = HistoryArchive(providers, archive.compactedAt).prune(now, settings.retentionDays)
        persist(pruned)
    }

    fun clear(account: AccountKey? = null) {
        if (account == null) {
            store.remove(KEY)
            return
        }
        val archive = load()
        persist(HistoryArchive(archive.providers - account.rawValue, archive.compactedAt))
    }

    fun fileSizeBytes(): Int = store.getString(KEY)?.encodeToByteArray()?.size ?: 0

    private fun persist(archive: HistoryArchive) {
        if (archive.providers.isEmpty()) {
            store.remove(KEY)
        } else {
            store.putString(KEY, StoreJson.encodeToString(archive))
        }
    }

    private companion object {
        const val KEY = "usage-history.v1"
    }
}

private fun HistorySample.hasSameValuesAs(other: HistorySample): Boolean {
    if (windows.size != other.windows.size) return false
    if (credits?.percent != other.credits?.percent) return false
    if (credits?.used != other.credits?.used) return false
    for (index in windows.indices) {
        val a = windows[index]
        val b = other.windows[index]
        if (a.id != b.id || a.percent != b.percent) return false
        val ra = a.resetsAt
        val rb = b.resetsAt
        if (ra == null && rb == null) continue
        if (ra != null && rb != null && kotlin.math.abs(ra - rb) <= 120_000) continue
        return false
    }
    return true
}

fun ProviderHistory.append(usage: ProviderUsage): ProviderHistory {
    val info = windowInfo.toMutableMap()
    usage.windows.forEach { info[it.id] = HistoryWindowInfo(it.label, it.detail) }
    val ids = usage.windows.map { it.id }
    val order = ids + windowOrder.filter { it !in ids }

    val sample = HistorySample(
        date = usage.fetchedAt,
        windows = usage.windows.map {
            HistoryValue(it.id, roundTenth(it.clampedPercent), it.resetsAt)
        },
        credits = usage.credits?.let {
            HistoryCredit(roundTenth(it.percentValue), it.used?.let { u -> kotlin.math.round(u * 100) / 100 }, it.limit)
        },
    )

    val updated = copy(
        windowInfo = info,
        windowOrder = order,
        currency = usage.credits?.currency ?: currency,
        account = usage.account?.takeIf { it.isNotEmpty() } ?: account,
    )
    val last = samples.lastOrNull() ?: return updated.copy(samples = samples + sample)
    if (sample.date <= last.date) return updated

    val beforeLast = samples.getOrNull(samples.size - 2)
    val nextSamples = if (beforeLast != null && sample.hasSameValuesAs(last) && beforeLast.hasSameValuesAs(last)) {
        samples.dropLast(1) + sample
    } else {
        samples + sample
    }
    return updated.copy(samples = nextSamples)
}

fun ProviderHistory.compact(before: Long): ProviderHistory {
    val end = samples.indexOfFirst { it.date >= before }.let { if (it < 0) samples.size else it }
    if (end <= 2) return this
    val kept = mutableListOf<HistorySample>()
    for (index in 0 until end) {
        val sample = samples[index]
        val next = samples.getOrNull(index + 1)
        val previous = samples.getOrNull(index - 1)
        val lastOfHour = next == null || hourIndex(next.date) != hourIndex(sample.date)
        val beforeReset = next != null && HistoryMath.isReset(sample, next)
        val afterReset = previous != null && HistoryMath.isReset(previous, sample)
        if (index == 0 || lastOfHour || beforeReset || afterReset) kept.add(sample)
    }
    return copy(samples = kept + samples.drop(end))
}

fun HistoryArchive.prune(now: Long, retentionDays: Int, force: Boolean = false): HistoryArchive {
    val cutoff = now - retentionDays * 86_400_000L
    val compactBefore = now - 7 * 86_400_000L
    val shouldCompact = force || compactedAt == null || now - compactedAt > 12 * 3_600_000L
    val providers = mutableMapOf<String, ProviderHistory>()
    for ((key, history) in this.providers) {
        var next = history.copy(samples = history.samples.filter { it.date >= cutoff })
        if (shouldCompact) next = next.compact(compactBefore)
        val overflow = next.samples.size - MAX_SAMPLES_PER_PROVIDER
        if (overflow > 0) next = next.copy(samples = next.samples.drop(overflow))
        if (next.samples.isNotEmpty()) providers[key] = next
    }
    return HistoryArchive(providers, if (shouldCompact) now else compactedAt)
}

/** Tope de lecturas por cuenta (unos 1,5 MB por cuenta a 100 bytes por lectura). */
private const val MAX_SAMPLES_PER_PROVIDER = 15_000

private fun hourIndex(millis: Long): Long = millis / 3_600_000L

private fun roundTenth(value: Double): Double = kotlin.math.round(value * 10) / 10

/** Subida neta de cada ventana en las últimas 24 h, por cuenta. */
fun HistoryArchive.trends(accounts: List<AccountKey>, now: Long = nowMillis()): Map<AccountKey, Map<String, Double>> {
    val start = now - 86_400_000L
    return accounts.associateWith { account ->
        val history = history(account) ?: return@associateWith emptyMap<String, Double>()
        history.series(start)
            .filter { it.kind == HistorySeries.Kind.WINDOW }
            .mapNotNull { series ->
                val summary = series.summary(start, now)
                if (summary.span <= 0) return@mapNotNull null
                val change = summary.netChange
                when {
                    change == null -> series.id to summary.consumed
                    else -> series.id to change
                }
            }
            .toMap()
    }
}
