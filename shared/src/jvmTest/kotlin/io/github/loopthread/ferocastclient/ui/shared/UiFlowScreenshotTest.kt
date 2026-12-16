package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.model.CastMember
import io.github.loopthread.ferocastclient.data.model.FileInfo
import io.github.loopthread.ferocastclient.data.model.MediaDetails
import io.github.loopthread.ferocastclient.data.model.MediaItem
import io.github.loopthread.ferocastclient.data.model.MediaSearchResult
import io.github.loopthread.ferocastclient.data.model.MeResponse
import io.github.loopthread.ferocastclient.data.model.TorrentInfo
import io.github.loopthread.ferocastclient.data.model.TorrentStats
import io.github.loopthread.ferocastclient.data.storage.PlaybackProgressStorage
import io.github.loopthread.ferocastclient.data.storage.ServerUrlStore
import io.github.loopthread.ferocastclient.data.storage.ThemeMode
import io.github.loopthread.ferocastclient.data.storage.TokenStore
import io.github.loopthread.ferocastclient.ui.shared.theme.FerocastTheme
import io.github.loopthread.ferocastclient.viewmodel.MediaDetailViewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import java.awt.Color as AwtColor
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Renders the real app against a fixture server and writes PNGs for visual review.
 *
 * Run with `:shared:jvmTest --tests '*UiFlowScreenshotTest*'`. Images land in
 * `shared/build/ui-screenshots/`. This test intentionally asserts only that each screen
 * composited and produced a screenshot; it exists so layout can be inspected at real sizes.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class UiFlowScreenshotTest {
    private val json = Json { encodeDefaults = true }
    private val originalHome = System.getProperty("user.home")

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        val home = File("build/ui-screenshot-home").absoluteFile
        home.mkdirs()
        System.setProperty("user.home", home.path)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        System.setProperty("user.home", originalHome)
    }

    @Test
    fun desktopFlow() = runDesktopComposeUiTest(width = 1280, height = 800) {
        val container = fixtureContainer()
        try {
            setContent {
                FerocastApp(
                    container = container,
                    config = PlatformUiConfig(isDesktop = true),
                )
            }
            waitForText("Trending")
            settle(900)
            capture("desktop-01-home")

            onNodeWithText("Media").performClick()
            waitForText("Media Library")
            waitForText("A Perfectly Ordinary Title")
            settle(700)
            capture("desktop-02-media")

            onNodeWithContentDescription("Search media").performClick()
            waitForText("TMDB Search")
            waitForText("The Quiet Detective")
            settle(700)
            capture("desktop-03-search-trending")

            onNode(hasSetTextAction()).performClick()
            onNode(hasSetTextAction()).performTextInput("quiet")
            onNode(hasSetTextAction()).performImeAction()
            waitForText("7 results")
            settle(700)
            capture("desktop-04-search-results")

            onNodeWithText("The Quiet Detective").performClick()
            waitForText("Details")
            waitForText("In library")
            settle(900)
            capture("desktop-05-detail")

            onNodeWithText("Read more").performScrollTo().performClick()
            settle(400)
            capture("desktop-05b-detail-overview")

            onNodeWithText("Linked torrents").performScrollTo()
            settle(500)
            capture("desktop-06-detail-lower")

            onNodeWithText("Search torrents").performScrollTo()
            settle(400)
            capture("desktop-06b-detail-torrents")

            onNodeWithText("Torrents").performClick()
            waitForText("seeds")
            settle(700)
            capture("desktop-07-torrents")

            onAllNodesWithText("Details")[0].performClick()
            waitForText("Files")
            settle(900)
            capture("desktop-08-torrent-detail")

            onNodeWithContentDescription("Back").performClick()
            waitForText("seeds")

            onNodeWithText("Settings").performClick()
            waitForText("Settings")
            settle(500)
            capture("desktop-09-settings")

            onNodeWithText("Open admin settings").performClick()
            waitForText("Admin settings")
            settle(900)
            capture("desktop-10-admin")
        } finally {
            container.close()
        }
    }

    @Test
    fun desktopDetailNotInLibraryLeadsWithAddAction() = runDesktopComposeUiTest(width = 1280, height = 800) {
        val container = fixtureContainer(notInLibrary = true)
        try {
            setContent {
                FerocastApp(container = container, config = PlatformUiConfig(isDesktop = true))
            }
            waitForText("Trending")
            settle(700)
            onAllNodesWithText("A Perfectly Ordinary Title")[0].performClick()
            waitForText("Add to library")
            settle(900)
            capture("desktop-14-detail-add")
        } finally {
            container.close()
        }
    }

    @Test
    fun phoneFlow() = runDesktopComposeUiTest(width = 390, height = 844) {
        val container = fixtureContainer()
        try {
            setContent {
                FerocastApp(container = container, config = PlatformUiConfig(supportsInAppPlayback = true))
            }
            waitForText("Trending")
            settle(900)
            capture("phone-01-home")

            onAllNodesWithText("A Perfectly Ordinary Title")[0].performClick()
            waitForText("In library")
            settle(900)
            capture("phone-05-detail")

            onNodeWithText("Read more").performScrollTo().performClick()
            settle(400)
            capture("phone-05b-detail-overview")

            onNodeWithText("Linked torrents").performScrollTo()
            onNodeWithText("Show files").performScrollTo().performClick()
            waitForIdle()
            onNodeWithText("Hide files").assertExists()
            settle(300)
            capture("phone-05c-detail-files-expanded")
            val expandedFile = "The Quiet Detective 2024 1080p WEB-DL.mkv"
            waitForText(expandedFile)
            val expandedFileBounds = onNodeWithText(expandedFile).getUnclippedBoundsInRoot()
            assertTrue(
                expandedFileBounds.top >= 0.dp && expandedFileBounds.bottom <= 844.dp,
                "Expanding linked-torrent files should bring the first file into view: $expandedFileBounds",
            )
            val expandedFilePlayBounds = onAllNodesWithText("Play")[1].getUnclippedBoundsInRoot()
            assertTrue(
                expandedFilePlayBounds.top >= 0.dp && expandedFilePlayBounds.bottom <= 832.dp,
                "The first expanded file's Play action should also be in view: $expandedFilePlayBounds",
            )

            onNodeWithContentDescription("Back").performClick()
            waitForText("Trending")

            onNodeWithText("Media").performClick()
            waitForText("Media Library")
            settle(500)
            capture("phone-02-media")

            onNodeWithText("Torrents").performClick()
            waitForText("seeds")
            settle(300)
            capture("phone-03-torrents")

            onAllNodesWithText("Details")[0].performClick()
            waitForText("Files")
            val torrentTitle = "The Quiet Detective 2024 1080p WEB-DL DDP5.1 H.264-GROUP"
            onAllNodesWithText(torrentTitle).assertCountEquals(2)
            settle(500)
            capture("phone-08-torrent-detail")
            onNodeWithContentDescription("Back").performClick()
            waitForText("seeds")

            onNodeWithText("Settings").performClick()
            waitForText("Settings")
            settle(300)
            capture("phone-04-settings")
        } finally {
            container.close()
        }
    }

    @Test
    fun tvFlow() = runDesktopComposeUiTest(width = 960, height = 540) {
        val container = fixtureContainer()
        try {
            setContent {
                FerocastApp(
                    container = container,
                    config = PlatformUiConfig(isTv = true, showSearchTopLevel = true, supportsInAppPlayback = true),
                )
            }
            waitForText("Trending")
            settle(900)
            capture("tv-01-home")

            onAllNodesWithText("A Perfectly Ordinary Title")[0].performClick()
            waitForText("In library")
            settle(900)
            capture("tv-04-detail")

            onNode(isRoot()).performKeyInput { keyDown(Key.Tab); keyUp(Key.Tab) }
            settle(400)
            capture("tv-04a-detail-hero")

            onNodeWithText("Read more").performScrollTo().performClick()
            settle(400)
            capture("tv-04b-detail-overview")

            onNodeWithText("Linked torrents").performScrollTo()
            settle(400)
            capture("tv-04c-detail-torrents")

            onNodeWithContentDescription("Back").performClick()
            waitForText("Trending")

            onNodeWithText("Media").performClick()
            waitForText("Media Library")
            waitForText("A Perfectly Ordinary Title")
            val firstPosterBounds = onNodeWithText("A Perfectly Ordinary Title").getUnclippedBoundsInRoot()
            assertTrue(
                firstPosterBounds.bottom <= 540.dp,
                "The first TV poster card should fit in the initial viewport: $firstPosterBounds",
            )
            settle(400)
            capture("tv-05-media-library")

            onNodeWithText("Search").performClick()
            waitForText("TMDB Search")
            waitForText("The Quiet Detective")
            settle(700)
            capture("tv-02-search")

            onNodeWithText("Settings").performClick()
            waitForText("Settings")
            settle(300)
            capture("tv-03-settings")
        } finally {
            container.close()
        }
    }

    @Test
    fun emptyStatesPointToTheNextStep() = runDesktopComposeUiTest(width = 1280, height = 800) {
        val container = fixtureContainer(empty = true)
        try {
            setContent {
                FerocastApp(container = container, config = PlatformUiConfig(isDesktop = true))
            }
            waitForText("No content yet")
            settle(300)
            capture("desktop-11-home-empty")

            onNodeWithText("Search TMDB").performClick()
            waitForText("TMDB Search")
            onNodeWithText("Home").performClick()
            waitForText("No content yet")

            onNodeWithText("Media").performClick()
            waitForText("Your library is empty")
            settle(300)
            capture("desktop-12-media-empty")

            onNodeWithText("Search TMDB").performClick()
            waitForText("TMDB Search")
            onNodeWithText("Torrents").performClick()
            waitForText("No torrents yet")
            settle(300)
            capture("desktop-13-torrents-empty")

            onNodeWithText("Browse media").performClick()
            waitForText("Your library is empty")
        } finally {
            container.close()
        }
    }

    @Test
    fun lightThemeSettingsKeepsControlsLegible() = runDesktopComposeUiTest(width = 390, height = 844) {
        val container = fixtureContainer()
        val config = PlatformUiConfig()
        try {
            setContent {
                FerocastTheme(themeMode = ThemeMode.FEROCAST_LIGHT, config = config) {
                    CompositionLocalProvider(LocalPlatformUiConfig provides config) {
                        SettingsScreen(
                            container = container,
                            themeMode = ThemeMode.FEROCAST_LIGHT,
                            onThemeModeChange = {},
                            currentUser = MeResponse("alexandra.the.administrator", "admin"),
                            onLogout = {},
                            config = config,
                        )
                    }
                }
            }
            waitForText("Appearance")
            settle(300)
            capture("phone-06-settings-light")
        } finally {
            container.close()
        }
    }

    @Test
    fun lightThemeDetailKeepsControlsLegible() = runDesktopComposeUiTest(width = 390, height = 844) {
        val container = fixtureContainer()
        val config = PlatformUiConfig()
        val viewModel = MediaDetailViewModel(container, "lib-1", 1001, "movie")
        try {
            setContent {
                FerocastTheme(themeMode = ThemeMode.FEROCAST_LIGHT, config = config) {
                    CompositionLocalProvider(LocalPlatformUiConfig provides config) {
                        ProvideAppImageLoader(container) {
                            MediaDetailScreen(
                                viewModel = viewModel,
                                container = container,
                                onBack = {},
                                onPlay = { _, _, _ -> },
                                config = config,
                            )
                        }
                    }
                }
            }
            waitForText("In library")
            settle(700)
            capture("phone-07-detail-light")
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
        }
    }

    @Test
    fun phoneLogin() = runDesktopComposeUiTest(width = 390, height = 844) {
        val container = fixtureContainer(authenticated = false)
        try {
            setContent {
                FerocastApp(container = container, config = PlatformUiConfig())
            }
            waitForText("Connect to your server")
            settle(300)
            capture("login-phone")
        } finally {
            container.close()
        }
    }

    @Test
    fun tvLogin() = runDesktopComposeUiTest(width = 960, height = 540) {
        val container = fixtureContainer(authenticated = false)
        try {
            setContent {
                FerocastApp(container = container, config = PlatformUiConfig(isTv = true))
            }
            waitForText("Connect to your server")
            settle(300)
            capture("login-tv")
        } finally {
            container.close()
        }
    }

    private fun DesktopComposeUiTest.waitForText(text: String) {
        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun DesktopComposeUiTest.settle(millis: Long) {
        waitForIdle()
        Thread.sleep(millis)
        waitForIdle()
    }

    private fun DesktopComposeUiTest.capture(name: String) {
        waitForIdle()
        writePng(captureToImage(), name)
    }

    private fun writePng(bitmap: ImageBitmap, name: String) {
        val directory = File("build/ui-screenshots").apply { mkdirs() }
        val file = File(directory, "$name.png")
        ImageIO.write(bitmap.toAwtImage(), "png", file)
        assertTrue(file.length() > 0, "Screenshot $name was empty")
    }

    private fun fixtureContainer(
        authenticated: Boolean = true,
        empty: Boolean = false,
        notInLibrary: Boolean = false,
    ): AppContainer {
        val tokens = object : TokenStore {
            private var value: String? = if (authenticated) "fixture-token" else null
            override fun getToken(): String? = value
            override fun setToken(token: String?) {
                value = token
            }
        }
        val servers = object : ServerUrlStore {
            private var value: String? = "https://ferocast.home.example"
            override fun getServerUrl(): String? = value
            override fun setServerUrl(url: String) {
                value = url
            }
        }
        val progress = object : PlaybackProgressStorage {
            override fun read(): String? = null
            override fun write(value: String?) = Unit
        }
        val engine = MockEngine { request ->
            if (notInLibrary && request.url.encodedPath == "/api/v1/media/by_tmdb") {
                respond(
                    """{"error":"not found"}""",
                    HttpStatusCode.NotFound,
                    headersOf(HttpHeaders.ContentType, "application/json"),
                )
            } else {
                val fixture = Fixtures.body(request.url.encodedPath, json, empty)
                if (fixture.bytes != null) {
                    respond(fixture.bytes, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "image/png"))
                } else {
                    respond(fixture.text.orEmpty(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                }
            }
        }
        engine.config.dispatcher = Dispatchers.Unconfined
        return AppContainer(
            tokenStorage = tokens,
            serverUrlStorage = servers,
            progressStorage = progress,
            httpClient = HttpClient(engine) {
                install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; isLenient = true }) }
            },
        )
    }
}

