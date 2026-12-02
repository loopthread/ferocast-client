package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.loopthread.ferocastclient.navigation.AppDestination
import io.github.loopthread.ferocastclient.ui.shared.theme.FerocastTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class TvNavigationRailTest {
    private val destinations = listOf(
        TopLevelItem(AppDestination.Dashboard, "Home", AppIcons.Home),
        TopLevelItem(AppDestination.TmdbSearch, "Search", AppIcons.Search),
        TopLevelItem(AppDestination.MediaLibrary, "Media", AppIcons.Movie),
        TopLevelItem(AppDestination.Torrents, "Torrents", AppIcons.Torrents),
        TopLevelItem(AppDestination.Settings, "Settings", AppIcons.Settings),
    )

    @Test
    fun railShowsEveryDestinationAndSelectsThePressedOne() = runComposeUiTest {
        var selected: AppDestination? = null
        val config = PlatformUiConfig(isTv = true)
        setContent {
            CompositionLocalProvider(LocalPlatformUiConfig provides config) {
                FerocastTheme(config = config) {
                    TvNavigationRail(
                        items = destinations,
                        selected = AppDestination.Dashboard,
                        onSelect = { selected = it },
                        selectedFocusRequester = remember { FocusRequester() },
                        onRailFocusChanged = {},
                        username = "alex",
                    )
                }
            }
        }

        destinations.forEach { item -> onNodeWithText(item.label).assertExists() }
        onNodeWithText("alex").assertExists()

        onNodeWithText("Settings").performClick()
        assertEquals(AppDestination.Settings, selected)
    }

    @Test
    fun railEntryUsesSelectedDestinationAndPreservesVisualOrder() = runComposeUiTest {
        val config = PlatformUiConfig(isTv = true)
        setContent {
            val contentFocus = remember { FocusRequester() }
            CompositionLocalProvider(LocalPlatformUiConfig provides config) {
                FerocastTheme(config = config) {
                    Row(Modifier.fillMaxSize()) {
                        TvNavigationRail(
                            items = destinations,
                            selected = AppDestination.MediaLibrary,
                            onSelect = {},
                            selectedFocusRequester = remember { FocusRequester() },
                            onRailFocusChanged = {},
                        )
                        Button(
                            onClick = {},
                            modifier = Modifier.focusRequester(contentFocus),
                        ) { Text("Content") }
                    }
                    LaunchedEffect(Unit) { contentFocus.requestFocusWhenReady() }
                }
            }
        }

        onNodeWithText("Content").assertIsFocused()
        onNode(isRoot()).performKeyInput {
            keyDown(Key.ShiftLeft)
            keyDown(Key.Tab)
            keyUp(Key.Tab)
            keyUp(Key.ShiftLeft)
        }
        waitForIdle()
        onNodeWithText("Media").assertIsFocused()

        onNode(isRoot()).performKeyInput { keyDown(Key.Tab); keyUp(Key.Tab) }
        waitForIdle()
        onNodeWithText("Torrents").assertIsFocused()
    }
}
