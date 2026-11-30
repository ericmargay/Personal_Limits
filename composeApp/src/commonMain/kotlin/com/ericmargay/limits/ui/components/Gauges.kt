package com.ericmargay.limits.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ericmargay.limits.ui.theme.Ink
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val START_ANGLE = 138f
private const val SWEEP = 264f

/**
 * Medidor de arco: pista oscura, trazo con degradado del acento, halo suave y
 * marcas de instrumento alrededor. El arco se anima al aparecer.
 */
@Composable
fun ArcGauge(
    percent: Double,
    accent: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 7.dp,
    ticks: Boolean = false,
    track: Color = Ink.Track,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val animated by animateFloatAsState(
        targetValue = percent.coerceIn(0.0, 100.0).toFloat(),
        animationSpec = tween(1100, easing = CubicBezierEasing(0.16f, 0.9f, 0.2f, 1f)),
        label = "gaugeSweep",
    )
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = strokeWidth.toPx()
            val inset = stroke / 2f + size.minDimension * 0.04f
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)

            if (ticks) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val outer = size.minDimension / 2f - inset * 0.15f
                var angle = START_ANGLE
                while (angle <= START_ANGLE + SWEEP) {
                    val active = (angle - START_ANGLE) / SWEEP * 100f <= animated
                    val radians = angle * PI / 180.0
                    val inner = outer - size.minDimension * 0.055f
                    drawLine(
                        color = if (active) accent.copy(alpha = 0.55f) else Ink.Hairline.copy(alpha = 0.85f),
                        start = Offset(
                            center.x + (cos(radians) * inner).toFloat(),
                            center.y + (sin(radians) * inner).toFloat(),
                        ),
                        end = Offset(
                            center.x + (cos(radians) * outer).toFloat(),
                            center.y + (sin(radians) * outer).toFloat(),
                        ),
                        strokeWidth = 1.5f,
                        cap = StrokeCap.Round,
                    )
                    angle += 9f
                }
            }

            drawArc(
                color = track,
                startAngle = START_ANGLE,
                sweepAngle = SWEEP,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
            if (animated > 0.2f) {
                drawArc(
                    color = accent.copy(alpha = 0.16f),
                    startAngle = START_ANGLE,
                    sweepAngle = SWEEP * (animated / 100f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(stroke * 2.8f, cap = StrokeCap.Round),
                )
                drawArc(
                    brush = Brush.linearGradient(
                        listOf(accent.copy(alpha = 0.62f), accent),
                        start = Offset(topLeft.x, topLeft.y + arcSize.height),
                        end = Offset(topLeft.x + arcSize.width, topLeft.y),
                    ),
                    startAngle = START_ANGLE,
                    sweepAngle = SWEEP * (animated / 100f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
        }
        content()
    }
}

/** Barra de progreso fina con degradado, para filas de ventana. */
@Composable
fun ProgressLine(
    fraction: Float,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            val height = size.height
            val radius = height / 2f
            drawRoundRect(
                color = Ink.Track,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
            )
            val width = (size.width * fraction.coerceIn(0f, 1f)).coerceAtLeast(if (fraction > 0f) height else 0f)
            if (width > 0f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        listOf(accent.copy(alpha = 0.75f), accent),
                        0f,
                        (width / size.width).coerceIn(0.05f, 1f),
                    ),
                    size = Size(width, height),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
                )
            }
        }
    }
}
