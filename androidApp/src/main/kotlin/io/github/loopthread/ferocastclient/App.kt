package io.github.loopthread.ferocastclient

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.storage.TokenStorage
import io.github.loopthread.ferocastclient.navigation.AppDestination
import io.github.loopthread.ferocastclient.ui.PlayerScreen
import io.github.loopthread.ferocastclient.ui.shared.FerocastApp
import io.github.loopthread.ferocastclient.ui.shared.PlatformUiConfig

@Composable
fun App() {
    val container = remember { AppContainer(TokenStorage()) }

    FerocastApp(
        container = container,
        config = PlatformUiConfig(
            supportsInAppPlayback = true,
            releaseRepository = "ferocast-client",
            releaseAssetMatcher = { name -> name.endsWith(".apk", true) && !name.contains("tv", true) },
        ),
    ) { destination, navigator, appContainer ->
        // Browsing and media management are shared. Media3 remains Android-only.
        if (destination is AppDestination.Player) {
            val url = remember(appContainer, destination.hash, destination.fileIndex) {
                appContainer.api.streamUrl(destination.hash, destination.fileIndex)
            }
            PlayerScreen(
                container = appContainer,
                url = url,
                hash = destination.hash,
                fileIndex = destination.fileIndex,
                onBack = { navigator.pop() },
            )
        }
    }
}
