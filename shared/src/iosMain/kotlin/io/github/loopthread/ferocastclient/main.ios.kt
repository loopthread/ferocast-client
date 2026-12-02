package io.github.loopthread.ferocastclient

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.window.ComposeUIViewController
import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.storage.TokenStorage
import io.github.loopthread.ferocastclient.data.updater.UpdateConfig
import io.github.loopthread.ferocastclient.navigation.AppDestination
import io.github.loopthread.ferocastclient.platform.IosBackDispatcher
import io.github.loopthread.ferocastclient.platform.LocalIosBackDispatcher
import io.github.loopthread.ferocastclient.platform.LocalIosDocumentPickerHost
import io.github.loopthread.ferocastclient.platform.installIosBackGesture
import io.github.loopthread.ferocastclient.ui.IosPlayerScreen
import io.github.loopthread.ferocastclient.ui.isIosVideoFormatSupported
import io.github.loopthread.ferocastclient.ui.shared.FerocastApp
import io.github.loopthread.ferocastclient.ui.shared.PlatformUiConfig
import kotlinx.cinterop.ExperimentalForeignApi
import platform.UIKit.UIViewController

private val appContainer by lazy { AppContainer(TokenStorage()) }

/** iOS root: the shared Compose app, hosted by the minimal SwiftUI scene in iosApp. */
@OptIn(ExperimentalForeignApi::class)
fun MainViewController(): UIViewController {
    val backDispatcher = IosBackDispatcher()
    val hostState = mutableStateOf<UIViewController?>(null)
    val controller = ComposeUIViewController {
        CompositionLocalProvider(
            LocalIosBackDispatcher provides backDispatcher,
            LocalIosDocumentPickerHost provides hostState.value,
        ) {
            FerocastApp(
                container = appContainer,
                config = PlatformUiConfig(
                    supportsInAppPlayback = true,
                    supportsVideoFormat = ::isIosVideoFormatSupported,
                    releaseRepository = "ferocast-client",
                    releasePageUrl = UpdateConfig.RELEASES_PAGE_URL,
                ),
            ) { destination, navigator, container ->
                if (destination is AppDestination.Player) {
                    IosPlayerScreen(
                        container = container,
                        hash = destination.hash,
                        fileIndex = destination.fileIndex,
                        onBack = { navigator.pop() },
                    )
                }
            }
        }
    }
    hostState.value = controller
    installIosBackGesture(controller, backDispatcher)
    return controller
}
