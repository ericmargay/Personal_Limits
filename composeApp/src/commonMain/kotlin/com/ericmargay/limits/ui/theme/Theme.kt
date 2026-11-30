package com.ericmargay.limits.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ericmargay.limits.core.LimitLevel
import com.ericmargay.limits.core.ProviderID

/**
 * Dirección visual: instrumento nocturno. Un lienzo casi negro con superficies
 * de cristal grafito, filetes de un píxel, cifras tabulares grandes y un acento
 * propio por proveedor.
 */
object Ink {
    val Canvas = Color(0xFF07080A)
    val CanvasSoft = Color(0xFF0B0D11)
    val Surface = Color(0xFF111318)
    val SurfaceHigh = Color(0xFF171A21)
    val SurfaceTop = Color(0xFF1D2129)
    val Hairline = Color(0xFF262B35)
    val Text = Color(0xFFF5F6F8)
    val TextDim = Color(0xFF9AA1B0)
    val TextFaint = Color(0xFF6C7383)
    val Track = Color(0xFF232833)

    val Mint = Color(0xFF39D8A4)
    val Lemon = Color(0xFFF3C85B)
    val Amber = Color(0xFFFFA24C)
    val Coral = Color(0xFFFF5F6D)
    val Sky = Color(0xFF6AA6FF)
}

fun ProviderID.accent(): Color = when (this) {
    ProviderID.CLAUDE -> Color(0xFFE89062)
    ProviderID.CODEX -> Color(0xFF19C9A6)
    ProviderID.CURSOR -> Color(0xFF5B86FF)
    ProviderID.COPILOT -> Color(0xFFA57BFF)
    ProviderID.GROK -> Color(0xFF98A1B6)
}

fun LimitLevel.color(): Color = when (this) {
    LimitLevel.SAFE -> Ink.Mint
    LimitLevel.MODERATE -> Ink.Lemon
    LimitLevel.HIGH -> Ink.Amber
    LimitLevel.CRITICAL -> Ink.Coral
}

fun limitColor(percent: Double): Color = LimitLevel.of(percent).color()

/** Tipografía: contraste de pesos, tracking cerrado y cifras tabulares. */
object Type {
    private val sans = FontFamily.SansSerif

    private fun numeric(size: Int, weight: FontWeight = FontWeight.SemiBold): TextStyle = TextStyle(
        fontFamily = sans,
        fontSize = size.sp,
        lineHeight = (size * 1.08f).sp,
        fontWeight = weight,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum",
    )

    val hero = numeric(64, FontWeight.Bold).copy(letterSpacing = (-3).sp, lineHeight = 62.sp)
    val display = numeric(38, FontWeight.Bold).copy(letterSpacing = (-1.4).sp, lineHeight = 40.sp)
    val statSmall = numeric(19, FontWeight.SemiBold).copy(letterSpacing = (-0.6).sp)
    val cardValue = numeric(22, FontWeight.SemiBold)

    val title = TextStyle(
        fontFamily = sans,
        fontSize = 19.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.4).sp,
    )
    val section = TextStyle(
        fontFamily = sans,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp,
    )
    val body = TextStyle(
        fontFamily = sans,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
    )
    val caption = TextStyle(
        fontFamily = sans,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.sp,
    )
    val micro = TextStyle(
        fontFamily = sans,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.6.sp,
        textAlign = TextAlign.Start,
    )
    val mono = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp,
        fontFeatureSettings = "tnum",
    )
}

object Shapes {
    val card = RoundedCornerShape(24.dp)
    val sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val pill = RoundedCornerShape(50)
    val control = RoundedCornerShape(14.dp)
    val glyph = RoundedCornerShape(13.dp)
}

@Composable
fun LimitsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Ink.Mint,
            onPrimary = Color(0xFF04120C),
            background = Ink.Canvas,
            onBackground = Ink.Text,
            surface = Ink.Surface,
            onSurface = Ink.Text,
            surfaceVariant = Ink.SurfaceHigh,
            onSurfaceVariant = Ink.TextDim,
            outline = Ink.Hairline,
            error = Ink.Coral,
        ),
        typography = Typography(bodyLarge = Type.body, titleLarge = Type.title),
        content = content,
    )
}
