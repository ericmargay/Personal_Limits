package com.ericmargay.limits

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ericmargay.limits.core.AppState
import com.ericmargay.limits.core.Screen
import com.ericmargay.limits.ui.components.GhostButton
import com.ericmargay.limits.ui.components.GlassCard
import com.ericmargay.limits.ui.components.MicroLabel
import com.ericmargay.limits.ui.screens.DashboardScreen
import com.ericmargay.limits.ui.screens.HistoryScreen
import com.ericmargay.limits.ui.screens.SettingsScreen
import com.ericmargay.limits.ui.theme.Ink
import com.ericmargay.limits.ui.theme.LimitsTheme
import com.ericmargay.limits.ui.theme.Type

@Composable
fun App(state: AppState = remember { AppState() }) {
    LimitsTheme {
        LaunchedEffect(Unit) { state.refreshIfStale() }
        LimitsBackdrop {
            Box(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                AnimatedContent(
                    targetState = state.screen,
                    transitionSpec = {
                        val forward = targetState.ordinal > initialState.ordinal
                        val enter = slideInHorizontally(tween(280)) { width -> if (forward) width / 6 else -width / 6 } + fadeIn(tween(240))
                        val exit = slideOutHorizontally(tween(280)) { width -> if (forward) -width / 8 else width / 8 } + fadeOut(tween(180))
                        enter togetherWith exit
                    },
                    label = "screen",
                ) { screen ->
                    when (screen) {
                        Screen.DASHBOARD -> DashboardScreen(state, Modifier.fillMaxSize())
                        Screen.HISTORY -> HistoryScreen(state, Modifier.fillMaxSize())
                        Screen.SETTINGS -> SettingsScreen(state, Modifier.fillMaxSize())
                    }
                }

                state.notice?.let { notice ->
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(20.dp),
                    ) {
                        GlassCard(accent = Ink.Mint.copy(alpha = 0.5f), padding = PaddingValues(16.dp)) {
                            MicroLabel(notice.title, color = Ink.Mint)
                            Spacer(Modifier.height(6.dp))
                            Text(notice.message, style = Type.caption, color = Ink.TextDim)
                            Spacer(Modifier.height(10.dp))
                            GhostButton("Entendido") { state.dismissNotice() }
                        }
                    }
                }
            }
        }
    }
}

/** Lienzo nocturno con dos resplandores muy suaves, sin texturas ruidosas. */
@Composable
private fun LimitsBackdrop(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Ink.CanvasSoft, Ink.Canvas, Ink.Canvas))),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF1C2637).copy(alpha = 0.85f), Color.Transparent),
                    center = Offset(size.width * 0.92f, size.height * 0.04f),
                    radius = size.width * 0.95f,
                ),
                radius = size.width * 0.95f,
                center = Offset(size.width * 0.92f, size.height * 0.04f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF231C2C).copy(alpha = 0.7f), Color.Transparent),
                    center = Offset(size.width * 0.05f, size.height * 0.42f),
                    radius = size.width * 0.8f,
                ),
                radius = size.width * 0.8f,
                center = Offset(size.width * 0.05f, size.height * 0.42f),
            )
        }
        content()
    }
}
