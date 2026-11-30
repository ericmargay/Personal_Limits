package com.ericmargay.limits.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ericmargay.limits.core.ProviderAlert
import com.ericmargay.limits.core.ProviderID
import com.ericmargay.limits.ui.theme.Ink
import com.ericmargay.limits.ui.theme.Shapes
import com.ericmargay.limits.ui.theme.Type
import com.ericmargay.limits.ui.theme.accent

/** Control segmentado con píldora que se desliza en color. */
@Composable
fun <T> SegmentedControl(
    options: List<T>,
    selected: T,
    modifier: Modifier = Modifier,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Row(
        modifier = modifier
            .clip(Shapes.pill)
            .background(Color.White.copy(alpha = 0.035f))
            .border(1.dp, Ink.Hairline.copy(alpha = 0.8f), Shapes.pill)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { option ->
            val active = option == selected
            val background by animateColorAsState(
                if (active) Ink.SurfaceTop else Color.Transparent,
                tween(220),
                label = "segment",
            )
            val textColor by animateColorAsState(
                if (active) Ink.Text else Ink.TextFaint,
                tween(220),
                label = "segmentText",
            )
            Box(
                modifier = Modifier
                    .clip(Shapes.pill)
                    .background(background)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onSelect(option) }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text(label(option), style = Type.caption, color = textColor, maxLines = 1)
            }
        }
    }
}

/** Fila de filtros por proveedor, con desplazamiento horizontal. */
@Composable
fun ProviderFilterRow(
    providers: List<ProviderID>,
    selected: ProviderID?,
    modifier: Modifier = Modifier,
    onSelect: (ProviderID?) -> Unit,
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip("Todos", selected == null, Ink.Text) { onSelect(null) }
        providers.forEach { provider ->
            FilterChip(
                text = provider.displayName,
                active = selected == provider,
                tint = provider.accent(),
            ) { onSelect(provider) }
        }
    }
}

@Composable
fun FilterChip(
    text: String,
    active: Boolean,
    tint: Color,
    onClick: () -> Unit,
) {
    val background by animateColorAsState(
        if (active) tint.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.03f),
        tween(200),
        label = "chipBg",
    )
    val border by animateColorAsState(
        if (active) tint.copy(alpha = 0.5f) else Ink.Hairline,
        tween(200),
        label = "chipBorder",
    )
    Row(
        modifier = Modifier
            .clip(Shapes.pill)
            .background(background)
            .border(1.dp, border, Shapes.pill)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text,
            style = Type.caption,
            color = if (active) Ink.Text else Ink.TextDim,
            maxLines = 1,
        )
        if (active) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

/** Aviso de sesión caducada o datos de baja confianza. */
@Composable
fun AlertCard(
    alert: ProviderAlert,
    modifier: Modifier = Modifier,
    onReconnect: (() -> Unit)? = null,
) {
    val tint = when (alert.kind) {
        ProviderAlert.Kind.REAUTH -> Ink.Amber
        ProviderAlert.Kind.BLOCKED -> Ink.Coral
        ProviderAlert.Kind.DEGRADED, ProviderAlert.Kind.ERROR -> Ink.Lemon
        ProviderAlert.Kind.INFO -> Ink.Sky
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(Shapes.control)
            .background(tint.copy(alpha = 0.08f))
            .border(1.dp, tint.copy(alpha = 0.22f), Shapes.control)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(tint),
            )
            Spacer(Modifier.width(8.dp))
            Text(alert.title, style = Type.section, color = Ink.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(4.dp))
        Text(alert.message, style = Type.caption, color = Ink.TextDim)
        if (onReconnect != null && alert.needsSignIn) {
            Spacer(Modifier.height(10.dp))
            GhostButton("Volver a conectar", tint = tint, onClick = onReconnect)
        }
    }
}

@Composable
fun RoundIconButton(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.045f))
            .border(1.dp, Ink.Hairline.copy(alpha = 0.8f), CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/** Punto de estado con latido suave cuando hay actividad. */
@Composable
fun StatusDot(color: Color, pulsing: Boolean, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "pulseAlpha",
    )
    Box(contentAlignment = Alignment.Center, modifier = modifier.size(12.dp)) {
        Box(
            Modifier
                .size(12.dp)
                .alpha(if (pulsing) pulse * 0.5f else 0f)
                .clip(CircleShape)
                .background(color),
        )
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color),
        )
    }
}

@Composable
fun RefreshingDot(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "spin")
    val alpha by transition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "spinAlpha",
    )
    Icon(
        Icons.Rounded.Refresh,
        contentDescription = null,
        tint = Ink.TextDim.copy(alpha = alpha),
        modifier = modifier.size(19.dp),
    )
}
