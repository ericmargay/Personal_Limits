package com.ericmargay.limits.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ericmargay.limits.core.AppState
import com.ericmargay.limits.core.CardUi
import com.ericmargay.limits.core.CreditInfo
import com.ericmargay.limits.core.ProviderID
import com.ericmargay.limits.core.UsageWindow
import com.ericmargay.limits.core.amountText
import com.ericmargay.limits.core.countdownText
import com.ericmargay.limits.core.deltaText
import com.ericmargay.limits.core.percentText
import com.ericmargay.limits.core.planTitle
import com.ericmargay.limits.core.relativeTime
import com.ericmargay.limits.platform.nowMillis
import com.ericmargay.limits.ui.components.AccentBadge
import com.ericmargay.limits.ui.components.AlertCard
import com.ericmargay.limits.ui.components.ArcGauge
import com.ericmargay.limits.ui.components.BrandMark
import com.ericmargay.limits.ui.components.GlassCard
import com.ericmargay.limits.ui.components.Hairline
import com.ericmargay.limits.ui.components.MicroLabel
import com.ericmargay.limits.ui.components.Pill
import com.ericmargay.limits.ui.components.PrimaryButton
import com.ericmargay.limits.ui.components.ProgressLine
import com.ericmargay.limits.ui.components.ProviderFilterRow
import com.ericmargay.limits.ui.components.ProviderGlyph
import com.ericmargay.limits.ui.components.RefreshingDot
import com.ericmargay.limits.ui.components.RoundIconButton
import com.ericmargay.limits.ui.components.SectionHeader
import com.ericmargay.limits.ui.components.StatusDot
import com.ericmargay.limits.ui.theme.Ink
import com.ericmargay.limits.ui.theme.Shapes
import com.ericmargay.limits.ui.theme.Type
import com.ericmargay.limits.ui.theme.accent
import com.ericmargay.limits.ui.theme.limitColor

@Composable
fun DashboardScreen(state: AppState, modifier: Modifier = Modifier) {
    val cards = state.cards
    val filtered = cards.filter { state.filter == null || it.provider == state.filter }
    val alerts = state.alerts()

    Column(modifier.fillMaxWidth()) {
        TopBar(state)
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 34.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            alerts.filter { it.account == null }.forEach { alert ->
                item(key = alert.id) {
                    AlertCard(alert, onReconnect = { state.screen = com.ericmargay.limits.core.Screen.SETTINGS })
                }
            }
            if (filtered.isNotEmpty()) {
                item("hero") { HeroCard(state, filtered) }
            }
            if (cards.isNotEmpty()) item("filters") {
                Column {
                    SectionHeader(
                        title = "Proveedores",
                        trailing = {
                            Text(
                                "${cards.size} ${if (cards.size == 1) "cuenta" else "cuentas"}",
                                style = Type.caption,
                                color = Ink.TextFaint,
                            )
                        },
                    )
                    Spacer(Modifier.height(10.dp))
                    ProviderFilterRow(
                        providers = ProviderID.entries,
                        selected = state.filter,
                        onSelect = state::selectFilter,
                    )
                }
            }
            if (filtered.isEmpty()) {
                item("empty") { EmptyState(state) }
            } else {
                items(filtered, key = { it.account.rawValue }) { card ->
                    ProviderCard(
                        card = card,
                        onOpenHistory = { state.openHistory(card.account) },
                    )
                }
            }
            item("footer") {
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(4.dp))
                    state.lastRefresh?.let {
                        Text(
                            "Actualizado ${relativeTime(it)}",
                            style = Type.caption,
                            color = Ink.TextFaint,
                        )
                        Spacer(Modifier.height(3.dp))
                    }
                    Text(
                        "Los tokens y el historial se quedan en este dispositivo",
                        style = Type.caption,
                        color = Ink.TextFaint.copy(alpha = 0.8f),
                    )
                }
            }
        }
    }
}

