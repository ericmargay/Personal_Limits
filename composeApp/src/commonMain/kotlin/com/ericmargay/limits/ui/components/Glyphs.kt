package com.ericmargay.limits.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.ericmargay.limits.core.ProviderID
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Glifos propios por proveedor, dibujados a mano para no usar logotipos ajenos:
 * una chispa, un terminal, un cursor, una rama y un átomo.
 */
@Composable
fun ProviderGlyph(
    provider: ProviderID,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.fillMaxSize()) {
        val size = minOf(this.size.width, this.size.height)
        val stroke = size * 0.085f
        when (provider) {
            ProviderID.CLAUDE -> drawSparkle(tint, stroke)
            ProviderID.CODEX -> drawTerminal(tint, stroke)
            ProviderID.CURSOR -> drawCursor(tint, stroke)
            ProviderID.COPILOT -> drawChevrons(tint, stroke)
            ProviderID.GROK -> drawAtom(tint, stroke)
        }
    }
}

private fun DrawScope.drawSparkle(tint: Color, stroke: Float) {
    val center = Offset(size.width / 2f, size.height / 2f)
    val outer = size.minDimension * 0.40f
    val waist = outer * 0.24f
    val path = Path()
    for (index in 0 until 8) {
        val angle = (PI / 4.0) * index - PI / 2.0
        val radius = if (index % 2 == 0) outer else waist
        val point = Offset(
            center.x + (cos(angle) * radius).toFloat(),
            center.y + (sin(angle) * radius).toFloat(),
        )
        if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
    }
    path.close()
    drawPath(path, tint)
}

private fun DrawScope.drawTerminal(tint: Color, stroke: Float) {
    val left = size.width * 0.28f
    val top = size.height * 0.32f
    val mid = size.height * 0.50f
    val right = size.width * 0.72f
    val bottom = size.height * 0.68f
    drawLine(tint, Offset(left, top), Offset((left + right) / 2f, mid), stroke, StrokeCap.Round)
    drawLine(tint, Offset((left + right) / 2f, mid), Offset(left, bottom), stroke, StrokeCap.Round)
    drawLine(tint, Offset(right * 1.02f - stroke, bottom), Offset(right * 0.98f, bottom), stroke * 1.7f, StrokeCap.Round)
}

private fun DrawScope.drawCursor(tint: Color, stroke: Float) {
    val center = Offset(size.width / 2f, size.height / 2f)
    val path = Path().apply {
        moveTo(center.x - size.width * 0.16f, size.height * 0.24f)
        lineTo(size.width * 0.74f, size.height * 0.52f)
        lineTo(center.x + size.width * 0.02f, size.height * 0.56f)
        lineTo(center.x - size.width * 0.02f, size.height * 0.78f)
        close()
    }
    drawPath(path, tint)
    drawLine(
        tint,
        Offset(size.width * 0.36f, size.height * 0.60f),
        Offset(size.width * 0.63f, size.height * 0.82f),
        stroke,
        StrokeCap.Round,
    )
}

private fun DrawScope.drawChevrons(tint: Color, stroke: Float) {
    drawLine(
        tint,
        Offset(size.width * 0.40f, size.height * 0.30f),
        Offset(size.width * 0.24f, size.height * 0.50f),
        stroke,
        StrokeCap.Round,
    )
    drawLine(
        tint,
        Offset(size.width * 0.24f, size.height * 0.50f),
        Offset(size.width * 0.40f, size.height * 0.70f),
        stroke,
        StrokeCap.Round,
    )
    drawLine(
        tint,
        Offset(size.width * 0.60f, size.height * 0.30f),
        Offset(size.width * 0.76f, size.height * 0.50f),
        stroke,
        StrokeCap.Round,
    )
    drawLine(
        tint,
        Offset(size.width * 0.76f, size.height * 0.50f),
        Offset(size.width * 0.60f, size.height * 0.70f),
        stroke,
        StrokeCap.Round,
    )
}

private fun DrawScope.drawAtom(tint: Color, stroke: Float) {
    val center = Offset(size.width / 2f, size.height / 2f)
    val radius = size.minDimension * 0.14f
    drawCircle(tint, radius, center)
    val ovalSize = Size(size.width * 0.78f, size.height * 0.34f)
    rotate(35f, center) {
        drawOval(
            tint,
            topLeft = Offset(center.x - ovalSize.width / 2, center.y - ovalSize.height / 2),
            size = ovalSize,
            style = Stroke(stroke * 0.8f),
        )
    }
    rotate(-35f, center) {
        drawOval(
            tint.copy(alpha = 0.75f),
            topLeft = Offset(center.x - ovalSize.width / 2, center.y - ovalSize.height / 2),
            size = ovalSize,
            style = Stroke(stroke * 0.8f),
        )
    }
}

/** Marca de la app: tres arcos concéntricos, como un dial. */
@Composable
fun BrandMark(modifier: Modifier = Modifier, tint: Color = Color.White) {
    Canvas(modifier) {
        val stroke = size.minDimension * 0.11f
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension * 0.34f
        drawArc(
            color = tint,
            startAngle = 140f,
            sweepAngle = 260f,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2, radius * 2),
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
        drawArc(
            color = tint.copy(alpha = 0.45f),
            startAngle = 150f,
            sweepAngle = 240f,
            useCenter = false,
            topLeft = Offset(center.x - radius * 0.62f, center.y - radius * 0.62f),
            size = Size(radius * 1.24f, radius * 1.24f),
            style = Stroke(stroke * 0.7f, cap = StrokeCap.Round),
        )
        drawCircle(tint, stroke * 0.8f, center)
    }
}
