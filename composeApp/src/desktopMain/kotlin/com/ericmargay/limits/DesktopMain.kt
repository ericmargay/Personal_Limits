package com.ericmargay.limits

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

/**
 * Arranque de escritorio. No es un destino de producto: sirve para previsualizar
 * la UI compartida y generar las capturas de diseño durante el desarrollo.
 */
fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Límites",
        state = rememberWindowState(size = DpSize(430.dp, 900.dp)),
    ) {
        App()
    }
}
