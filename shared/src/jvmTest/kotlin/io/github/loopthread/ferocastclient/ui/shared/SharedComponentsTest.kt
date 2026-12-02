package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.loopthread.ferocastclient.data.model.MediaSearchResult
import io.github.loopthread.ferocastclient.ui.shared.theme.FerocastTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SharedComponentsTest {
    @Test
    fun emptyStateRendersSharedCopy() = runComposeUiTest {
        setContent {
            FerocastTheme {
                EmptyState(
                    title = "No content yet",
                    message = "Search TMDB to add media.",
                )
            }
        }

        onNodeWithText("No content yet").assertExists()
        onNodeWithText("Search TMDB to add media.").assertExists()
    }

    @Test
    fun errorStateOffersRetryAndFriendlyBlankMessageFallback() = runComposeUiTest {
        var retries = 0
        setContent {
            FerocastTheme {
                ErrorState(message = "", onRetry = { retries++ })
            }
        }

        onNodeWithText("Something went wrong. Please try again.").assertExists()
        onNodeWithText("Retry").performClick()
        assertEquals(1, retries)
    }

    @Test
    fun screenHeaderUsesAccessibleIconOnlyBackAction() = runComposeUiTest {
        var wentBack = false
        setContent {
            FerocastTheme {
                SharedScreenHeader(
                    title = "A long detail title that should stay on one line",
                    onBack = { wentBack = true },
                )
            }
        }

        onNodeWithContentDescription("Back").performClick()
        onNodeWithText("Back").assertDoesNotExist()
        assertTrue(wentBack)
    }

    @Test
    fun loadingAndEmptyStatesExposeUsefulTextAndActions() = runComposeUiTest {
        var searched = false
        setContent {
            FerocastTheme {
                Column {
                    LoadingState(modifier = Modifier.height(80.dp))
                    EmptyState(
                        title = "Your library is empty",
                        message = "Add a movie or show to get started.",
                        icon = AppIcons.Movie,
                        action = {
                            Button(onClick = { searched = true }) {
                                Text("Search TMDB")
                            }
                        },
                    )
                }
            }
        }

        onNodeWithText("Loading…").assertExists()
        onNodeWithText("Your library is empty").assertExists()
        onNodeWithText("Search TMDB").performClick()
        assertTrue(searched)
    }

    @Test
    fun posterCardExposesItsTitleAsOneClickableControl() = runComposeUiTest {
        setContent {
            FerocastTheme {
                MediaPosterCard(
                    item = MediaSearchResult(id = 1, title = "Example movie", mediaType = "movie"),
                    onClick = {},
                )
            }
        }

        onNodeWithText("Example movie").assertHasClickAction()
    }

    @Test
    fun posterCardsShareOneHeightAcrossTitlesMetadataAndWidths() = runComposeUiTest {
        setContent {
            FerocastTheme {
                Row {
                    MediaPosterCard(
                        item = MediaSearchResult(id = 1, title = "Short", mediaType = "movie"),
                        onClick = {},
                        modifier = Modifier.testTag("bare"),
                    )
                    MediaPosterCard(
                        item = MediaSearchResult(
                            id = 2,
                            title = "A deliberately long title that wraps onto two lines",
                            mediaType = "tv",
                            year = "2024",
                            rating = 8.7,
                        ),
                        onClick = {},
                        modifier = Modifier.testTag("detailed"),
                    )
                    MediaPosterCard(
                        item = MediaSearchResult(id = 3, title = "Wide", mediaType = "movie", year = "2023"),
                        onClick = {},
                        width = 200.dp,
                        modifier = Modifier.testTag("wide"),
                    )
                }
            }
        }

        val heights = listOf("bare", "detailed", "wide").map { tag ->
            val bounds = onNodeWithTag(tag).getUnclippedBoundsInRoot()
            (bounds.bottom - bounds.top).value
        }
        assertEquals(heights[0], heights[1], absoluteTolerance = 0.5f)
        assertEquals(heights[0], heights[2], absoluteTolerance = 0.5f)
    }
}