@Composable
private fun TopBar(state: AppState) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot(
            color = if (state.isRefreshing) Ink.Lemon else Ink.Mint,
            pulsing = state.isRefreshing,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            "Límites",
            style = Type.display.copy(
                letterSpacing = (-1.6).sp,
                brush = Brush.linearGradient(
                    listOf(
                        ProviderID.CLAUDE.accent(),
                        ProviderID.COPILOT.accent(),
                        ProviderID.CURSOR.accent(),
                    ),
                ),
            ),
        )
        Spacer(Modifier.weight(1f))
        if (state.isRefreshing) {
            RefreshingDot(Modifier.padding(end = 4.dp))
        } else {
            RoundIconButton(onClick = { state.refresh() }) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Actualizar", tint = Ink.TextDim, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(8.dp))
        RoundIconButton(onClick = { state.openHistory() }) {
            Icon(Icons.Rounded.History, contentDescription = "Historial", tint = Ink.TextDim, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(8.dp))
        RoundIconButton(onClick = { state.screen = com.ericmargay.limits.core.Screen.SETTINGS }) {
            Icon(Icons.Rounded.Settings, contentDescription = "Ajustes", tint = Ink.TextDim, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun HeroCard(state: AppState, cards: List<CardUi>) {
    val hero: UsageWindow? = state.heroWindow
    val accent = hero?.let { limitColor(it.clampedPercent) } ?: Ink.Mint
    val now = nowMillis()
    val highestCard = cards.filter { it.usage != null }
        .maxByOrNull { it.usage?.highest?.clampedPercent ?: 0.0 }
    val highestProvider = highestCard?.provider
    val trend = hero?.let { window ->
        highestCard?.trends?.get(window.id)
    }

    GlassCard(accent = accent, padding = PaddingValues(22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(accent),
            )
            Spacer(Modifier.width(8.dp))
            MicroLabel("Punto más alto", color = Ink.TextDim)
            Spacer(Modifier.weight(1f))
            Pill(
                text = countdownText(hero?.resetsAt, now),
                tint = accent,
                filled = true,
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    hero?.let { percentText(it.clampedPercent) } ?: "—",
                    style = Type.hero,
                    color = accent,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    hero?.label ?: "Sin lecturas",
                    style = Type.title,
                    color = Ink.Text,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    listOfNotNull(
                        highestProvider?.displayName,
                        hero?.detail,
                    ).joinToString(" · ").ifEmpty { "Conecta un proveedor para empezar" },
                    style = Type.caption,
                    color = Ink.TextDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(12.dp))
            ArcGauge(
                percent = hero?.clampedPercent ?: 0.0,
                accent = accent,
                modifier = Modifier.size(126.dp),
                strokeWidth = 7.dp,
                ticks = true,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "QUEDA",
                        style = Type.micro.copy(fontSize = 8.sp, letterSpacing = 1.1.sp),
                        color = Ink.TextFaint,
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        hero?.let { percentText(100 - it.clampedPercent) } ?: "100%",
                        style = Type.statSmall.copy(fontSize = 21.sp),
                        color = Ink.Text,
                    )
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Hairline()
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            HeroStat(
                label = "Reinicia en",
                value = countdownText(hero?.resetsAt, now),
                detail = hero?.label,
                modifier = Modifier.weight(1f),
            )
            HeroStat(
                label = "En 24 h",
                value = trend?.let { deltaText(it) } ?: "—",
                detail = "consumo",
                tint = trend?.let { limitColor(50 + it) } ?: Ink.Text,
                modifier = Modifier.weight(1f),
            )
            HeroStat(
                label = "Ventanas",
                value = cards.sumOf { it.usage?.windows?.size ?: 0 }.toString(),
                detail = "${cards.size} cuentas",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun HeroStat(
    label: String,
    value: String,
    detail: String?,
    modifier: Modifier = Modifier,
    tint: Color = Ink.Text,
) {
    Column(modifier) {
        MicroLabel(label, color = Ink.TextFaint)
        Spacer(Modifier.height(5.dp))
        Text(value, style = Type.statSmall, color = tint, maxLines = 1)
        if (detail != null) {
            Text(detail, style = Type.caption, color = Ink.TextFaint, maxLines = 1)
        }
    }
}

@Composable
private fun ProviderCard(card: CardUi, onOpenHistory: () -> Unit) {
    val accent = card.provider.accent()
    val usage = card.usage
    GlassCard(accent = accent.copy(alpha = 0.65f), padding = PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AccentBadge(accent) {
                ProviderGlyph(card.provider, accent, Modifier.size(21.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(card.title, style = Type.title, color = Ink.Text, maxLines = 1)
                Text(
                    listOfNotNull(card.usage?.nickname, card.usage?.account ?: card.label, card.provider.vendorName)
                        .distinct()
                        .joinToString(" · "),
                    style = Type.caption,
                    color = Ink.TextDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            planTitle(usage?.plan)?.let { plan ->
                Pill(plan, accent, filled = true)
            }
        }

        card.alert?.let { alert ->
            Spacer(Modifier.height(12.dp))
            AlertCard(alert, onReconnect = onOpenHistory)
        }

        if (usage != null) {
            if (usage.windows.isNotEmpty()) Spacer(Modifier.height(8.dp))
            usage.windows.forEach { window ->
                WindowRow(window = window, accent = accent, trend = card.trends[window.id])
            }
            usage.credits?.let { credits ->
                Spacer(Modifier.height(10.dp))
                CreditRow(credits)
            }
            Spacer(Modifier.height(14.dp))
            Hairline()
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Leído ${relativeTime(usage.fetchedAt)}",
                    style = Type.caption,
                    color = Ink.TextFaint,
                )
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier
                        .clip(Shapes.pill)
                        .clickable(onClick = onOpenHistory)
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Historial", style = Type.caption, color = accent)
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        } else if (card.error == null) {
            Spacer(Modifier.height(14.dp))
            Text("Obteniendo datos…", style = Type.caption, color = Ink.TextDim)
        }

        if (card.alert == null && card.error != null && usage != null) {
            Spacer(Modifier.height(8.dp))
            Text(card.error, style = Type.caption, color = Ink.Amber)
        }
    }
}

@Composable
private fun WindowRow(window: UsageWindow, accent: Color, trend: Double?) {
    val color = limitColor(window.clampedPercent)
    val progress by animateFloatAsState(window.fraction.toFloat(), tween(900), label = "windowProgress")
    Column(Modifier.padding(top = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ArcGauge(
                percent = window.clampedPercent,
                accent = color,
                modifier = Modifier.size(46.dp),
                strokeWidth = 4.5.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(window.label, style = Type.section, color = Ink.Text, maxLines = 1)
                    window.detail?.let {
                        Spacer(Modifier.width(6.dp))
                        Text(it, style = Type.caption, color = Ink.TextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    "Se reinicia ${countdownText(window.resetsAt)}",
                    style = Type.caption,
                    color = Ink.TextDim,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    percentText(window.clampedPercent),
                    style = Type.cardValue,
                    color = color,
                    maxLines = 1,
                )
                if (trend != null && trend >= 0.5) {
                    Text(
                        "▲ ${deltaText(trend)}",
                        style = Type.mono.copy(fontSize = 10.sp),
                        color = accent.copy(alpha = 0.9f),
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        ProgressLine(progress, color, Modifier.fillMaxWidth().height(3.dp))
    }
}

@Composable
private fun CreditRow(credits: CreditInfo) {
    val percent = credits.percentValue
    val spent = credits.used
    val total = credits.limit
    val detail = if (spent != null && total != null) {
        "${amountText(spent, credits.currency)} de ${amountText(total, credits.currency)}"
    } else {
        percentText(percent)
    }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MicroLabel("Uso extra", color = Ink.TextDim)
            Spacer(Modifier.weight(1f))
            Text(detail, style = Type.mono, color = limitColor(percent))
        }
        Spacer(Modifier.height(6.dp))
        ProgressLine((percent / 100).toFloat(), limitColor(percent), Modifier.fillMaxWidth().height(3.dp))
    }
}

@Composable
private fun EmptyState(state: AppState) {
    GlassCard(accent = Ink.Mint.copy(alpha = 0.5f), padding = PaddingValues(24.dp)) {
        Box(
            Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(Ink.Mint.copy(alpha = 0.28f), Ink.Sky.copy(alpha = 0.14f)),
                    ),
                )
                .border(1.dp, Ink.Mint.copy(alpha = 0.3f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            BrandMark(Modifier.size(30.dp), tint = Ink.Mint)
        }
        Spacer(Modifier.height(18.dp))
        Text("Tu panel está vacío", style = Type.display.copy(fontSize = 26.sp, lineHeight = 30.sp), color = Ink.Text)
        Spacer(Modifier.height(6.dp))
        Text(
            "Conecta Claude, Codex, Cursor, Copilot o Grok para ver de un vistazo cuánto te queda de cada límite.",
            style = Type.body,
            color = Ink.TextDim,
        )
        Spacer(Modifier.height(18.dp))
        PrimaryButton(
            text = "Conectar un proveedor",
            modifier = Modifier.fillMaxWidth(),
            onClick = { state.screen = com.ericmargay.limits.core.Screen.SETTINGS },
        )
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(Shapes.control)
                .border(1.dp, Ink.Hairline, Shapes.control)
                .clickable { state.toggleDemo(true) }
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Ink.TextDim, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(7.dp))
            Text("Explorar con datos de ejemplo", style = Type.caption, color = Ink.TextDim)
        }
    }
}