private class FixtureBody(val text: String? = null, val bytes: ByteArray? = null)

private object Fixtures {
    private val posterCounter = AtomicInteger(0)

    private val rowTitles = listOf(
        "Trending",
        "Popular",
        "Top Rated",
        "Now Playing",
        "Upcoming",
        "Airing Today",
        "Continue Watching",
    )

    private val sampleTitles = listOf(
        "A Very Long Movie Title That Keeps Going and Going to Test Ellipsis Behaviour",
        "The Quiet Detective",
        "Sunrise Over Station Nine",
        "A Perfectly Ordinary Title",
        "Return of the Little Robot",
        "Gardens of the North",
        "Whispers in the Old Lighthouse",
        "The Last Signal",
        "Short",
        "Interstellar Cattle Drive",
        "A Show With A Really Long Name: The Complete Second Season",
        "Evening News",
    )

    private fun searchResult(row: String, index: Int): MediaSearchResult {
        val title = if (row == "Trending") sampleTitles[index % sampleTitles.size] else "$row ${index + 1}"
        return MediaSearchResult(
            id = 1000L + row.hashCode().mod(100) * 100 + index,
            title = title,
            overview = "A slow-burning story about ordinary people making impossible choices. " +
                "This overview is deliberately long so wrapping and truncation can be reviewed.",
            poster = "http://127.0.0.1:8090/img/poster/$index.png",
            backdrop = "http://127.0.0.1:8090/img/backdrop/$index.png",
            year = (2016 + index % 9).toString(),
            rating = 6.0 + (index % 4),
            mediaType = if (index % 3 == 0) "tv" else "movie",
        )
    }

