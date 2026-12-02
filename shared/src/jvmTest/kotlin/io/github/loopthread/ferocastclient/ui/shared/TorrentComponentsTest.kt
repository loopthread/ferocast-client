package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.loopthread.ferocastclient.data.model.FileInfo
import io.github.loopthread.ferocastclient.ui.shared.theme.FerocastTheme
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class TorrentComponentsTest {
    @Test
    fun playableFileOffersExternalPlaybackWhenInAppPlayerIsUnavailable() = runComposeUiTest {
        val config = PlatformUiConfig(supportsInAppPlayback = false)
        setContent {
            FerocastTheme(config = config) {
                CompositionLocalProvider(LocalPlatformUiConfig provides config) {
                    TorrentFileCard(
                        file = FileInfo(id = 4, path = "movies/example.mp4", length = 1_000),
                        onPlay = {},
                        onExternal = {},
                    )
                }
            }
        }

        onNodeWithText("example.mp4").assertExists()
        onNodeWithText("Open externally").assertExists()
        onNodeWithText("Play").assertDoesNotExist()
    }

    @Test
    fun playableFileOffersInAppAndExternalPlaybackWhenSupported() = runComposeUiTest {
        val config = PlatformUiConfig(supportsInAppPlayback = true)
        setContent {
            FerocastTheme(config = config) {
                CompositionLocalProvider(LocalPlatformUiConfig provides config) {
                    TorrentFileCard(
                        file = FileInfo(id = 4, path = "movies/example.mp4", length = 1_000),
                        onPlay = {},
                        onExternal = {},
                    )
                }
            }
        }

        onNodeWithText("Play").assertExists()
        onNodeWithText("Open externally").assertExists()
    }

    @Test
    fun nonVideoFileDoesNotOfferPlaybackActions() = runComposeUiTest {
        setContent {
            FerocastTheme {
                TorrentFileCard(
                    file = FileInfo(id = 5, path = "extras/readme.txt", length = 100),
                    onPlay = {},
                    onExternal = {},
                )
            }
        }

        onNodeWithText("readme.txt").assertExists()
        onNodeWithText("Not playable").assertExists()
        onNodeWithText("Play").assertDoesNotExist()
        onNodeWithText("Open externally").assertDoesNotExist()
    }
}
