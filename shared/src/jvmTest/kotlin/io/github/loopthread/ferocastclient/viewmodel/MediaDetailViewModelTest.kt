package io.github.loopthread.ferocastclient.viewmodel

import androidx.lifecycle.viewModelScope
import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.model.FileInfo
import io.github.loopthread.ferocastclient.data.model.MediaDetails
import io.github.loopthread.ferocastclient.data.model.MediaItem
import io.github.loopthread.ferocastclient.data.model.TorrentInfo
import io.github.loopthread.ferocastclient.data.model.TorrentStats
import io.github.loopthread.ferocastclient.data.model.TorznabResult
import io.github.loopthread.ferocastclient.data.storage.PlaybackProgressStorage
import io.github.loopthread.ferocastclient.data.storage.ServerUrlStore
import io.github.loopthread.ferocastclient.data.storage.TokenStore
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MediaDetailViewModelTest {
    @Test
    fun mediaByTmdbServerErrorIsUnknownNotAbsentAndBlocksMutations() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var membershipStatus = HttpStatusCode.InternalServerError
        var createRequests = 0
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/tmdb/details" -> json(MediaDetails(id = 42, mediaType = "movie", title = "Example"))
                "/api/v1/media/by_tmdb" -> {
                    if (membershipStatus == HttpStatusCode.InternalServerError) {
                        errorJson("membership unavailable", membershipStatus)
                    } else {
                        errorJson("not found", membershipStatus)
                    }
                }
                "/api/v1/media" -> {
                    createRequests++
                    json(mediaItem())
                }
                else -> unexpected(request.url.encodedPath)
            }
        }
        val container = testContainer(engine)
        val viewModel = MediaDetailViewModel(container, null, 42, "movie")
        try {
            advanceUntilIdle()

            assertEquals(MediaMembership.UNKNOWN, viewModel.state.value.membership)
            assertEquals("membership unavailable", viewModel.state.value.membershipError)
            assertNotNull(viewModel.state.value.details)
            assertFalse(viewModel.state.value.inLibrary)
            assertFalse(viewModel.state.value.canAdd)
            assertFalse(viewModel.state.value.canLink)
            assertNull(viewModel.state.value.loadError)

            viewModel.addToLibrary()
            viewModel.linkResult("magnet:?xt=urn:btih:example")
            runCurrent()
            assertEquals(0, createRequests)
            assertEquals(MediaMembership.UNKNOWN, viewModel.state.value.membership)

            membershipStatus = HttpStatusCode.NotFound
            viewModel.retryMembership()
            advanceUntilIdle()

            assertEquals(MediaMembership.NOT_IN_LIBRARY, viewModel.state.value.membership)
            assertNull(viewModel.state.value.membershipError)
            assertTrue(viewModel.state.value.canAdd)
            assertTrue(viewModel.state.value.canLink)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun cancelledMembershipCheckRemainsUnknown() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/tmdb/details" -> json(MediaDetails(id = 42, mediaType = "movie", title = "Example"))
                "/api/v1/media/by_tmdb" -> throw CancellationException("cancelled lookup")
                else -> unexpected(request.url.encodedPath)
            }
        }
        val container = testContainer(engine)
        val viewModel = MediaDetailViewModel(container, null, 42, "movie")
        try {
            advanceUntilIdle()

            assertEquals(MediaMembership.UNKNOWN, viewModel.state.value.membership)
            assertTrue(viewModel.state.value.membershipError.orEmpty().contains("cancelled"))
            assertFalse(viewModel.state.value.canAdd)
            assertFalse(viewModel.state.value.canLink)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun duplicateUnlinkAndConflictingMutationsIssueOneRequest() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val unlinkStarted = CompletableDeferred<Unit>()
        val releaseUnlink = CompletableDeferred<Unit>()
        var unlinkRequests = 0
        var mediaRequests = 0
        var otherMutations = 0
        var failUnlink = true
        val engine = MockEngine { request ->
            when {
                request.url.encodedPath == "/api/v1/tmdb/details" ->
                    json(MediaDetails(id = 42, mediaType = "movie", title = "Example"))
                request.url.encodedPath == "/api/v1/media/media-1" && request.method.value == "GET" -> {
                    mediaRequests++
                    json(mediaItem(torrents = listOf(torrent())))
                }
                request.url.encodedPath == "/api/v1/media/media-1/torrents/hash-1" -> {
                    unlinkRequests++
                    unlinkStarted.complete(Unit)
                    releaseUnlink.await()
                    if (failUnlink) {
                        errorJson("unlink failed", HttpStatusCode.InternalServerError)
                    } else {
                        respond("", HttpStatusCode.NoContent)
                    }
                }
                request.method.value == "POST" || request.method.value == "PUT" ||
                    request.method.value == "DELETE" -> {
                    otherMutations++
                    respond("", HttpStatusCode.NoContent)
                }
                else -> unexpected(request.url.encodedPath)
            }
        }
        val container = testContainer(engine)
        val viewModel = MediaDetailViewModel(container, "media-1", 42, "movie")
        try {
            advanceUntilIdle()

            viewModel.unlink("hash-1")
            assertTrue(viewModel.state.value.pendingUnlinks.contains("hash-1"))
            assertTrue(viewModel.state.value.isMutating)

            viewModel.unlink("hash-1")
            viewModel.saveTags()
            viewModel.removeFromLibrary()
            viewModel.onLinkInputChange("magnet:?xt=urn:btih:other")
            viewModel.linkTorrent()
            runCurrent()
            unlinkStarted.await()

            assertEquals(1, unlinkRequests)
            assertEquals(0, otherMutations)
            assertEquals(setOf("hash-1"), viewModel.state.value.pendingUnlinks)

            releaseUnlink.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, unlinkRequests)
            assertEquals(1, mediaRequests)
            assertTrue(viewModel.state.value.pendingUnlinks.isEmpty())
            assertEquals("hash-1", viewModel.state.value.libraryItem?.linkedTorrents?.single()?.hash)
            assertEquals("unlink failed", viewModel.state.value.unlinkErrors["hash-1"])
            assertNull(viewModel.state.value.loadError)

            failUnlink = false
            viewModel.unlink("hash-1")
            advanceUntilIdle()

            assertEquals(2, unlinkRequests)
            assertEquals(1, mediaRequests)
            assertTrue(viewModel.state.value.libraryItem?.linkedTorrents.isNullOrEmpty())
            assertNull(viewModel.state.value.unlinkErrors["hash-1"])
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun tagFailureKeepsInputAndSuccessStateForRetry() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val saveStarted = CompletableDeferred<Unit>()
        val releaseSave = CompletableDeferred<Unit>()
        var saveRequests = 0
        var failSave = true
        val engine = MockEngine { request ->
            when {
                request.url.encodedPath == "/api/v1/tmdb/details" ->
                    json(MediaDetails(id = 42, mediaType = "movie", title = "Example"))
                request.url.encodedPath == "/api/v1/media/media-1" && request.method.value == "GET" ->
                    json(mediaItem())
                request.url.encodedPath == "/api/v1/media/media-1" && request.method.value == "PUT" -> {
                    saveRequests++
                    if (saveRequests == 1) {
                        saveStarted.complete(Unit)
                        releaseSave.await()
                    }
                    if (failSave) {
                        errorJson("tag save failed", HttpStatusCode.InternalServerError)
                    } else {
                        json(mediaItem(tags = "new, tags"))
                    }
                }
                else -> unexpected(request.url.encodedPath)
            }
        }
        val container = testContainer(engine)
        val viewModel = MediaDetailViewModel(container, "media-1", 42, "movie")
        try {
            advanceUntilIdle()
            viewModel.beginTagEdit()
            viewModel.onTagInputChange("new, tags")

            viewModel.saveTags()
            assertTrue(viewModel.state.value.isSavingTags)
            assertFalse(viewModel.state.value.tagSaved)
            assertEquals("new, tags", viewModel.state.value.tagInput)
            viewModel.saveTags()
            runCurrent()
            saveStarted.await()
            assertEquals(1, saveRequests)

            releaseSave.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, saveRequests)
            assertFalse(viewModel.state.value.isSavingTags)
            assertFalse(viewModel.state.value.tagSaved)
            assertEquals("new, tags", viewModel.state.value.tagInput)
            assertEquals("drama", viewModel.state.value.libraryItem?.tags)
            assertEquals("tag save failed", viewModel.state.value.tagError)
            assertNull(viewModel.state.value.loadError)

            failSave = false

            viewModel.saveTags()
            advanceUntilIdle()

            assertEquals(2, saveRequests)
            assertTrue(viewModel.state.value.tagSaved)
            assertNull(viewModel.state.value.tagError)
            assertEquals("new, tags", viewModel.state.value.libraryItem?.tags)

            viewModel.saveTags()
            runCurrent()
            assertEquals(2, saveRequests)

            viewModel.beginTagEdit()
            assertFalse(viewModel.state.value.tagSaved)
            assertEquals("new, tags", viewModel.state.value.tagInput)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun editingTorznabQueryCancelsAndClearsStaleResultsAndErrors() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val oldSearchStarted = CompletableDeferred<Unit>()
        val releaseOldSearch = CompletableDeferred<Unit>()
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/tmdb/details" -> json(MediaDetails(id = 42, mediaType = "movie", title = "Example"))
                "/api/v1/media/by_tmdb" -> respond("null", HttpStatusCode.OK, jsonHeaders)
                "/api/v1/torznab/search" -> when (request.url.parameters["query"]) {
                    "Example Movie" -> {
                        oldSearchStarted.complete(Unit)
                        releaseOldSearch.await()
                        json(listOf(TorznabResult("Old result", "magnet:old", "indexer")))
                    }
                    "New query" -> errorJson("search failed", HttpStatusCode.InternalServerError)
                    else -> json(emptyList<TorznabResult>())
                }
                else -> unexpected(request.url.encodedPath)
            }
        }
        val container = testContainer(engine)
        val viewModel = MediaDetailViewModel(container, null, 42, "movie")
        try {
            advanceUntilIdle()
            viewModel.onSearchQueryChange("  Example \n Movie  ")
            viewModel.runSearch()
            assertEquals("Example Movie", viewModel.state.value.searchQuery)
            runCurrent()
            oldSearchStarted.await()

            viewModel.onSearchQueryChange("New query")
            assertFalse(viewModel.state.value.searching)
            assertFalse(viewModel.state.value.searched)
            assertTrue(viewModel.state.value.searchResults.isEmpty())
            assertNull(viewModel.state.value.searchError)

            releaseOldSearch.complete(Unit)
            advanceUntilIdle()
            assertEquals("New query", viewModel.state.value.searchQuery)
            assertTrue(viewModel.state.value.searchResults.isEmpty())
            assertNull(viewModel.state.value.searchError)

            viewModel.runSearch()
            advanceUntilIdle()
            assertEquals("search failed", viewModel.state.value.searchError)

            viewModel.onSearchQueryChange("Another query")
            assertNull(viewModel.state.value.searchError)
            assertFalse(viewModel.state.value.searched)
            assertTrue(viewModel.state.value.searchResults.isEmpty())
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun searchResultsAreSortedBySeedersThenPeersAcrossIndexers() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/tmdb/details" -> json(MediaDetails(id = 42, mediaType = "movie", title = "Example"))
                "/api/v1/media/by_tmdb" -> respond("null", HttpStatusCode.OK, jsonHeaders)
                "/api/v1/torznab/search" -> json(
                    listOf(
                        TorznabResult("Low from A", "magnet:a1", "A", peers = 40, seeders = 2, size = 900),
                        TorznabResult("High from B", "magnet:b1", "B", peers = 10, seeders = 50, size = 100),
                        TorznabResult("Peer tie B", "magnet:b2", "B", peers = 30, seeders = 5, size = 200),
                        TorznabResult("Peer tie A", "magnet:a2", "A", peers = 30, seeders = 5, size = 400),
                        TorznabResult("No counts", "magnet:c1", "C"),
                    )
                )
                else -> unexpected(request.url.encodedPath)
            }
        }
        val container = testContainer(engine)
        val viewModel = MediaDetailViewModel(container, null, 42, "movie")
        try {
            advanceUntilIdle()
            viewModel.onSearchQueryChange("Example")
            viewModel.runSearch()
            advanceUntilIdle()

            assertEquals(
                listOf("High from B", "Peer tie A", "Peer tie B", "Low from A", "No counts"),
                viewModel.state.value.searchResults.map { it.title },
            )
            assertNull(viewModel.state.value.searchError)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun failedLinkRefreshRetriesRefreshWithoutRelinking() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var linkRequests = 0
        var mediaRequests = 0
        val engine = MockEngine { request ->
            when {
                request.url.encodedPath == "/api/v1/tmdb/details" ->
                    json(MediaDetails(id = 42, mediaType = "movie", title = "Example"))
                request.url.encodedPath == "/api/v1/media/media-1" && request.method.value == "GET" -> {
                    mediaRequests++
                    if (mediaRequests == 1) {
                        json(mediaItem())
                    } else if (mediaRequests == 2) {
                        errorJson("refresh failed", HttpStatusCode.InternalServerError)
                    } else {
                        json(mediaItem(torrents = listOf(torrent())))
                    }
                }
                request.url.encodedPath == "/api/v1/media/media-1/torrents" -> {
                    linkRequests++
                    respond("""{"hash":"hash-1"}""", HttpStatusCode.OK, jsonHeaders)
                }
                else -> unexpected(request.url.encodedPath)
            }
        }
        val container = testContainer(engine)
        val viewModel = MediaDetailViewModel(container, "media-1", 42, "movie")
        try {
            advanceUntilIdle()
            viewModel.onLinkInputChange("magnet:?xt=urn:btih:example")
            viewModel.linkTorrent()
            advanceUntilIdle()

            assertEquals(1, linkRequests)
            assertTrue(viewModel.state.value.linkNeedsRefresh)
            assertEquals("refresh failed", viewModel.state.value.linkError)
            assertEquals("magnet:?xt=urn:btih:example", viewModel.state.value.linkInput)
            assertNull(viewModel.state.value.loadError)
            assertFalse(viewModel.state.value.canLink)
            assertFalse(viewModel.state.value.canLinkInput)
            assertTrue(viewModel.state.value.canRetryLink)

            viewModel.linkTorrent()
            runCurrent()
            assertEquals(1, linkRequests)

            viewModel.retryLink()
            advanceUntilIdle()

            assertEquals(1, linkRequests)
            assertEquals(3, mediaRequests)
            assertFalse(viewModel.state.value.linkNeedsRefresh)
            assertNull(viewModel.state.value.linkError)
            assertEquals("hash-1", viewModel.state.value.libraryItem?.linkedTorrents?.single()?.hash)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun visibleStatsPollingPreservesEditorsAndSurfacesFailures() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var statsRequests = 0
        var failStats = false
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/tmdb/details" -> json(MediaDetails(id = 42, mediaType = "movie", title = "Example"))
                "/api/v1/media/media-1" -> json(mediaItem(torrents = listOf(torrent())))
                "/api/v1/torrents/hash-1/stats" -> {
                    statsRequests++
                    if (failStats) {
                        errorJson("stats unavailable", HttpStatusCode.InternalServerError)
                    } else {
                        json(
                            TorrentStats(
                                hash = "hash-1",
                                downloaded = 750,
                                total = 1_000,
                                progress = 75.0,
                                error = "torrent reported an error",
                            ),
                        )
                    }
                }
                else -> unexpected(request.url.encodedPath)
            }
        }
        val container = testContainer(engine)
        val viewModel = MediaDetailViewModel(container, "media-1", 42, "movie")
        try {
            advanceUntilIdle()
            viewModel.beginTagEdit()
            viewModel.onTagInputChange("keep, editor")
            viewModel.toggleTorrent("hash-1")

            viewModel.setScreenVisible(true)
            runCurrent()

            assertEquals(1, statsRequests)
            assertEquals(750L, viewModel.state.value.torrentStats["hash-1"]?.downloaded)
            assertEquals("torrent reported an error", viewModel.state.value.torrentStats["hash-1"]?.error)
            assertEquals("keep, editor", viewModel.state.value.tagInput)
            assertTrue("hash-1" in viewModel.state.value.expanded)

            failStats = true
            advanceTimeBy(8_000)
            runCurrent()

            assertEquals(2, statsRequests)
            assertEquals("stats unavailable", viewModel.state.value.statsErrors["hash-1"])
            assertTrue("hash-1" in viewModel.state.value.staleTorrents)
            assertEquals(750L, viewModel.state.value.torrentStats["hash-1"]?.downloaded)
            assertEquals("keep, editor", viewModel.state.value.tagInput)

            viewModel.setScreenVisible(false)
            advanceTimeBy(16_000)
            runCurrent()
            assertEquals(2, statsRequests)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
            Dispatchers.resetMain()
        }
    }

    private fun testContainer(engine: MockEngine): AppContainer {
        // Keep MockEngine work on the test coroutine so advanceUntilIdle/runCurrent are deterministic.
        engine.config.dispatcher = Dispatchers.Unconfined
        return AppContainer(
            tokenStorage = FakeTokenStore(),
            serverUrlStorage = FakeServerUrlStore(),
            progressStorage = FakeProgressStorage(),
            httpClient = HttpClient(engine) {
                install(ContentNegotiation) {
                    json(Json { ignoreUnknownKeys = true; isLenient = true })
                }
            },
        )
    }

    private fun mediaItem(tags: String = "drama", torrents: List<TorrentInfo> = emptyList()): MediaItem = MediaItem(
        id = "media-1",
        tmdbId = 42,
        mediaType = "movie",
        title = "Example",
        tags = tags,
        linkedTorrents = torrents,
    )

    private fun torrent(): TorrentInfo = TorrentInfo(
        hash = "hash-1",
        title = "Example torrent",
        size = 1_000,
        downloaded = 500,
        files = listOf(FileInfo(id = 3, path = "Example.mp4", length = 1_000, downloaded = 500)),
    )

    private val testJson = Json { encodeDefaults = true }
    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")

    private inline fun <reified T> MockRequestHandleScope.json(value: T) =
        respond(testJson.encodeToString(value), HttpStatusCode.OK, jsonHeaders)

    private fun MockRequestHandleScope.errorJson(message: String, status: HttpStatusCode) =
        respond("""{"error":"$message"}""", status, jsonHeaders)

    private fun unexpected(path: String): Nothing = error("Unexpected request: $path")

    private class FakeTokenStore : TokenStore {
        override fun getToken(): String? = "test-token"
        override fun setToken(token: String?) = Unit
    }

    private class FakeServerUrlStore : ServerUrlStore {
        override fun getServerUrl(): String? = "https://example.test"
        override fun setServerUrl(url: String) = Unit
    }

    private class FakeProgressStorage : PlaybackProgressStorage {
        private var value: String? = null
        override fun read(): String? = value
        override fun write(value: String?) {
            this.value = value
        }
    }
}
