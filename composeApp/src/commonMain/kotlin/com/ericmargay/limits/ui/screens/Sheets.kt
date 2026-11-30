package com.ericmargay.limits.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ericmargay.limits.core.AccountKey
import com.ericmargay.limits.core.AppState
import com.ericmargay.limits.core.CopilotAuth
import com.ericmargay.limits.core.ProviderID
import com.ericmargay.limits.ui.components.AccentBadge
import com.ericmargay.limits.ui.components.GhostButton
import com.ericmargay.limits.ui.components.Hairline
import com.ericmargay.limits.ui.components.MicroLabel
import com.ericmargay.limits.ui.components.PrimaryButton
import com.ericmargay.limits.ui.components.ProviderGlyph
import com.ericmargay.limits.ui.theme.Ink
import com.ericmargay.limits.ui.theme.Shapes
import com.ericmargay.limits.ui.theme.Type
import com.ericmargay.limits.ui.theme.accent
import kotlinx.coroutines.launch

/** Contenedor de hoja inferior, sin dependencias de plataforma. */
@Composable
private fun SheetScaffold(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val offset by animateDpAsState(if (shown) 0.dp else 420.dp, tween(280), label = "sheetSlide")

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.62f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .offset { IntOffset(0, offset.roundToPx()) }
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .clip(Shapes.sheet)
                .background(Brush.verticalGradient(listOf(Ink.SurfaceTop, Ink.Surface)))
                .border(1.dp, Ink.Hairline, Shapes.sheet)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(20.dp),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(Shapes.pill)
                    .background(Ink.Hairline),
            )
            Spacer(Modifier.height(18.dp))
            content()
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
fun ConnectSheet(provider: ProviderID, state: AppState, onDismiss: () -> Unit) {
    val accent = provider.accent()
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var deviceCode by remember { mutableStateOf<CopilotAuth.DeviceCode?>(null) }
    var status by remember { mutableStateOf<String?>(null) }

    fun submit() {
        if (text.isBlank() || busy) return
        busy = true
        error = null
        scope.launch {
            error = state.connectWithText(provider, text)
            busy = false
            if (error == null) onDismiss()
        }
    }

    SheetScaffold(onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AccentBadge(accent, size = 44.dp) {
                ProviderGlyph(provider, accent, Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Conectar ${provider.displayName}", style = Type.title, color = Ink.Text)
                Text(provider.vendorName, style = Type.caption, color = Ink.TextFaint)
            }
            Box(
                Modifier
                    .size(30.dp)
                    .clip(Shapes.pill)
                    .background(Color.White.copy(alpha = 0.05f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Cerrar", tint = Ink.TextDim, modifier = Modifier.size(16.dp))
            }
        }

        Spacer(Modifier.height(16.dp))
        Hairline()
        Spacer(Modifier.height(16.dp))

        if (provider == ProviderID.COPILOT) {
            val code = deviceCode
            if (code == null) {
                Text(
                    "Inicia sesión con el flujo de dispositivo de GitHub: generamos un código, lo pegas en github.com/login/device y la conexión se completa sola.",
                    style = Type.body,
                    color = Ink.TextDim,
                )
                Spacer(Modifier.height(16.dp))
                PrimaryButton(
                    text = if (busy) "Generando código…" else "Generar código de GitHub",
                    modifier = Modifier.fillMaxWidth(),
                    accent = accent,
                    enabled = !busy,
                ) {
                    busy = true
                    error = null
                    scope.launch {
                        val result = runCatching { CopilotAuth.requestDeviceCode(state.httpClient) }
                        busy = false
                        result.fold(
                            onSuccess = { deviceCode = it },
                            onFailure = { error = it.message ?: "No se pudo generar el código." },
                        )
                    }
                }
            } else {
                MicroLabel("Tu código", color = Ink.TextFaint)
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(Shapes.control)
                        .background(Ink.Canvas)
                        .border(1.dp, accent.copy(alpha = 0.4f), Shapes.control)
                        .padding(vertical = 18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        code.userCode,
                        style = Type.display.copy(letterSpacing = 6.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                        color = accent,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    status ?: "Esperando a que lo introduzcas en GitHub…",
                    style = Type.caption,
                    color = Ink.TextDim,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton("Abrir GitHub") { uriHandler.openUri(code.verificationUri) }
                }
                LaunchedEffect(code.deviceCode) {
                    status = "Esperando aprobación en GitHub…"
                    val result = runCatching { CopilotAuth.pollForToken(state.httpClient, code) }
                    result.fold(
                        onSuccess = { credential ->
                            status = "Conectando cuenta…"
                            error = state.connect(provider, credential)
                            if (error == null) onDismiss()
                        },
                        onFailure = { failure ->
                            error = failure.message ?: "El código caducó. Vuelve a intentarlo."
                            deviceCode = null
                        },
                    )
                }
            }
        } else {
            Text(
                credentialHelp(provider),
                style = Type.body,
                color = Ink.TextDim,
            )
            Spacer(Modifier.height(14.dp))
            TokenField(
                value = text,
                onValueChange = { text = it },
                accent = accent,
                placeholder = "Pega aquí el token o el JSON de credenciales",
            )
            Spacer(Modifier.height(14.dp))
            PrimaryButton(
                text = if (busy) "Comprobando…" else "Conectar",
                modifier = Modifier.fillMaxWidth(),
                accent = accent,
                enabled = text.isNotBlank() && !busy,
            ) { submit() }
        }

        error?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, style = Type.caption, color = Ink.Coral)
        }

        Spacer(Modifier.height(14.dp))
        Text(
            "Los tokens se guardan en el almacén local de la app y solo se envían al proveedor correspondiente. Si la credencial trae un refresh_token, la app la renueva sola al caducar (el refresh token rota y puede invalidar la copia de tu ordenador).",
            style = Type.caption,
            color = Ink.TextFaint,
        )
    }
}

private fun credentialHelp(provider: ProviderID): String = when (provider) {
    ProviderID.CLAUDE ->
        "Inicia sesión en Claude Code en tu ordenador y pega el contenido de ~/.claude/.credentials.json. La app lee el uso y renueva el token con su refresh_token cuando caduca (unas 8 h)."
    ProviderID.CODEX ->
        "Pega el contenido de ~/.codex/auth.json de tu ordenador. Incluye el token y el id de cuenta que necesita la API de uso."
    ProviderID.CURSOR ->
        "Pega tu token de sesión de Cursor. La app lo usa solo para leer el consumo del ciclo actual y el gasto bajo demanda."
    ProviderID.GROK ->
        "Pega el token de acceso de xAI (grok-cli). Se usa únicamente para consultar los créditos del periodo y se renueva si la credencial incluye refresh_token."
    ProviderID.COPILOT -> ""
}

@Composable
private fun TokenField(
    value: String,
    onValueChange: (String) -> Unit,
    accent: Color,
    placeholder: String,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        textStyle = Type.mono.copy(color = Ink.Text),
        cursorBrush = SolidColor(accent),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 84.dp, max = 150.dp)
            .clip(Shapes.control)
            .background(Ink.Canvas)
            .border(1.dp, Ink.Hairline, Shapes.control)
            .padding(12.dp),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) {
                    Text(placeholder, style = Type.caption, color = Ink.TextFaint)
                }
                inner()
            }
        },
    )
}