    private fun torrent(index: Int, title: String? = null): TorrentInfo {
        val states = listOf("downloading", "seeding", "finished", "error", "paused")
        return TorrentInfo(
            hash = "hash${index}000000000000000000000000000000000000",
            title = title ?: "The Quiet Detective 2024 1080p WEB-DL DDP5.1 H.264-GROUP",
            category = "Movies",
            poster = "http://127.0.0.1:8090/img/poster/$index.png",
            data = "",
            size = 8_500_000_000L + index * 100_000_000L,
            downloaded = 5_100_000_000L + index * 50_000_000L,
            finished = index % 3 == 2,
            files = listOf(
                FileInfo(0, "The Quiet Detective 2024 1080p WEB-DL.mkv", 8_300_000_000L, 5_000_000_000L),
                FileInfo(1, "The Quiet Detective 2024 1080p WEB-DL.srt", 98_000L, 98_000L),
                FileInfo(2, "sample.mkv", 120_000_000L, 120_000_000L),
            ),
            peers = 12 + index,
            seeds = 40 + index,
            downloadSpeedMbps = if (index % 2 == 0) 4.25 else 0.0,
            uploadSpeedMbps = 0.4,
            state = states[index % states.size],
            owner = "admin",
        )
    }

    private val library = listOf(
        MediaItem(
            id = "lib-1",
            userId = "u1",
            tmdbId = 1001,
            mediaType = "movie",
            title = "A Perfectly Ordinary Title",
            overview = "A quiet film about ordinary days, long walks, and the small decisions that add up.",
            poster = "http://127.0.0.1:8090/img/poster/3.png",
            backdrop = "http://127.0.0.1:8090/img/backdrop/3.png",
            year = "2023",
            rating = 8.1,
            tags = "drama, feel-good",
            linkedTorrents = listOf(torrent(1)),
        ),
        MediaItem(
            id = "lib-2",
            userId = "u1",
            tmdbId = 1002,
            mediaType = "tv",
            title = "A Show With A Really Long Name: The Complete Second Season",
            overview = "Twelve episodes of increasingly complicated dinner parties.",
            poster = "http://127.0.0.1:8090/img/poster/10.png",
            year = "2024",
            rating = 7.4,
            tags = "comedy",
            linkedTorrents = listOf(torrent(2), torrent(3)),
        ),
        MediaItem(
            id = "lib-3",
            userId = "u1",
            tmdbId = 1003,
            mediaType = "movie",
            title = "Sunrise Over Station Nine",
            overview = "The station wakes up before the sun does.",
            poster = "http://127.0.0.1:8090/img/poster/2.png",
            year = "2021",
            rating = 6.9,
            tags = "",
            linkedTorrents = emptyList(),
        ),
        MediaItem(
            id = "lib-4",
            userId = "u1",
            tmdbId = 1004,
            mediaType = "movie",
            title = "Short",
            poster = "http://127.0.0.1:8090/img/poster/8.png",
            year = "2019",
            rating = 0.0,
            linkedTorrents = listOf(torrent(4)),
        ),
    )

