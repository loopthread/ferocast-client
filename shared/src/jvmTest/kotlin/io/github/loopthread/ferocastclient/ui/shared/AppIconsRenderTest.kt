package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AppIconsRenderTest {
    @Test
    fun sharedIconRendersVisibleTintedPixels() = runComposeUiTest {
        setContent {
            Icon(
                imageVector = AppIcons.Home,
                contentDescription = null,
                tint = Color.Red,
                modifier = Modifier.size(24.dp).testTag("home-icon"),
            )
        }
        waitForIdle()

        val pixels = onNodeWithTag("home-icon").captureToImage().toPixelMap()
        var redPixels = 0
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val color = pixels[x, y]
                if (color.red > 0.5f && color.green < 0.25f && color.blue < 0.25f) {
                    redPixels++
                }
            }
        }

        assertTrue(redPixels > 0, "The shared Home icon rendered no visible red pixels")
    }

    @Test
    fun ferocastBrandIconKeepsItsOwnBrandColors() = runComposeUiTest {
        setContent {
            Icon(
                imageVector = AppIcons.Ferocast,
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(48.dp).testTag("brand-icon"),
            )
        }
        waitForIdle()

        val pixels = onNodeWithTag("brand-icon").captureToImage().toPixelMap()
        var brandPixels = 0
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val color = pixels[x, y]
                if (color.alpha > 0.5f && color.red > 0.6f && color.green < 0.5f && color.blue < 0.55f) {
                    brandPixels++
                }
            }
        }

        assertTrue(brandPixels > 100, "The Ferocast logo rendered no visible brand-colored pixels")
    }
}
