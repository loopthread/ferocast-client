package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.loopthread.ferocastclient.data.model.FileInfo
import io.github.loopthread.ferocastclient.data.model.TorrentInfo
import io.github.loopthread.ferocastclient.data.model.TorrentStats
import io.github.loopthread.ferocastclient.ui.shared.theme.FerocastTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TorrentStatusAndExternalLinkTest {
    @Test
    fun torrentStatesAreNotAllTreatedAsDownloading() {
        val cases = listOf(
            Triple("", false, 0L) to TorrentStatus.Queued,
            Triple("downloading", false, 10L) to TorrentStatus.Downloading,
            Triple("checking", false, 10L) to TorrentStatus.Checking,
            Triple("seeding", true, 100L) to TorrentStatus.Seeding,
            Triple("finished", true, 100L) to TorrentStatus.Finished,
            Triple("paused", true, 100L) to TorrentStatus.Paused,
            Triple("error: disk full", false, 10L) to TorrentStatus.Error,
        )
        cases.forEach { (input, expected) ->
            val torrent = TorrentInfo(
                hash = "hash",
                title = "Torrent",
                finished = input.second,
                downloaded = input.third,
                state = input.first,
            )
            assertEquals(expected, classifyTorrent(torrent), input.first)
            assertEquals(expected.label, torrentStateLabel(torrent), input.first)
        }
        assertEquals(
            TorrentStatus.Downloading,
            classifyTorrent(TorrentInfo(hash = "hash", title = "Partial", downloaded = 1)),
        )
        assertEquals(
            TorrentStatus.Finished,
            classifyTorrent(TorrentInfo(hash = "hash", title = "Complete", finished = true)),
        )
    }

    @Test
    fun statsErrorOverridesAnOtherwiseSeedingState() {
        val stats = TorrentStats(hash = "hash", state = "seeding", finished = true, error = "disk failure")
        assertEquals(TorrentStatus.Error, classifyTorrentStats(stats))
        assertEquals("Error", torrentStatsStateLabel(stats))
    }

    @Test
    fun countsSummaryIncludesEveryNonZeroCategory() {
        val counts = mapOf(
            TorrentStatus.Queued to 1,
            TorrentStatus.Downloading to 2,
            TorrentStatus.Checking to 1,
            TorrentStatus.Seeding to 1,
            TorrentStatus.Finished to 3,
            TorrentStatus.Paused to 1,
            TorrentStatus.Error to 1,
        )
        assertEquals(
            "10 torrents · 1 queued · 2 downloading · 1 checking · 1 seeding · 3 finished · 1 paused · 1 error",
            torrentCountsSummary(10, counts),
        )
    }

    @Test
    fun externalLinkHelpersNeverOfferTheTokenizedUrlForCopying() {
        val tokenized = "https://example.test/stream/hash/4?token=secret%2Btoken#player"
        assertTrue(tokenized.hasTokenQueryParameter())
        val safe = tokenized.withoutQueryParameters()
        assertEquals("https://example.test/stream/hash/4#player", safe)
        assertFalse(safe.hasTokenQueryParameter())
        assertFalse("https://example.test/stream/hash/4?preload=1".hasTokenQueryParameter())
    }

    @Test
    fun externalOpenFailureDoesNotEchoAUrlOrToken() {
        val thrown = externalOpenResult { error("https://example.test/stream/hash/4?token=secret") }
        val unavailable = booleanExternalOpenResult { false }
        listOf(thrown, unavailable).forEach { result ->
            assertTrue(result is ExternalOpenResult.Failed)
            val message = (result as ExternalOpenResult.Failed).message
            assertFalse(message.contains("secret"))
            assertFalse(message.contains("https://"))
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun uploadIsClearlyDisabledWithoutAPlatformPicker() = runComposeUiTest {
        setContent {
            FerocastTheme {
                AddTorrentDialog(
                    uploadAvailable = false,
                    isPickingUpload = false,
                    uploadError = null,
                    onAdd = { _, _ -> },
                    onUpload = {},
                    onDismiss = {},
                )
            }
        }

        onNodeWithText("Upload .torrent").assertIsNotEnabled()
        onNodeWithText(
            ".torrent upload is not available on this platform. Use a magnet link or torrent URL.",
        ).assertExists()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun unsupportedInAppFormatFallsBackToExternalPlayback() = runComposeUiTest {
        val config = PlatformUiConfig(supportsInAppPlayback = true, supportsVideoFormat = { false })
        setContent {
            FerocastTheme(config = config) {
                CompositionLocalProvider(LocalPlatformUiConfig provides config) {
                    TorrentFileCard(
                        file = FileInfo(id = 4, path = "movies/example.mkv", length = 1_000),
                        onPlay = {},
                        onExternal = {},
                    )
                }
            }
        }

        onNodeWithText("Play").assertDoesNotExist()
        onNodeWithText("Open externally").assertExists()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun tokenWarningShowsSafeCopyFlowWithoutRenderingToken() = runComposeUiTest {
        var copied = false
        val safeUrl = "https://example.test/stream/hash/4"
        val state = ExternalOpenState(
            request = ExternalLinkRequest("$safeUrl?token=secret", safeUrl),
            message = null,
            messageIsError = false,
            onRequest = {},
            onDismiss = {},
            onConfirm = {},
            onCopy = { copied = true },
        )
        setContent {
            FerocastTheme {
                ExternalLinkDialog(state)
            }
        }

        onNodeWithText("Open external player?").assertExists()
        onNodeWithText("Copy link without token").performClick()
        onNodeWithText(safeUrl).assertExists()
        onNodeWithText("Open anyway").assertExists()
        onNodeWithText("secret", substring = true).assertDoesNotExist()
        assertTrue(copied)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun shortLivedTicketUsesScopedCopyFlowWithoutBearerWarning() = runComposeUiTest {
        var copied = false
        val safeUrl = "https://example.test/stream/hash/4"
        val state = ExternalOpenState(
            request = ExternalLinkRequest("$safeUrl?token=ticket", safeUrl, tokenIsShortLived = true),
            message = null,
            messageIsError = false,
            onRequest = {},
            onDismiss = {},
            onConfirm = {},
            onCopy = { copied = true },
        )
        setContent { FerocastTheme { ExternalLinkDialog(state) } }

        onNodeWithText("Copy stream link").performClick()
        onNodeWithText(safeUrl).assertExists()
        onNodeWithText("Open player").assertExists()
        onNodeWithText("sign-in token", substring = true).assertDoesNotExist()
        onNodeWithText("ticket", substring = true).assertDoesNotExist()
        assertTrue(copied)
    }
}
