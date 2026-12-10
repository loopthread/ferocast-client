package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import io.github.loopthread.ferocastclient.data.model.MeResponse
import io.github.loopthread.ferocastclient.data.model.MediaDetails
import io.github.loopthread.ferocastclient.data.model.MediaItem
import io.github.loopthread.ferocastclient.data.storage.ThemeMode
import io.github.loopthread.ferocastclient.data.updater.ReleaseApi
import io.github.loopthread.ferocastclient.data.updater.UpdateChecker
import io.github.loopthread.ferocastclient.ui.shared.theme.FerocastTheme
import io.github.loopthread.ferocastclient.viewmodel.LoginViewModel
import io.github.loopthread.ferocastclient.viewmodel.MediaDetailViewModel
import io.github.loopthread.ferocastclient.viewmodel.UpdateUiState
import io.github.loopthread.ferocastclient.viewmodel.UpdateViewModel
import io.github.loopthread.ferocastclient.viewmodel.testContainer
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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TvScreenFocusTest {
    @Test
    fun settingsFocusOrderRoundTripRestoresTop() = runComposeUiTest {
        val container = testContainer(MockEngine { respond("{}", HttpStatusCode.OK) })
        try {
            setContent {
                TvViewport {
                    SettingsScreen(
                        container = container,
                        themeMode = ThemeMode.FEROCAST_DARK,
                        onThemeModeChange = {},
                        currentUser = MeResponse("admin", "admin"),
                        onLogout = {},
                        config = TV_CONFIG,
                    )
                }
            }

            onNodeWithText("Open admin settings").assertIsFocused()
            val initialHeader = onNodeWithText("Settings").getUnclippedBoundsInRoot()
            val forward = listOf("Change server", "Log out")
            onAllNodesWithText("Theme").assertCountEquals(0)
            forward.forEach { label ->
                pressTab()
                onNodeWithText(label).assertIsFocused()
            }
            forward.dropLast(1).reversed().plus("Open admin settings").forEach { label ->
                pressShiftTab()
                onNodeWithText(label).assertIsFocused()
            }

            assertEquals(initialHeader, onNodeWithText("Settings").getUnclippedBoundsInRoot())
        } finally {
            container.close()
        }
    }

    @Test
    fun settingsWithoutAdminStartsAtFirstControl() = runComposeUiTest {
        val container = testContainer(MockEngine { respond("{}", HttpStatusCode.OK) })
        try {
            setContent {
                TvViewport {
                    SettingsScreen(
                        container = container,
                        themeMode = ThemeMode.FEROCAST_DARK,
                        onThemeModeChange = {},
                        currentUser = MeResponse("user", "user"),
                        onLogout = {},
                        config = TV_CONFIG,
                    )
                }
            }

            onNodeWithText("Change server").assertIsFocused()
            onAllNodesWithText("Theme").assertCountEquals(0)
        } finally {
            container.close()
        }
    }

    @Test
    fun settingsDialogsRestoreTheirInvokingActions() = runComposeUiTest {
        val container = testContainer(MockEngine { respond("{}", HttpStatusCode.OK) })
        try {
            setContent {
                TvViewport {
                    SettingsScreen(
                        container = container,
                        themeMode = ThemeMode.FEROCAST_DARK,
                        onThemeModeChange = {},
                        currentUser = MeResponse("admin", "admin"),
                        onLogout = {},
                        config = TV_CONFIG,
                    )
                }
            }

            repeat(1) { pressTab() }
            onNodeWithText("Change server").assertIsFocused()
            pressCenter()
            onNodeWithText("Cancel").assertIsFocused()
            pressCenter("Cancel")
            onNodeWithText("Change server").assertIsFocused()

            pressTab()
            onNodeWithText("Log out").assertIsFocused()
            pressCenter()
            onNodeWithText("Cancel").assertIsFocused()
            pressCenter("Cancel")
            onNodeWithText("Log out").assertIsFocused()
        } finally {
            container.close()
        }
    }

    @Test
    fun settingsUpdateReplacementMovesFocusToNextNeighbour() = runComposeUiTest {
        Dispatchers.setMain(Dispatchers.Unconfined)
        val container = testContainer(MockEngine { respond("{}", HttpStatusCode.OK) })
        // v0.0.0 is never newer than the running build, so the check reports
        // UpToDate whatever version the app itself is stamped with.
        val releases = """
            [
              {"tag_name":"v0.0.0","draft":false,"prerelease":false,"body":"","assets":[]}
            ]
        """.trimIndent()
        val updateEngine = MockEngine {
            respond(releases, HttpStatusCode.OK, JSON_HEADERS)
        }
        updateEngine.config.dispatcher = Dispatchers.Unconfined
        val releaseApi = ReleaseApi(
            baseUrl = "https://api.github.test",
            httpClient = HttpClient(updateEngine) {
                install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            },
        )
        val updateViewModel = UpdateViewModel(
            repository = "test-app",
            checker = UpdateChecker(releaseApi, owner = "o", repository = "test-app"),
        )
        try {
            setContent {
                TvViewport {
                    SettingsScreen(
                        container = container,
                        themeMode = ThemeMode.FEROCAST_DARK,
                        onThemeModeChange = {},
                        currentUser = MeResponse("admin", "admin"),
                        onLogout = {},
                        updateViewModel = updateViewModel,
                        config = TV_CONFIG,
                    )
                }
            }

            repeat(2) { pressTab() }
            onNodeWithText("Check for updates").assertIsFocused()
            pressCenter()
            onNodeWithText("Log out").assertIsFocused()
            waitUntil(timeoutMillis = 5_000) { updateViewModel.state.value == UpdateUiState.UpToDate }
            waitForIdle()
            onNodeWithText("Check again").assertExists()
            pressShiftTab()
            onNodeWithText("Check again").assertIsFocused()
        } finally {
            updateViewModel.viewModelScope.cancel()
            releaseApi.close()
            container.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun detailsFocusPreservesHeroAndScrollsOnlyTheRequiredDistance() = runComposeUiTest {
        Dispatchers.setMain(Dispatchers.Unconfined)
        val json = Json { encodeDefaults = true }
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/tmdb/details" -> respond(
                    json.encodeToString(MediaDetails(id = 42, title = "Example", overview = "Overview")),
                    HttpStatusCode.OK,
                    JSON_HEADERS,
                )
                "/api/v1/media/by_tmdb" -> respond(
                    """{"error":"not found"}""",
                    HttpStatusCode.NotFound,
                    JSON_HEADERS,
                )
                else -> error("Unexpected ${request.url.encodedPath}")
            }
        }
        val container = testContainer(engine)
        val viewModel = MediaDetailViewModel(container, null, 42, "movie")
        try {
            setContent {
                TvViewport(viewportTag = "details") {
                    ProvideAppImageLoader(container) {
                        MediaDetailScreen(
                            viewModel = viewModel,
                            container = container,
                            onBack = {},
                            onPlay = { _, _, _ -> },
                            config = TV_CONFIG,
                        )
                    }
                }
            }

            onNodeWithContentDescription("Back").assertIsFocused()
            val viewport = onNodeWithTag("details").getUnclippedBoundsInRoot()
            val initialTitle = onNodeWithText("Example").getUnclippedBoundsInRoot()
            val initialAction = onNodeWithText("Add to library").getUnclippedBoundsInRoot()
            assertTrue(initialTitle.top >= viewport.top && initialTitle.bottom <= viewport.bottom)

            pressTab()
            onNodeWithContentDescription("Artwork for Example").assertIsFocused()

            pressTab()

            onNodeWithText("Add to library").assertIsFocused()
            val focusedTitle = onNodeWithText("Example").getUnclippedBoundsInRoot()
            val focusedAction = onNodeWithText("Add to library").getUnclippedBoundsInRoot()
            val requiredScroll = (initialAction.bottom - viewport.bottom).coerceAtLeast(0.dp)
            val actualScroll = initialTitle.top - focusedTitle.top
            assertEquals(requiredScroll.value, actualScroll.value, absoluteTolerance = 0.5f)
            assertTrue(focusedAction.top >= viewport.top && focusedAction.bottom <= viewport.bottom)
            assertTrue(focusedTitle.top >= viewport.top && focusedTitle.bottom <= viewport.bottom)
            val back = onNodeWithContentDescription("Back").getUnclippedBoundsInRoot()
            assertEquals(focusedAction.left.value, back.left.value, absoluteTolerance = 2.1f)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun detailsWithoutTorrentsDoesNotOfferPastingAndCanReachSearch() = runComposeUiTest {
        Dispatchers.setMain(Dispatchers.Unconfined)
        val json = Json { encodeDefaults = true }
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/tmdb/details" -> respond(
                    json.encodeToString(MediaDetails(id = 42, mediaType = "movie", title = "Example")),
                    HttpStatusCode.OK,
                    JSON_HEADERS,
                )
                "/api/v1/media/media-1" -> respond(
                    json.encodeToString(MediaItem(id = "media-1", tmdbId = 42, mediaType = "movie", title = "Example")),
                    HttpStatusCode.OK,
                    JSON_HEADERS,
                )
                else -> error("Unexpected ${request.url.encodedPath}")
            }
        }
        val container = testContainer(engine)
        val viewModel = MediaDetailViewModel(container, "media-1", 42, "movie")
        try {
            setContent {
                TvViewport(viewportTag = "details") {
                    ProvideAppImageLoader(container) {
                        MediaDetailScreen(
                            viewModel = viewModel,
                            container = container,
                            onBack = {},
                            onPlay = { _, _, _ -> },
                            config = TV_CONFIG,
                        )
                    }
                }
            }

            onNodeWithText("No linked torrents").assertExists()
            onNodeWithText("Link a torrent").assertDoesNotExist()
            onNodeWithText("Tags").assertDoesNotExist()
            repeat(3) { pressTab() }
            onNodeWithText("Release name").assertIsFocused()
            val viewport = onNodeWithTag("details").getUnclippedBoundsInRoot()
            val field = onNodeWithText("Release name").getUnclippedBoundsInRoot()
            assertTrue(field.top >= viewport.top && field.bottom <= viewport.bottom)
            pressTab()
            onNodeWithText("Search").assertIsFocused()
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun touchDetailsKeepsPasteLinkEntry() = runComposeUiTest {
        Dispatchers.setMain(Dispatchers.Unconfined)
        val json = Json { encodeDefaults = true }
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/tmdb/details" -> respond(
                    json.encodeToString(MediaDetails(id = 42, mediaType = "movie", title = "Example")),
                    HttpStatusCode.OK,
                    JSON_HEADERS,
                )
                "/api/v1/media/media-1" -> respond(
                    json.encodeToString(MediaItem(id = "media-1", tmdbId = 42, mediaType = "movie", title = "Example")),
                    HttpStatusCode.OK,
                    JSON_HEADERS,
                )
                else -> error("Unexpected ${request.url.encodedPath}")
            }
        }
        val container = testContainer(engine)
        val viewModel = MediaDetailViewModel(container, "media-1", 42, "movie")
        try {
            setContent {
                TvViewport(config = PlatformUiConfig()) {
                    ProvideAppImageLoader(container) {
                        MediaDetailScreen(
                            viewModel = viewModel,
                            container = container,
                            onBack = {},
                            onPlay = { _, _, _ -> },
                            config = PlatformUiConfig(),
                        )
                    }
                }
            }

            onNodeWithText("No linked torrents").assertExists()
            onNodeWithText("Link a torrent").assertExists()
            onNodeWithText("Edit tags").assertExists()
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun tvLoginFieldsAndActionsFitOnScreen() = runComposeUiTest {
        Dispatchers.setMain(Dispatchers.Unconfined)
        val engine = MockEngine {
            respond("""{"allow_signup":true}""", HttpStatusCode.OK, JSON_HEADERS)
        }
        val container = testContainer(engine)
        val viewModel = LoginViewModel(container)
        try {
            setContent {
                TvViewport(viewportTag = "login", height = 540.dp) {
                    LoginScreen(viewModel = viewModel, config = TV_CONFIG)
                }
            }

            val viewport = onNodeWithTag("login").getUnclippedBoundsInRoot()
            val title = onNodeWithText("Ferocast").getUnclippedBoundsInRoot()
            val server = onNodeWithText("Server URL").getUnclippedBoundsInRoot()
            val username = onNodeWithText("Username").getUnclippedBoundsInRoot()
            val password = onNodeWithText("Password").getUnclippedBoundsInRoot()
            val signUp = onNodeWithText("Sign up").getUnclippedBoundsInRoot()
            val signIn = onNodeWithText("Sign in").getUnclippedBoundsInRoot()
            listOf(title, server, username, password, signUp, signIn).forEach { bounds ->
                assertTrue(bounds.top >= viewport.top && bounds.bottom <= viewport.bottom)
            }
            onNodeWithText("Server URL").assertIsFocused()

            viewModel.login()
            waitForIdle()
            val error = onNodeWithText("Username and password required").getUnclippedBoundsInRoot()
            assertTrue(error.top >= viewport.top && error.bottom <= viewport.bottom)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
            Dispatchers.resetMain()
        }
    }

    @Composable
    private fun TvViewport(
        viewportTag: String? = null,
        height: Dp = 400.dp,
        config: PlatformUiConfig = TV_CONFIG,
        content: @Composable () -> Unit,
    ) {
        CompositionLocalProvider(LocalPlatformUiConfig provides config) {
            FerocastTheme(config = config, themeMode = ThemeMode.FEROCAST_DARK) {
                Box(
                    modifier = Modifier
                        .requiredSize(960.dp, height)
                        .then(if (viewportTag != null) Modifier.testTag(viewportTag) else Modifier),
                    contentAlignment = Alignment.TopStart,
                ) { content() }
            }
        }
    }

    private fun ComposeUiTest.pressTab() {
        onNode(isRoot()).performKeyInput { keyDown(Key.Tab); keyUp(Key.Tab) }
        waitForIdle()
    }

    private fun ComposeUiTest.pressShiftTab() {
        onNode(isRoot()).performKeyInput {
            keyDown(Key.ShiftLeft)
            keyDown(Key.Tab)
            keyUp(Key.Tab)
            keyUp(Key.ShiftLeft)
        }
        waitForIdle()
    }

    private fun ComposeUiTest.pressCenter(label: String? = null) {
        val target = if (label == null) onNode(isFocused()) else onNodeWithText(label)
        target.performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        waitForIdle()
    }

    private companion object {
        val TV_CONFIG = PlatformUiConfig(isTv = true)
        val JSON_HEADERS = headersOf(HttpHeaders.ContentType, "application/json")
    }
}
