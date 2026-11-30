package com.ericmargay.limits.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ericmargay.limits.core.HistoryBucket
import com.ericmargay.limits.core.HistoryPoint
import com.ericmargay.limits.platform.formatClock
import com.ericmargay.limits.platform.formatDayMonth
import com.ericmargay.limits.ui.theme.Ink
import com.ericmargay.limits.ui.theme.Type

private val axisStyle = Type.micro.copy(
    fontSize = 9.sp,
    letterSpacing = 0.8.sp,
    color = Ink.TextFaint,
)

/**
 * Evolución de una ventana: escala fija 0-100 % (el "límite" es el eje), relleno
 * en degradado, cortes en cada reinicio y marcas discontinuas en los reinicios.
 */
@Composable
fun UsageChart(
    points: List<HistoryPoint>,
    from: Long,
    to: Long,
    accent: Color,
    modifier: Modifier = Modifier,
    resets: List<Long> = emptyList(),
) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier) {
        val leftGutter = 30.dp.toPx()
        val top = 10.dp.toPx()
        val bottom = size.height - 18.dp.toPx()
        val plotWidth = size.width - leftGutter
        val plotHeight = bottom - top
        if (plotWidth <= 0f || plotHeight <= 0f) return@Canvas

        fun yFor(percent: Double) = bottom - (plotHeight * (percent.coerceIn(0.0, 100.0) / 100.0)).toFloat()
        fun xFor(date: Long): Float {
            val span = (to - from).coerceAtLeast(1L)
            return leftGutter + ((date - from).toFloat() / span).coerceIn(0f, 1f) * plotWidth
        }

        listOf(0, 25, 50, 75, 100).forEach { level ->
            val y = yFor(level.toDouble())
            drawLine(
                color = Ink.Hairline.copy(alpha = if (level == 0 || level == 100) 0.9f else 0.4f),
                start = Offset(leftGutter, y),
                end = Offset(size.width, y),
                strokeWidth = 1f,
            )
            val layout = measurer.measure("$level", axisStyle)
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(leftGutter - layout.size.width - 6.dp.toPx(), y - layout.size.height / 2f),
            )
        }

        val visible = points.filter { it.date in from..to }.ifEmpty { points.takeLast(1) }

        // Con muchos reinicios las líneas discontinuas tapan la serie.
        val markers = if (resets.count { it in from..to } <= 8) resets.filter { it in from..to } else emptyList()
        for (reset in markers) {
            drawLine(
                color = accent.copy(alpha = 0.28f),
                start = Offset(xFor(reset), top),
                end = Offset(xFor(reset), bottom),
                strokeWidth = 1.2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f)),
            )
        }

        val segments = mutableListOf<MutableList<HistoryPoint>>()
        var current = mutableListOf<HistoryPoint>()
        var lastSegment: Int? = null
        for (point in visible) {
            if (lastSegment != null && point.segment != lastSegment) {
                segments.add(current)
                current = mutableListOf()
            }
            current.add(point)
            lastSegment = point.segment
        }
        if (current.isNotEmpty()) segments.add(current)

        for (segment in segments) {
            if (segment.isEmpty()) continue
            val line = Path()
            val area = Path()
            segment.forEachIndexed { index, point ->
                val x = xFor(point.date)
                val y = yFor(point.percent)
                if (index == 0) {
                    line.moveTo(x, y)
                    area.moveTo(x, bottom)
                    area.lineTo(x, y)
                } else {
                    line.lineTo(x, y)
                    area.lineTo(x, y)
                }
            }
            area.lineTo(xFor(segment.last().date), bottom)
            area.close()
            if (segments.size <= 8) {
                drawPath(
                    area,
                    Brush.verticalGradient(
                        listOf(accent.copy(alpha = 0.30f), accent.copy(alpha = 0.02f)),
                        startY = top,
                        endY = bottom,
                    ),
                )
            }
            drawPath(line, accent.copy(alpha = 0.18f), style = Stroke(7.dp.toPx(), cap = StrokeCap.Round))
            drawPath(line, accent, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
        }

        visible.lastOrNull()?.let { last ->
            val x = xFor(last.date)
            val y = yFor(last.percent)
            drawCircle(accent.copy(alpha = 0.22f), 9.dp.toPx(), Offset(x, y))
            drawCircle(accent, 4.dp.toPx(), Offset(x, y))
            drawCircle(Ink.Canvas, 1.6.dp.toPx(), Offset(x, y))
        }

        val startLabel = measurer.measure(if (to - from > 86_400_000L) formatDayMonth(from) else formatClock(from), axisStyle)
        drawText(startLabel, topLeft = Offset(leftGutter, bottom + 5.dp.toPx()))
        val endLabel = measurer.measure(if (to - from > 86_400_000L) formatDayMonth(to) else formatClock(to), axisStyle)
        drawText(
            endLabel,
            topLeft = Offset(size.width - endLabel.size.width, bottom + 5.dp.toPx()),
        )
    }
}

/** Consumo por hora o por día: barras con degradado, sin rejilla. */
@Composable
fun ConsumptionBars(
    buckets: List<HistoryBucket>,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        if (buckets.isEmpty()) return@Canvas
        val max = buckets.maxOf { it.consumed }.coerceAtLeast(1.0)
        val gap = 3.dp.toPx()
        val slot = size.width / buckets.size
        val barWidth = (slot - gap).coerceAtLeast(1.5f)
        buckets.forEachIndexed { index, bucket ->
            val ratio = (bucket.consumed / max).toFloat().coerceIn(0f, 1f)
            val height = (size.height * ratio).coerceAtLeast(if (bucket.consumed > 0) 3.dp.toPx() else 1.5f)
            val x = index * slot + gap / 2f
            val top = size.height - height
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(accent, accent.copy(alpha = 0.22f)),
                    startY = top,
                    endY = size.height,
                ),
                topLeft = Offset(x, top),
                size = Size(barWidth, height),
                cornerRadius = CornerRadius(barWidth / 2.2f, barWidth / 2.2f),
            )
        }
    }
}
