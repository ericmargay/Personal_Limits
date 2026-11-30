package com.ericmargay.limits

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import com.ericmargay.limits.core.AppState
import com.ericmargay.limits.core.ProviderID
import com.ericmargay.limits.core.Screen
import com.ericmargay.limits.platform.KeyValueStore
import com.ericmargay.limits.ui.screens.ConnectSheet
import com.ericmargay.limits.ui.theme.Ink
import com.ericmargay.limits.ui.theme.LimitsTheme
import kotlinx.coroutines.Dispatchers
import org.jetbrains.skia.EncodedImageFormat
import java.io.File

/**
 * Herramienta de desarrollo: renderiza las pantallas fuera de pantalla y guarda
 * PNG en build/screens. Sirve para revisar el diseño sin abrir la app.
 * Se ejecuta con `./gradlew :composeApp:renderShots`.
 */
private class MemoryStore : KeyValueStore {
    private val map = mutableMapOf<String, String>()
    override fun getString(key: String): String? = map[key]
    override fun putString(key: String, value: String?) {
        if (value == null) map.remove(key) else map[key] = value
    }
    override fun remove(key: String) {
        map.remove(key)
    }
}

fun main(args: Array<String>) {
    val output = File(args.firstOrNull() ?: "build/screens").apply { mkdirs() }
    val demo = AppState(MemoryStore()).apply { toggleDemo(true) }
    val empty = AppState(MemoryStore())

    fun shot(name: String, width: Int = 800, height: Int = 2400, content: @androidx.compose.runtime.Composable () -> Unit) {
        val scene = ImageComposeScene(
            width = width,
            height = height,
            density = Density(2f),
            coroutineContext = Dispatchers.Unconfined,
        ) {
            LimitsTheme {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Ink.CanvasSoft, Ink.Canvas)))) {
                    content()
                }
            }
        }
        try {
            // Varios fotogramas: deja que los LaunchedEffect y las animaciones
            // de entrada terminen antes de capturar.
            var image = scene.render(0)
            for (millis in listOf(16L, 120L, 600L, 1_200L, 1_800L)) {
                image = scene.render(millis * 1_000_000L)
            }
            val data = image.encodeToData(EncodedImageFormat.PNG) ?: error("PNG vacío")
            File(output, "$name.png").writeBytes(data.bytes)
            println("wrote ${File(output, "$name.png").absolutePath}")
        } finally {
            scene.close()
        }
    }

    fun screen(name: String, state: AppState, target: Screen, height: Int) {
        state.screen = target
        shot(name, height = height) { App(state) }
    }

    screen("dashboard", demo, Screen.DASHBOARD, 2400)
    screen("history", demo, Screen.HISTORY, 2600)
    screen("settings", demo, Screen.SETTINGS, 2500)
    screen("empty", empty, Screen.DASHBOARD, 1200)
    shot("connect", height = 1400) { ConnectSheet(ProviderID.COPILOT, empty, onDismiss = {}) }
}
