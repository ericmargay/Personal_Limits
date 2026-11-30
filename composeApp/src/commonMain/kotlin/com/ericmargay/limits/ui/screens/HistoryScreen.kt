package com.ericmargay.limits.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ericmargay.limits.core.AccountNaming
import com.ericmargay.limits.core.AccountDescriptor
import com.ericmargay.limits.core.AppState
import com.ericmargay.limits.core.BucketUnit
import com.ericmargay.limits.core.HistoryChange
import com.ericmargay.limits.core.HistorySeries
import com.ericmargay.limits.core.HistorySummary
import com.ericmargay.limits.core.buckets
import com.ericmargay.limits.core.changes
import com.ericmargay.limits.core.deltaText
import com.ericmargay.limits.core.formatNumber
import com.ericmargay.limits.core.percentText
import com.ericmargay.limits.core.projection
import com.ericmargay.limits.core.relativeTime
import com.ericmargay.limits.core.series
import com.ericmargay.limits.core.summary
import com.ericmargay.limits.platform.formatClock
import com.ericmargay.limits.platform.formatDayMonth
import com.ericmargay.limits.platform.nowMillis
import com.ericmargay.limits.ui.components.ConsumptionBars
import com.ericmargay.limits.ui.components.GlassCard
import com.ericmargay.limits.ui.components.Hairline
import com.ericmargay.limits.ui.components.MicroLabel
import com.ericmargay.limits.ui.components.Pill
import com.ericmargay.limits.ui.components.ProgressLine
import com.ericmargay.limits.ui.components.RoundIconButton
import com.ericmargay.limits.ui.components.SegmentedControl
import com.ericmargay.limits.ui.components.UsageChart
import com.ericmargay.limits.ui.theme.Ink
import com.ericmargay.limits.ui.theme.Shapes
import com.ericmargay.limits.ui.theme.Type
import com.ericmargay.limits.ui.theme.accent
import com.ericmargay.limits.ui.theme.limitColor

private enum class Period(val label: String, val spanMillis: Long, val unit: BucketUnit) {
    DAY("24 h", 86_400_000L, BucketUnit.HOUR),
    WEEK("7 d", 7 * 86_400_000L, BucketUnit.DAY),
    MONTH("30 d", 30 * 86_400_000L, BucketUnit.DAY),
    QUARTER("90 d", 90 * 86_400_000L, BucketUnit.DAY),
}