@Composable
fun AccountEditorSheet(state: AppState, account: AccountKey, onDismiss: () -> Unit) {
    val accent = account.provider.accent()
    val connection = state.connections[account]
    var name by remember { mutableStateOf(connection?.nickname ?: "") }
    var confirmDelete by remember { mutableStateOf(false) }

    SheetScaffold(onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AccentBadge(accent, size = 44.dp) {
                ProviderGlyph(account.provider, accent, Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(state.titleFor(account), style = Type.title, color = Ink.Text)
                Text(
                    connection?.label ?: account.rawValue,
                    style = Type.caption,
                    color = Ink.TextFaint,
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        MicroLabel("Apodo (opcional)", color = Ink.TextDim)
        Spacer(Modifier.height(8.dp))
        BasicTextField(
            value = name,
            onValueChange = { name = it },
            singleLine = true,
            textStyle = Type.body.copy(color = Ink.Text),
            cursorBrush = SolidColor(accent),
            modifier = Modifier
                .fillMaxWidth()
                .clip(Shapes.control)
                .background(Ink.Canvas)
                .border(1.dp, Ink.Hairline, Shapes.control)
                .padding(horizontal = 12.dp, vertical = 13.dp),
            decorationBox = { inner ->
                Box {
                    if (name.isEmpty()) {
                        Text("Trabajo, Personal…", style = Type.body, color = Ink.TextFaint)
                    }
                    inner()
                }
            },
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Se usa para distinguir varias cuentas del mismo proveedor.",
            style = Type.caption,
            color = Ink.TextFaint,
        )
        Spacer(Modifier.height(18.dp))
        PrimaryButton("Guardar apodo", Modifier.fillMaxWidth(), accent = accent) {
            state.rename(account, name.takeIf { it.isNotBlank() })
            onDismiss()
        }
        Spacer(Modifier.height(10.dp))
        if (confirmDelete) {
            Text(
                "¿Desconectar ${state.titleFor(account)}? El historial se conserva.",
                style = Type.caption,
                color = Ink.TextDim,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton("Cancelar", tint = Ink.TextDim) { confirmDelete = false }
                GhostButton("Sí, desconectar", tint = Ink.Coral) {
                    state.disconnect(account)
                    onDismiss()
                }
            }
        } else {
            GhostButton("Desconectar cuenta", tint = Ink.Coral, modifier = Modifier.fillMaxWidth()) {
                confirmDelete = true
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}
