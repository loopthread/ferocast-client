package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.loopthread.ferocastclient.data.model.MeResponse
import io.github.loopthread.ferocastclient.data.storage.ThemeMode
import io.github.loopthread.ferocastclient.ui.shared.theme.FerocastDarkColors
import io.github.loopthread.ferocastclient.ui.shared.theme.FerocastLightColors
import io.github.loopthread.ferocastclient.ui.shared.theme.FerocastTheme
import io.github.loopthread.ferocastclient.viewmodel.testContainer
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ThemePaletteTest {
    @Test
    fun darkIsTheDefaultAndLegacyPreferencesMigrate() {
        assertEquals(ThemeMode.FEROCAST_DARK, ThemeMode.DEFAULT)
        assertEquals("Ferocast Dark", ThemeMode.FEROCAST_DARK.displayName)
        assertEquals("Ferocast Light", ThemeMode.FEROCAST_LIGHT.displayName)
        assertTrue(ThemeMode.FEROCAST_DARK.isDark)
        assertFalse(ThemeMode.FEROCAST_LIGHT.isDark)

        assertEquals(ThemeMode.FEROCAST_DARK, ThemeMode.fromStoredValue(null))
        assertEquals(ThemeMode.FEROCAST_DARK, ThemeMode.fromStoredValue("SYSTEM"))
        assertEquals(ThemeMode.FEROCAST_DARK, ThemeMode.fromStoredValue("DARK"))
        assertEquals(ThemeMode.FEROCAST_LIGHT, ThemeMode.fromStoredValue("LIGHT"))
        assertEquals(ThemeMode.FEROCAST_LIGHT, ThemeMode.fromStoredValue("FEROCAST_LIGHT"))
        assertEquals(ThemeMode.FEROCAST_DARK, ThemeMode.fromStoredValue("something else"))
    }

    @Test
    fun themesUseTheWebUiPalette() {
        assertEquals(Color(0xFFFF8A96), FerocastDarkColors.primary)
        assertEquals(Color(0xFFE9364E), FerocastDarkColors.inversePrimary)
        assertEquals(Color(0xFF171B20), FerocastDarkColors.background)
        assertEquals(Color(0xFF242A31), FerocastDarkColors.surface)
        assertEquals(Color(0xFF343A42), FerocastDarkColors.surfaceVariant)
        assertEquals(Color(0xFFE6E9F2), FerocastDarkColors.onSurface)

        assertEquals(Color(0xFFC42A3F), FerocastLightColors.primary)
        assertEquals(Color(0xFFFFB3BB), FerocastLightColors.primaryContainer)
        assertEquals(Color(0xFFFFFFFF), FerocastLightColors.surface)
        assertEquals(Color(0xFF171B20), FerocastLightColors.onSurface)
        assertEquals(Color(0xFFE9364E), FerocastLightColors.secondary)
    }

    @Test
    fun themeSelectionChangesTheAppliedColorScheme() = runComposeUiTest {
        var applied: ColorScheme? = null
        setContent {
            FerocastTheme(themeMode = ThemeMode.FEROCAST_LIGHT) {
                applied = MaterialTheme.colorScheme
                Text("Theme sample")
            }
        }

        assertEquals(Color(0xFFC42A3F), checkNotNull(applied).primary)

        setContent {
            FerocastTheme(themeMode = ThemeMode.DEFAULT) {
                applied = MaterialTheme.colorScheme
                Text("Theme sample")
            }
        }

        assertEquals(Color(0xFFFF8A96), checkNotNull(applied).primary)
    }

    @Test
    fun touchSettingsOffersBothFerocastThemes() = runComposeUiTest {
        val container = testContainer(MockEngine { respond("{}", HttpStatusCode.OK) })
        try {
            setContent {
                FerocastTheme(themeMode = ThemeMode.FEROCAST_DARK) {
                    SettingsScreen(
                        container = container,
                        themeMode = ThemeMode.FEROCAST_DARK,
                        onThemeModeChange = {},
                        currentUser = MeResponse("user", "user"),
                        onLogout = {},
                        config = PlatformUiConfig(),
                    )
                }
            }

            onNodeWithText("Ferocast Dark").assertIsSelected()
            onNodeWithText("Ferocast Light").performClick()
            onAllNodesWithText("System").assertCountEquals(0)
            onAllNodesWithText("Light").assertCountEquals(0)
            onAllNodesWithText("Dark").assertCountEquals(0)
        } finally {
            container.close()
        }
    }
}
