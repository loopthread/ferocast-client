package io.github.loopthread.ferocastclient

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.storage.TokenStorage
import io.github.loopthread.ferocastclient.navigation.AppDestination
import io.github.loopthread.ferocastclient.ui.DesktopPlayerScreen
import io.github.loopthread.ferocastclient.ui.shared.FerocastApp
import io.github.loopthread.ferocastclient.ui.shared.PlatformUiConfig
import io.github.loopthread.ferocastclient.ui.shared.UnmigratedScreen
import org.jetbrains.skia.Image

fun main() = application {
    val windowState = rememberWindowState(size = DpSize(1100.dp, 760.dp))
    var previousWindowPlacement by remember { mutableStateOf(WindowPlacement.Floating) }
    val toggleFullscreen: () -> Unit = {
        if (windowState.placement == WindowPlacement.Fullscreen) {
            windowState.placement = previousWindowPlacement
        } else {
            previousWindowPlacement = windowState.placement
            windowState.placement = WindowPlacement.Fullscreen
        }
    }
    val icon = remember {
        val bytes = object {}.javaClass.getResourceAsStream("/ferocast-icon.png")!!
            .use { it.readBytes() }
        BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap())
    }
    Window(
        onCloseRequest = ::exitApplication,
        title = "Ferocast Client",
        icon = icon,
        state = windowState,
    ) {
        val container = remember { AppContainer(TokenStorage()) }
        FerocastApp(
            container = container,
            config = PlatformUiConfig(
                isDesktop = true,
                supportsInAppPlayback = true,
                releaseRepository = "ferocast-client",
            ),
            legacyContent = { destination, navigator, activeContainer ->
                if (destination is AppDestination.Player) {
                    DesktopPlayerScreen(
                        container = activeContainer,
                        hash = destination.hash,
                        fileIndex = destination.fileIndex,
                        onBack = { navigator.pop() },
                        isFullscreen = windowState.placement == WindowPlacement.Fullscreen,
                        onToggleFullscreen = toggleFullscreen,
                    )
                } else {
                    UnmigratedScreen(destination)
                }
            },
        )
    }
}
