package com.ericmargay.limits.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ericmargay.limits.ui.theme.Ink
import com.ericmargay.limits.ui.theme.Shapes
import com.ericmargay.limits.ui.theme.Type

/**
 * Superficie de cristal: degradado vertical, filete de un píxel que se ilumina
 * arriba y sombra amplia. Es la base de tarjetas y hojas.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    accent: Color? = null,
    padding: PaddingValues = PaddingValues(18.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 0.985f else 1f,
        animationSpec = tween(140),
        label = "cardScale",
    )
    val shape = Shapes.card
    val border = Brush.verticalGradient(
        listOf(
            (accent ?: Color.White).copy(alpha = if (accent != null) 0.34f else 0.16f),
            Ink.Hairline.copy(alpha = 0.9f),
            Ink.Hairline.copy(alpha = 0.55f),
        ),
    )
    Box(
        modifier = modifier
            .scale(scale)
            .shadow(22.dp, shape, clip = false, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Ink.SurfaceHigh, Ink.Surface)))
            .then(
                if (onClick != null) {
                    Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .border(1.dp, border, shape),
    ) {
        if (accent != null) {
            Box(
                Modifier
                    .padding(horizontal = 26.dp)
                    .height(1.dp)
                    .width(66.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(accent.copy(alpha = 0.0f), accent, accent.copy(alpha = 0.0f)),
                        ),
                    ),
            )
        }
        Column(Modifier.padding(padding), content = content)
    }
}

private fun Modifier.clickableSurface(
    interaction: MutableInteractionSource,
    onClick: () -> Unit,
): Modifier = clickable(interactionSource = interaction, indication = null, onClick = onClick)

/** Etiqueta micro en mayúsculas: la firma tipográfica de la app. */
@Composable
fun MicroLabel(text: String, color: Color = Ink.TextFaint, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = Type.micro,
        color = color,
        modifier = modifier,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun Pill(
    text: String,
    tint: Color,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
) {
    Box(
        modifier = modifier
            .clip(Shapes.pill)
            .background(if (filled) tint.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.04f))
            .border(
                BorderStroke(1.dp, if (filled) tint.copy(alpha = 0.35f) else Ink.Hairline),
                Shapes.pill,
            )
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(text, style = Type.caption, color = if (filled) tint else Ink.TextDim, maxLines = 1)
    }
}

@Composable
fun Hairline(modifier: Modifier = Modifier, alpha: Float = 0.7f) {
    Box(
        modifier
            .height(1.dp)
            .background(Ink.Hairline.copy(alpha = alpha)),
    )
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        MicroLabel(title)
        Spacer(Modifier.weight(1f))
        trailing?.invoke(this)
    }
}

@Composable
fun PrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    accent: Color = Ink.Mint,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, tween(120), label = "btn")
    Box(
        modifier = modifier
            .scale(scale)
            .clip(Shapes.control)
            .background(
                if (enabled) {
                    Brush.horizontalGradient(listOf(accent, accent.copy(alpha = 0.78f)))
                } else {
                    Brush.horizontalGradient(listOf(Ink.Track, Ink.Track))
                },
            )
            .clickableSurface(interaction) { if (enabled) onClick() }
            .padding(vertical = 14.dp, horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = Type.section,
            color = if (enabled) Color(0xFF06120D) else Ink.TextFaint,
        )
    }
}

@Composable
fun GhostButton(
    text: String,
    modifier: Modifier = Modifier,
    tint: Color = Ink.TextDim,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .clip(Shapes.control)
            .border(1.dp, Ink.Hairline, Shapes.control)
            .clickableSurface(interaction, onClick)
            .padding(vertical = 11.dp, horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Type.caption, color = tint)
    }
}

/** Icono con el acento del proveedor: cabecera de cada tarjeta. */
@Composable
fun AccentBadge(
    accent: Color,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(Shapes.glyph)
            .background(
                Brush.linearGradient(
                    listOf(accent.copy(alpha = 0.24f), accent.copy(alpha = 0.08f)),
                ),
            )
            .border(1.dp, accent.copy(alpha = 0.28f), Shapes.glyph),
        contentAlignment = Alignment.Center,
        content = content,
    )
}
