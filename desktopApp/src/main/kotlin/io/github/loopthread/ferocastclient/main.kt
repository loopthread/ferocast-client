package io.github.loopthread.ferocastclient

import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.storage.TokenStorage
import io.github.loopthread.ferocastclient.ui.shared.FerocastApp
import io.github.loopthread.ferocastclient.ui.shared.PlatformUiConfig
import org.jetbrains.skia.Image

fun main() = application {
    val icon = remember {
        val bytes = object {}.javaClass.getResourceAsStream("/ferocast-icon.png")!!
            .use { it.readBytes() }
        BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap())
    }
    Window(
        onCloseRequest = ::exitApplication,
        title = "Ferocast Client",
        icon = icon,
        state = rememberWindowState(size = DpSize(1100.dp, 760.dp)),
    ) {
        val container = remember { AppContainer(TokenStorage()) }
        FerocastApp(container = container, config = PlatformUiConfig(isDesktop = true, releaseRepository = "ferocast-client"))
    }
}