    private val details = MediaDetails(
        id = 1001,
        mediaType = "movie",
        title = "A Very Long Movie Title That Keeps Going and Going to Test Ellipsis Behaviour",
        overview = "An archivist discovers that every tape in the basement records a day that never happened. " +
            "As the shelves fill, she has to decide which version of her own life is the real one. " +
            "A deliberately long synopsis that exercises wrapping in the hero and detail panels. " +
            "When a new tape appears bearing tomorrow's date, she must choose between the life she " +
            "remembers and the one that is still waiting for her. Every decision she makes ripples " +
            "through the archive, and the tapes begin to record her own choices as if they were " +
            "history. The line between memory, evidence, and invention blurs until she can no " +
            "longer tell whether she is cataloguing the past or authoring it.",
        poster = "http://127.0.0.1:8090/img/poster/0.png",
        backdrop = "http://127.0.0.1:8090/img/backdrop/big.png",
        year = "2025",
        rating = 8.7,
        runtime = 142,
        genres = listOf("Drama", "Mystery", "Science Fiction", "Slow Cinema"),
        cast = listOf(
            CastMember("Marianne Deforest", "The Archivist", "http://127.0.0.1:8090/img/poster/1.png"),
            CastMember("Peter Oyelaran", "The Inspector", "http://127.0.0.1:8090/img/poster/2.png"),
            CastMember("Sofia Wren", "The Sister", "http://127.0.0.1:8090/img/poster/3.png"),
            CastMember("H. J. Colton", "The Neighbour", "http://127.0.0.1:8090/img/poster/4.png"),
            CastMember("Anita Bose", "The Radio Voice", "http://127.0.0.1:8090/img/poster/5.png"),
            CastMember("Local Extra With A Particularly Long Billing Name", "Passer-by", "http://127.0.0.1:8090/img/poster/6.png"),
        ),
        trailerKey = "",
    )

