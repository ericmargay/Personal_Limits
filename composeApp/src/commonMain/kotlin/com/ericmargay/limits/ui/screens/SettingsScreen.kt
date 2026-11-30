package com.ericmargay.limits.ui.screens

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ericmargay.limits.core.AccountKey
import com.ericmargay.limits.core.AppState
import com.ericmargay.limits.core.ProviderID
import com.ericmargay.limits.core.Screen
import com.ericmargay.limits.core.formatNumber
import com.ericmargay.limits.core.planTitle
import com.ericmargay.limits.core.relativeTime
import com.ericmargay.limits.ui.components.AccentBadge
import com.ericmargay.limits.ui.components.GlassCard
import com.ericmargay.limits.ui.components.Hairline
import com.ericmargay.limits.ui.components.MicroLabel
import com.ericmargay.limits.ui.components.Pill
import com.ericmargay.limits.ui.components.ProviderGlyph
import com.ericmargay.limits.ui.components.RoundIconButton
import com.ericmargay.limits.ui.components.SegmentedControl
import com.ericmargay.limits.ui.theme.Ink
import com.ericmargay.limits.ui.theme.Shapes
import com.ericmargay.limits.ui.theme.Type
import com.ericmargay.limits.ui.theme.accent

@Composable
fun SettingsScreen(state: AppState, modifier: Modifier = Modifier) {
    var connecting by remember { mutableStateOf<ProviderID?>(null) }
    var editing by remember { mutableStateOf<AccountKey?>(null) }
    val cards = state.cards
    val uriHandler = LocalUriHandler.current

    Box(modifier.fillMaxWidth()) {
        Column(modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 20.dp, top = 12.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundIconButton(onClick = { state.screen = Screen.DASHBOARD }) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Volver",
                        tint = Ink.TextDim,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Ajustes", style = Type.title, color = Ink.Text)
                    MicroLabel("Cuentas, datos y privacidad", color = Ink.TextFaint)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 34.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                SectionLabel("Cuentas")
                GlassCard(padding = PaddingValues(6.dp)) {
                    if (cards.isEmpty()) {
                        Column(Modifier.padding(14.dp)) {
                            Text("Sin cuentas conectadas", style = Type.section, color = Ink.Text)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Añade un proveedor abajo o explora la app con datos de ejemplo.",
                                style = Type.caption,
                                color = Ink.TextDim,
                            )
                        }
                    } else {
                        cards.forEachIndexed { index, card ->
                            AccountRow(
                                state = state,
                                account = card.account,
                                onClick = { editing = card.account },
                            )
                            if (index != cards.lastIndex) {
                                Box(Modifier.padding(horizontal = 14.dp)) { Hairline(alpha = 0.5f) }
                            }
                        }
                    }
                }

                SectionLabel("Añadir cuenta")
                GlassCard(padding = PaddingValues(6.dp)) {
                    ProviderID.entries.forEachIndexed { index, provider ->
                        val connected = state.accountsOf(provider).size
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(Shapes.control)
                                .clickable { connecting = provider }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AccentBadge(provider.accent(), size = 34.dp) {
                                ProviderGlyph(provider, provider.accent(), Modifier.size(17.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(provider.displayName, style = Type.section, color = Ink.Text)
                                Text(
                                    if (connected == 0) provider.vendorName
                                    else "$connected ${if (connected == 1) "cuenta" else "cuentas"} · ${provider.vendorName}",
                                    style = Type.caption,
                                    color = Ink.TextFaint,
                                )
                            }
                            Icon(
                                Icons.Rounded.Add,
                                contentDescription = "Añadir ${provider.displayName}",
                                tint = provider.accent(),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        if (index != ProviderID.entries.lastIndex) {
                            Box(Modifier.padding(horizontal = 14.dp)) { Hairline(alpha = 0.4f) }
                        }
                    }
                }

                SectionLabel("Datos")
                GlassCard(padding = PaddingValues(16.dp)) {
                    ToggleRow(
                        title = "Datos de ejemplo",
                        detail = "Un panel de muestra para explorar el diseño sin conectar nada.",
                        checked = state.demoMode,
                        onCheckedChange = state::toggleDemo,
                    )
                    Spacer(Modifier.height(12.dp))
                    Hairline(alpha = 0.5f)
                    Spacer(Modifier.height(12.dp))
                    ToggleRow(
                        title = "Guardar historial",
                        detail = "Cada lectura se guarda solo en este dispositivo.",
                        checked = state.settings.historyEnabled,
                        onCheckedChange = state::toggleHistory,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            MicroLabel("Conservar", color = Ink.TextDim)
                            Spacer(Modifier.height(5.dp))
                            Text(
                                state.historySize.let { "${formatNumber(it / 1024.0)} kB en disco" },
                                style = Type.caption,
                                color = Ink.TextFaint,
                            )
                        }
                        SegmentedControl(
                            options = listOf(30, 90, 365),
                            selected = state.settings.retentionDays,
                            label = { "$it d" },
                            onSelect = state::setRetention,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Borrar historial",
                        style = Type.caption,
                        color = Ink.Coral,
                        modifier = Modifier
                            .clip(Shapes.control)
                            .clickable { state.clearHistory() }
                            .padding(vertical = 6.dp, horizontal = 2.dp),
                    )
                }

                SectionLabel("Acerca de")
                GlassCard(padding = PaddingValues(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Límites", style = Type.title, color = Ink.Text)
                        Spacer(Modifier.weight(1f))
                        Pill("1.0 · KMP", Ink.Sky, filled = true)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Claude, Codex, Cursor, Copilot y Grok en una sola vista. Usa endpoints no documentados: el acceso puede cambiar sin aviso.",
                        style = Type.caption,
                        color = Ink.TextDim,
                    )
                    Spacer(Modifier.height(12.dp))
                    Hairline(alpha = 0.5f)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(
                            "Sitio web",
                            style = Type.caption,
                            color = Ink.Sky,
                            modifier = Modifier.clickable {
                                uriHandler.openUri("https://ericmargay.github.io/Personal_Limits/")
                            },
                        )
                        Text(
                            "Privacidad",
                            style = Type.caption,
                            color = Ink.Sky,
                            modifier = Modifier.clickable {
                                uriHandler.openUri("https://ericmargay.github.io/Personal_Limits/privacy.html")
                            },
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Los tokens se guardan en el almacén local de la app y solo salen del dispositivo hacia la API del proveedor. Los que traen refresh_token se renuevan solos al caducar.",
                        style = Type.caption,
                        color = Ink.TextFaint,
                    )
                }
            }
        }

        connecting?.let { provider ->
            ConnectSheet(
                provider = provider,
                state = state,
                onDismiss = { connecting = null },
            )
        }

        editing?.let { account ->
            AccountEditorSheet(
                state = state,
                account = account,
                onDismiss = { editing = null },
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    MicroLabel(text, color = Ink.TextFaint, modifier = Modifier.padding(top = 4.dp, start = 2.dp))
}

@Composable
private fun AccountRow(state: AppState, account: AccountKey, onClick: () -> Unit) {
    val connection = state.connections[account]
    val usage = state.usages[account]
    Row(
        Modifier
            .fillMaxWidth()
            .clip(Shapes.control)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccentBadge(account.provider.accent(), size = 34.dp) {
            ProviderGlyph(account.provider, account.provider.accent(), Modifier.size(17.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(state.titleFor(account), style = Type.section, color = Ink.Text, maxLines = 1)
            Text(
                listOfNotNull(
                    connection?.label ?: usage?.account,
                    planTitle(usage?.plan),
                ).joinToString(" · ").ifEmpty { account.provider.vendorName },
                style = Type.caption,
                color = Ink.TextFaint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        usage?.let {
            Text(
                "${it.highest?.let { w -> "${formatNumber(w.clampedPercent)}%" } ?: ""}",
                style = Type.mono,
                color = Ink.TextDim,
            )
        }
        Spacer(Modifier.width(6.dp))
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = Ink.TextFaint,
            modifier = Modifier.size(17.dp),
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    detail: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.section, color = Ink.Text)
            Spacer(Modifier.height(2.dp))
            Text(detail, style = Type.caption, color = Ink.TextFaint)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Ink.Canvas,
                checkedTrackColor = Ink.Mint,
                uncheckedThumbColor = Ink.TextFaint,
                uncheckedTrackColor = Ink.Track,
                uncheckedBorderColor = Ink.Hairline,
            ),
        )
    }
}
