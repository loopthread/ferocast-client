package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.loopthread.ferocastclient.data.updater.ReleaseVersion
import io.github.loopthread.ferocastclient.data.updater.UpdateInfo
import io.github.loopthread.ferocastclient.ui.shared.theme.FerocastTheme
import io.github.loopthread.ferocastclient.viewmodel.UpdateUiState
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpdateUiTest {
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun manualUpdatePlatformOpensReleasePageInsteadOfInstalling() = runComposeUiTest {
        var openedReleasePage = false
        var startedInstall = false
        val state = UpdateUiState.Available(
            UpdateInfo(
                version = ReleaseVersion(0, 2, 0),
                tagName = "v0.2.0",
                notes = "New release",
                assets = emptyList(),
            ),
        )

        setContent {
            FerocastTheme {
                UpdateSettingsCard(
                    state = state,
                    currentVersion = "0.1.1",
                    onCheck = {},
                    onInstall = { startedInstall = true },
                    onOpenReleasePage = { openedReleasePage = true },
                )
            }
        }

        onNodeWithText("download the IPA", substring = true).assertExists()
        onNodeWithText("Download & install").assertDoesNotExist()
        onNodeWithText("Open release page").performClick()

        assertTrue(openedReleasePage)
        assertFalse(startedInstall)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun selfUpdatingPlatformKeepsInstallAction() = runComposeUiTest {
        var startedInstall = false
        val state = UpdateUiState.Available(
            UpdateInfo(
                version = ReleaseVersion(0, 2, 0),
                tagName = "v0.2.0",
                notes = "",
                assets = emptyList(),
            ),
        )

        setContent {
            FerocastTheme {
                UpdateSettingsCard(
                    state = state,
                    currentVersion = "0.1.1",
                    onCheck = {},
                    onInstall = { startedInstall = true },
                )
            }
        }

        onNodeWithText("Open release page").assertDoesNotExist()
        onNodeWithText("Download & install").performClick()

        assertTrue(startedInstall)
    }
}