@Composable
fun HistoryScreen(state: AppState, modifier: Modifier = Modifier) {
    val accounts = state.historyAccounts()
    var selectedAccount by remember { mutableStateOf(state.historyTarget ?: accounts.firstOrNull()) }
    var period by remember { mutableStateOf(Period.WEEK) }
    var selectedSeriesId by remember { mutableStateOf<String?>(null) }
    var refreshTick by remember { mutableLongStateOf(0L) }

    val archive = remember(state.historyVersion, state.demoMode, refreshTick) { state.archive() }
    val series = remember(selectedAccount, state.historyVersion, state.demoMode, refreshTick) {
        selectedAccount?.let { account -> archive.history(account)?.series(null) } ?: emptyList()
    }
    // Por defecto, la ventana más estable (menos reinicios): la sesión de 5 h
    // dibujada durante 7 días es una sierra que no se lee.
    val defaultSeries = series.minByOrNull { it.resets.size } ?: series.firstOrNull()
    val selectedSeries = series.firstOrNull { it.id == selectedSeriesId } ?: defaultSeries

    val now = nowMillis()
    val from = now - period.spanMillis
    val summary: HistorySummary? = selectedSeries?.summary(from, now)

    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 20.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundIconButton(onClick = { state.screen = com.ericmargay.limits.core.Screen.DASHBOARD }) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Volver",
                    tint = Ink.TextDim,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Historial", style = Type.title, color = Ink.Text)
                MicroLabel("${archive.sampleCount} lecturas guardadas", color = Ink.TextFaint)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SegmentedControl(
                options = Period.entries,
                selected = period,
                label = { it.label },
                onSelect = {
                    period = it
                    refreshTick++
                },
            )
            Spacer(Modifier.weight(1f))
            Text(
                when (period) {
                    Period.DAY -> "últimas 24 h"
                    Period.WEEK -> "últimos 7 días"
                    Period.MONTH -> "últimos 30 días"
                    Period.QUARTER -> "últimos 90 días"
                },
                style = Type.micro,
                color = Ink.TextFaint,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 34.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (accounts.size > 1) {
                AccountChips(
                    state = state,
                    accounts = accounts,
                    selected = selectedAccount,
                    onSelect = {
                        selectedAccount = it
                        selectedSeriesId = null
                        state.selectHistoryAccount(it)
                    },
                )
            }

            if (selectedSeries == null) {
                EmptyHistory(state)
            } else {
                if (series.size > 1) {
                    SeriesChips(series, selectedSeries.id) {
                        selectedSeriesId = it
                    }
                }
                ChartCard(
                    series = selectedSeries,
                    summary = summary,
                    from = from,
                    to = now,
                    period = period,
                )
                ConsumptionCard(selectedSeries, from, now, period)
                selectedSeries.projection(now)?.let { projection ->
                    ProjectionCard(
                        ratePerHour = projection.ratePerHour,
                        reachesLimitAt = projection.reachesLimitAt,
                        percentAtReset = projection.percentAtReset,
                        resetsAt = projection.resetsAt,
                        accent = Ink.Mint,
                    )
                }
                ChangesCard(selectedSeries, from, now)
            }

            Text(
                "Solo en este dispositivo. Las lecturas se reducen a una por hora a partir de la semana.",
                style = Type.caption,
                color = Ink.TextFaint,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun AccountChips(
    state: AppState,
    accounts: List<com.ericmargay.limits.core.AccountKey>,
    selected: com.ericmargay.limits.core.AccountKey?,
    onSelect: (com.ericmargay.limits.core.AccountKey) -> Unit,
) {
    val descriptors = accounts.map { AccountDescriptor(it, state.connections[it]?.nickname, state.connections[it]?.label) }
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        accounts.forEach { account ->
            val active = account == selected
            val tint = account.provider.accent()
            Row(
                Modifier
                    .clip(Shapes.pill)
                    .background(if (active) tint.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.03f))
                    .border(1.dp, if (active) tint.copy(alpha = 0.4f) else Ink.Hairline, Shapes.pill)
                    .clickable { onSelect(account) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (active) tint else Ink.TextFaint),
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    AccountNaming.title(account, descriptors),
                    style = Type.caption,
                    color = if (active) Ink.Text else Ink.TextDim,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SeriesChips(series: List<HistorySeries>, selectedId: String, onSelect: (String) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        series.forEach { item ->
            val active = item.id == selectedId
            Box(
                Modifier
                    .clip(Shapes.pill)
                    .background(if (active) Ink.SurfaceTop else Color.Transparent)
                    .border(1.dp, if (active) Ink.Hairline else Ink.Hairline.copy(alpha = 0.5f), Shapes.pill)
                    .clickable { onSelect(item.id) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    item.label,
                    style = Type.caption,
                    color = if (active) Ink.Text else Ink.TextFaint,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ChartCard(
    series: HistorySeries,
    summary: HistorySummary?,
    from: Long,
    to: Long,
    period: Period,
) {
    val last = series.points.lastOrNull()
    val accent = limitColor(last?.percent ?: 0.0)
    GlassCard(accent = accent.copy(alpha = 0.6f), padding = PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                MicroLabel(series.label, color = Ink.TextDim)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        last?.let { percentText(it.percent) } ?: "—",
                        style = Type.display,
                        color = accent,
                    )
                    summary?.netChange?.let { change ->
                        Spacer(Modifier.width(8.dp))
                        Text(
                            deltaText(change),
                            style = Type.caption,
                            color = if (change > 0) Ink.Amber else Ink.Mint,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                }
            }
            Pill(
                text = when (period) {
                    Period.DAY -> "últimas 24 h"
                    Period.WEEK -> "7 días"
                    Period.MONTH -> "30 días"
                    Period.QUARTER -> "90 días"
                },
                tint = accent,
            )
        }
        Spacer(Modifier.height(14.dp))
        UsageChart(
            points = series.points,
            from = from,
            to = to,
            accent = accent,
            resets = series.resets,
            modifier = Modifier
                .fillMaxWidth()
                .height(168.dp),
        )
        Spacer(Modifier.height(12.dp))
        Hairline()
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            SummaryStat("Total", summary?.consumed?.let { "${formatNumber(it)}%" } ?: "—", Modifier.weight(1f))
            SummaryStat("Pico", summary?.peak?.let { percentText(it.percent) } ?: "—", Modifier.weight(1f), tint = Ink.Amber)
            SummaryStat("Reinicios", (summary?.resets ?: 0).toString(), Modifier.weight(1f))
            SummaryStat(
                "Ritmo",
                summary?.ratePerHour?.let { "${formatNumber(it)}%/h" } ?: "—",
                Modifier.weight(1f),
                tint = Ink.Sky,
            )
        }
    }
}

@Composable
private fun SummaryStat(label: String, value: String, modifier: Modifier = Modifier, tint: Color = Ink.Text) {
    Column(modifier) {
        MicroLabel(label, color = Ink.TextFaint)
        Spacer(Modifier.height(5.dp))
        Text(value, style = Type.statSmall.copy(fontSize = 17.sp), color = tint, maxLines = 1)
    }
}

@Composable
private fun ConsumptionCard(series: HistorySeries, from: Long, to: Long, period: Period) {
    val buckets = remember(series.id, from, to) { series.buckets(from, to, period.unit) }
    if (buckets.isEmpty()) return
    val accent = Ink.Sky
    val peak = buckets.maxByOrNull { it.consumed }
    GlassCard(accent = accent.copy(alpha = 0.5f), padding = PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MicroLabel("Consumo", color = Ink.TextDim)
            Spacer(Modifier.weight(1f))
            Text(
                if (period.unit == BucketUnit.HOUR) "por hora" else "por día",
                style = Type.caption,
                color = Ink.TextFaint,
            )
        }
        Spacer(Modifier.height(12.dp))
        ConsumptionBars(
            buckets = buckets,
            accent = accent,
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp),
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                peak?.let { "Máximo ${formatNumber(it.consumed)}% el ${if (period.unit == BucketUnit.HOUR) formatClock(it.start) else formatDayMonth(it.start)}" }
                    ?: "Sin consumo en el periodo",
                style = Type.caption,
                color = Ink.TextDim,
            )
        }
    }
}

@Composable
private fun ProjectionCard(
    ratePerHour: Double,
    reachesLimitAt: Long?,
    percentAtReset: Double?,
    resetsAt: Long?,
    accent: Color,
) {
    GlassCard(accent = accent.copy(alpha = 0.5f), padding = PaddingValues(18.dp)) {
        MicroLabel("Proyección", color = Ink.TextDim)
        Spacer(Modifier.height(8.dp))
        Text(
            when {
                reachesLimitAt != null -> "A este ritmo llegarás al 100 % a las ${formatClock(reachesLimitAt)}."
                percentAtReset != null -> "A este ritmo acabarás el periodo en ${percentText(percentAtReset)}, antes del reinicio."
                else -> "El uso no está subiendo ahora mismo."
            },
            style = Type.body,
            color = Ink.Text,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "${formatNumber(ratePerHour)}% por hora" +
                (resetsAt?.let { " · reinicio ${relativeTime(it)}" } ?: ""),
            style = Type.caption,
            color = Ink.TextDim,
        )
        Spacer(Modifier.height(12.dp))
        ProgressLine(
            fraction = ((percentAtReset ?: 100.0) / 100).toFloat(),
            accent = accent,
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp),
        )
    }
}

@Composable
private fun ChangesCard(series: HistorySeries, from: Long, to: Long) {
    val changes = remember(series.id, from, to) { series.changes(from, to).take(7) }
    GlassCard(padding = PaddingValues(18.dp)) {
        MicroLabel("Cambios recientes", color = Ink.TextDim)
        Spacer(Modifier.height(10.dp))
        if (changes.isEmpty()) {
            Text("Sin cambios en el periodo.", style = Type.caption, color = Ink.TextFaint)
        } else {
            changes.forEachIndexed { index, change ->
                ChangeRow(change)
                if (index != changes.lastIndex) {
                    Spacer(Modifier.height(10.dp))
                    Hairline(alpha = 0.45f)
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
}

@Composable
private fun ChangeRow(change: HistoryChange) {
    val up = change.delta > 0
    val tint = if (change.isReset) Ink.Sky else if (up) Ink.Amber else Ink.Mint
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(tint),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (change.isReset) "Reinicio de ${change.label}" else change.label,
                style = Type.caption,
                color = Ink.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(relativeTime(change.date), style = Type.caption, color = Ink.TextFaint)
        }
        Text(
            "${percentText(change.from)} → ${percentText(change.to)}",
            style = Type.mono,
            color = tint,
        )
    }
}

@Composable
private fun EmptyHistory(state: AppState) {
    GlassCard(accent = Ink.Sky.copy(alpha = 0.4f), padding = PaddingValues(20.dp)) {
        Text("Aún no hay historial", style = Type.title, color = Ink.Text)
        Spacer(Modifier.height(6.dp))
        Text(
            "Cada lectura correcta se guarda aquí para dibujar la evolución de tus límites. Conecta una cuenta o activa los datos de ejemplo.",
            style = Type.body,
            color = Ink.TextDim,
        )
        Spacer(Modifier.height(14.dp))
        if (!state.demoMode) {
            Text(
                "Explorar con datos de ejemplo",
                style = Type.caption,
                color = Ink.Mint,
                modifier = Modifier.clickable { state.toggleDemo(true) },
            )
        }
    }
}