    private val stats = TorrentStats(
        hash = "hash1000000000000000000000000000000000000",
        state = "downloading",
        peers = 14,
        seeds = 44,
        downloadSpeedMbps = 4.2,
        uploadSpeedMbps = 0.4,
        downloaded = 5_100_000_000L,
        total = 8_500_000_000L,
        progress = 0.6,
        finished = false,
    )

    fun body(path: String, json: Json, empty: Boolean = false): FixtureBody {
        if (path.startsWith("/img/")) return FixtureBody(bytes = posterBytes(path))
        val emptyBody = when {
            path == "/api/v1/media" -> true
            path == "/api/v1/media/continue" -> true
            path == "/api/v1/torrents" -> true
            path.startsWith("/api/v1/tmdb/") && path != "/api/v1/tmdb/details" &&
                path != "/api/v1/tmdb/settings" -> true
            else -> false
        }
        if (empty && emptyBody) return FixtureBody(text = "[]")
        val parts = path.trim('/').split('/')
        val text: String = when {
            path == "/health" -> json.encodeToString(mapOf("status" to "ok", "name" to "Ferocast", "api_version" to "1.0"))
            path == "/api/v1/auth/options" -> """{"allow_signup":true}"""
            path == "/api/v1/auth/me" -> json.encodeToString(mapOf("username" to "alexandra.the.administrator", "role" to "admin"))
            path == "/api/v1/auth/users" -> json.encodeToString(listOf(mapOf("username" to "alexandra.the.administrator"), mapOf("username" to "sam")))
            path == "/api/v1/media" -> json.encodeToString(library)
            path == "/api/v1/media/continue" -> json.encodeToString(library.take(2))
            path == "/api/v1/media/by_tmdb" -> json.encodeToString(library.first().copy(tmdbId = 1001))
            path.startsWith("/api/v1/media/") && parts.size == 4 -> json.encodeToString(library.first())
            path == "/api/v1/tmdb/trending" -> json.encodeToString(rowTitles[0].let { row -> (0 until 8).map { searchResult(row, it) } })
            path == "/api/v1/tmdb/popular" -> json.encodeToString(rowTitles[1].let { row -> (0 until 8).map { searchResult(row, it) } })
            path == "/api/v1/tmdb/top_rated" -> json.encodeToString(rowTitles[2].let { row -> (0 until 8).map { searchResult(row, it) } })
            path == "/api/v1/tmdb/now_playing" -> json.encodeToString(rowTitles[3].let { row -> (0 until 8).map { searchResult(row, it) } })
            path == "/api/v1/tmdb/upcoming" -> json.encodeToString(rowTitles[4].let { row -> (0 until 8).map { searchResult(row, it) } })
            path == "/api/v1/tmdb/airing_today" -> json.encodeToString(rowTitles[5].let { row -> (0 until 8).map { searchResult(row, it) } })
            path == "/api/v1/tmdb/search" -> json.encodeToString((0 until 7).map { searchResult("Trending", it) })
            path == "/api/v1/tmdb/details" -> json.encodeToString(details)
            path == "/api/v1/torrents" -> json.encodeToString((0 until 5).map { torrent(it) })
            path.endsWith("/stats") -> json.encodeToString(stats)
            path.endsWith("/files") -> json.encodeToString(torrent(0).files)
            path.startsWith("/api/v1/torrents/") -> json.encodeToString(torrent(0))
            path == "/api/v1/settings" -> """
                {"allow_signup":true,
                 "proxy":{"url":"socks5://proxy.home.example:1080","mode":"peers"},
                 "https":{"enabled":false,"port":8091,"cert_path":"","key_path":"","redirect_http":false,"keep_media_http":true},
                 "cache":{"use_disk":true,"size_mb":4096},
                 "torznab_urls":[],
                 "tmdb":{"api_key":"key","api_url":"https://api.themoviedb.org/3","image_url":"https://image.tmdb.org/t/p","cache_hours":168}}
            """.trimIndent()
            path == "/api/v1/tmdb/settings" -> """{"api_key":"abcd","api_url":"https://api.themoviedb.org/3","image_url":"https://image.tmdb.org/t/p","cache_hours":168}"""
            else -> "{}"
        }
        return FixtureBody(text = text)
    }

    private fun posterBytes(seed: String): ByteArray {
        val index = posterCounter.getAndIncrement()
        val hue = (index * 47) % 360
        val width = 300
        val height = 450
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        val base = AwtColor.getHSBColor(hue / 360f, 0.45f, 0.32f)
        val accent = AwtColor.getHSBColor(((hue + 40) % 360) / 360f, 0.55f, 0.18f)
        g.paint = java.awt.GradientPaint(0f, 0f, base, 0f, height.toFloat(), accent)
        g.fillRect(0, 0, width, height)
        g.color = AwtColor(255, 255, 255, 40)
        g.fillOval(width / 4, height / 3, width, height / 2)
        g.color = AwtColor.WHITE
        g.font = Font(Font.SANS_SERIF, Font.BOLD, 96)
        val label = seed.substringAfterLast('/').substringBefore('.').take(2)
        val metrics = g.fontMetrics
        g.drawString(label, (width - metrics.stringWidth(label)) / 2, height / 2 + metrics.ascent / 3)
        g.dispose()
        return ByteArrayOutputStream().use {
            ImageIO.write(image, "png", it)
            it.toByteArray()
        }
    }
}
