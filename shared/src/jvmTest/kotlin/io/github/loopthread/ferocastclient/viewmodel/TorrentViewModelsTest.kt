package io.github.loopthread.ferocastclient.viewmodel

import androidx.lifecycle.viewModelScope
import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.storage.PlaybackProgressStorage
import io.github.loopthread.ferocastclient.data.storage.ServerUrlStore
import io.github.loopthread.ferocastclient.data.storage.TokenStore
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TorrentViewModelsTest {
    @Test
    fun dashboardDeduplicatesLoadsAndPrependsMappedContinueWatching() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val requests = mutableListOf<String>()
        val engine = MockEngine { request ->
            requests += request.url.encodedPath
            val body = if (request.url.encodedPath == "/api/v1/media/continue") {
                """[{"id":"library-1","tmdb_id":42,"media_type":"tv","title":"Continue this","overview":"Overview","poster":"poster","backdrop":"backdrop","year":"2026","rating":8.5}]"""
            } else {
                "[]"
            }
            respond(body, HttpStatusCode.OK, jsonHeaders)
        }
        val container = testContainer(engine)
        val viewModel = DashboardViewModel(container)
        try {
            viewModel.load()
            viewModel.load()
            runCurrent()
            assertEquals(7, requests.size, "requests=$requests state=${viewModel.state.value}")
            assertEquals(1, requests.count { it == "/api/v1/media/continue" }, "requests=$requests")
            advanceUntilIdle()

            val state = viewModel.state.value
            assertFalse(state.isLoading)
            assertNull(state.error)
            assertEquals("Continue Watching", state.rows.first().title)
            val item = state.rows.first().items.single()
            assertEquals(42L, item.id)
            assertEquals("Continue this", item.title)
            assertEquals("Overview", item.overview)
            assertEquals("poster", item.poster)
            assertEquals("backdrop", item.backdrop)
            assertEquals("2026", item.year)
            assertEquals(8.5, item.rating)
            assertEquals("tv", item.mediaType)
            // Empty categories are omitted rather than rendering a shelf of "Nothing here yet."
            assertEquals(listOf("Continue Watching"), state.rows.map { it.title })
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun dashboardFailureWithoutExceptionMessageShowsFriendlyError() {
        assertEquals(
            "Could not load your dashboard. Check your connection and try again.",
            dashboardErrorMessage(IllegalStateException()),
        )
        assertEquals("Server unavailable", dashboardErrorMessage(IllegalStateException("Server unavailable")))
    }

    @Test
    fun torrentsLoadMissingFilesLazilyAndDeduplicateTheRequest() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var listRequests = 0
        var fileRequests = 0
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/torrents" -> {
                    listRequests++
                    respond("""[{"hash":"hash","title":"No inline files","files":[]}]""", HttpStatusCode.OK, jsonHeaders)
                }
                "/api/v1/torrents/hash/files" -> {
                    fileRequests++
                    respond("""[{"id":3,"path":"movies/example.mkv","length":1000,"downloaded":10}]""", HttpStatusCode.OK, jsonHeaders)
                }
                else -> respondError(HttpStatusCode.NotFound)
            }
        }
        val container = testContainer(engine)
        val viewModel = TorrentsViewModel(container)
        try {
            viewModel.load()
            advanceUntilIdle()
            assertEquals(1, listRequests, "state=${viewModel.state.value}")
            assertEquals(0, fileRequests)

            viewModel.loadFiles("hash")
            viewModel.loadFiles("hash")
            runCurrent()
            assertEquals(1, fileRequests)
            advanceUntilIdle()

            val filesState = viewModel.state.value.filesByHash.getValue("hash")
            assertTrue(filesState.loaded)
            assertFalse(filesState.isLoading)
            assertNull(filesState.error)
            assertEquals(3, filesState.files.single().id)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun initialMetadataFailureDoesNotProceedToFiles() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var fileRequests = 0
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/torrents/hash" -> respond(
                    """{"error":"metadata unavailable"}""",
                    HttpStatusCode.InternalServerError,
                    jsonHeaders,
                )
                "/api/v1/torrents/hash/files" -> {
                    fileRequests++
                    respond("[]", HttpStatusCode.OK, jsonHeaders)
                }
                else -> respondError(HttpStatusCode.NotFound)
            }
        }
        val container = testContainer(engine)
        val viewModel = TorrentDetailViewModel(container, "hash")
        try {
            advanceUntilIdle()
            val state = viewModel.state.value
            assertFalse(state.isLoading, "state=$state")
            assertNull(state.torrent)
            assertTrue(state.files.isEmpty())
            assertNull(state.filesError)
            assertEquals("metadata unavailable", state.error)
            assertEquals(0, fileRequests)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun statsFailuresStayVisibleAndStaleUntilASuccessfulRetry() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var statsRequests = 0
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/torrents/hash" -> respond(
                    """{"hash":"hash","title":"Torrent","finished":true,"state":"seeding"}""",
                    HttpStatusCode.OK,
                    jsonHeaders,
                )
                "/api/v1/torrents/hash/files" -> respond("[]", HttpStatusCode.OK, jsonHeaders)
                "/api/v1/torrents/hash/stats" -> {
                    statsRequests++
                    when (statsRequests) {
                        1 -> respond(
                            """{"hash":"hash","state":"seeding","finished":true,"peers":7,"error":"disk warning"}""",
                            HttpStatusCode.OK,
                            jsonHeaders,
                        )
                        2 -> respond(
                            """{"error":"stats offline"}""",
                            HttpStatusCode.ServiceUnavailable,
                            jsonHeaders,
                        )
                        else -> respond(
                            """{"hash":"hash","state":"seeding","finished":true,"peers":9}""",
                            HttpStatusCode.OK,
                            jsonHeaders,
                        )
                    }
                }
                else -> respondError(HttpStatusCode.NotFound)
            }
        }
        val container = testContainer(engine)
        val viewModel = TorrentDetailViewModel(container, "hash")
        try {
            advanceUntilIdle()
            assertNotNull(viewModel.state.value.torrent)

            viewModel.refreshStats()
            assertEquals(7, viewModel.state.value.stats?.peers)
            assertEquals("disk warning", viewModel.state.value.statsError)
            assertFalse(viewModel.state.value.statsIsStale)

            viewModel.refreshStats()
            assertEquals(7, viewModel.state.value.stats?.peers)
            assertEquals("stats offline", viewModel.state.value.statsError)
            assertTrue(viewModel.state.value.statsIsStale)

            viewModel.refreshStats()
            assertEquals(9, viewModel.state.value.stats?.peers)
            assertNull(viewModel.state.value.statsError)
            assertFalse(viewModel.state.value.statsIsStale)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun addTorrentIsDeduplicatedWhilePendingAndMergesTheResponse() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var addRequests = 0
        val addGate = CompletableDeferred<Unit>()
        val engine = MockEngine { request ->
            when {
                request.method.value == "GET" && request.url.encodedPath == "/api/v1/torrents" ->
                    respond("[]", HttpStatusCode.OK, jsonHeaders)
                request.method.value == "POST" && request.url.encodedPath == "/api/v1/torrents" -> {
                    addRequests++
                    addGate.await()
                    respond("""{"hash":"added","title":"Added torrent","state":"queued"}""", HttpStatusCode.OK, jsonHeaders)
                }
                else -> respondError(HttpStatusCode.NotFound)
            }
        }
        val container = testContainer(engine)
        val viewModel = TorrentsViewModel(container)
        try {
            viewModel.load()
            advanceUntilIdle()
            val metadata = TorrentMetadataInput(title = "Added torrent", category = "movies")
            viewModel.addTorrent(" magnet:?xt=urn:btih:example ", metadata)
            viewModel.addTorrent("magnet:?xt=urn:btih:example", metadata)
            runCurrent()
            assertEquals(1, addRequests)
            assertEquals(TorrentMutationOperation.AddLink, viewModel.state.value.mutation.pendingOperation)
            addGate.complete(Unit)
            advanceUntilIdle()

            assertEquals("added", viewModel.state.value.torrents.single().hash)
            assertFalse(viewModel.state.value.mutation.isPending)
            assertNull(viewModel.state.value.mutation.error)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun failedAddRetainsAnOperationSpecificRetry() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var addRequests = 0
        val engine = MockEngine { request ->
            if (request.method.value == "POST" && request.url.encodedPath == "/api/v1/torrents") {
                addRequests++
                if (addRequests == 1) {
                    respond("""{"error":"already exists"}""", HttpStatusCode.Conflict, jsonHeaders)
                } else {
                    respond("""{"hash":"added","title":"Added torrent"}""", HttpStatusCode.OK, jsonHeaders)
                }
            } else {
                respond("[]", HttpStatusCode.OK, jsonHeaders)
            }
        }
        val container = testContainer(engine)
        val viewModel = TorrentsViewModel(container)
        try {
            viewModel.load()
            advanceUntilIdle()
            viewModel.addTorrent("magnet:?xt=urn:btih:example")
            advanceUntilIdle()
            assertEquals(TorrentMutationOperation.AddLink, viewModel.state.value.mutation.errorOperation)
            assertEquals("already exists", viewModel.state.value.mutation.error)
            assertTrue(viewModel.state.value.mutation.canRetry)

            viewModel.retryMutation()
            advanceUntilIdle()
            assertEquals(2, addRequests)
            assertEquals("added", viewModel.state.value.torrents.single().hash)
            assertNull(viewModel.state.value.mutation.error)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun updateAndDeleteUseDocumentedMethodsAndProtectPendingDeletes() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var patchRequests = 0
        var deleteRequests = 0
        val deleteGate = CompletableDeferred<Unit>()
        val engine = MockEngine { request ->
            when {
                request.method.value == "GET" && request.url.encodedPath == "/api/v1/torrents" -> respond(
                    """[{"hash":"hash","title":"Original"}]""",
                    HttpStatusCode.OK,
                    jsonHeaders,
                )
                request.method.value == "PATCH" && request.url.encodedPath == "/api/v1/torrents/hash" -> {
                    patchRequests++
                    respond("""{"hash":"hash","title":"Renamed","category":"movies"}""", HttpStatusCode.OK, jsonHeaders)
                }
                request.method.value == "DELETE" && request.url.encodedPath == "/api/v1/torrents/hash" -> {
                    deleteRequests++
                    deleteGate.await()
                    respond("", HttpStatusCode.NoContent)
                }
                else -> respondError(HttpStatusCode.NotFound)
            }
        }
        val container = testContainer(engine)
        val viewModel = TorrentsViewModel(container)
        try {
            viewModel.load()
            advanceUntilIdle()
            viewModel.updateTorrent("hash", TorrentMetadataInput(title = "Renamed", category = "movies"))
            advanceUntilIdle()
            assertEquals(1, patchRequests)
            assertEquals("Renamed", viewModel.state.value.torrents.single().title)

            viewModel.deleteTorrent("hash")
            viewModel.deleteTorrent("hash")
            runCurrent()
            assertEquals(1, deleteRequests)
            assertEquals(TorrentMutationOperation.Delete, viewModel.state.value.mutation.pendingOperation)
            deleteGate.complete(Unit)
            advanceUntilIdle()
            assertTrue(viewModel.state.value.torrents.isEmpty())
            assertNull(viewModel.state.value.mutation.error)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun uploadValidatesTheFileThenUsesTheMultipartEndpoint() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var uploadRequests = 0
        val engine = MockEngine { request ->
            when {
                request.method.value == "GET" && request.url.encodedPath == "/api/v1/torrents" ->
                    respond("[]", HttpStatusCode.OK, jsonHeaders)
                request.method.value == "POST" && request.url.encodedPath == "/api/v1/torrents/upload" -> {
                    uploadRequests++
                    respond("""{"hash":"uploaded","title":"Uploaded torrent"}""", HttpStatusCode.OK, jsonHeaders)
                }
                else -> respondError(HttpStatusCode.NotFound)
            }
        }
        val container = testContainer(engine)
        val viewModel = TorrentsViewModel(container)
        try {
            viewModel.load()
            advanceUntilIdle()
            viewModel.uploadTorrent(TorrentUploadRequest("not-a-torrent.txt", byteArrayOf(1)))
            assertEquals(0, uploadRequests)
            assertEquals(TorrentMutationOperation.Upload, viewModel.state.value.mutation.errorOperation)
            assertFalse(viewModel.state.value.mutation.canRetry)

            viewModel.uploadTorrent(
                TorrentUploadRequest(
                    fileName = "example.torrent",
                    fileBytes = byteArrayOf(1, 2, 3),
                    metadata = TorrentMetadataInput(title = "Uploaded torrent"),
                ),
            )
            advanceUntilIdle()
            assertEquals(1, uploadRequests)
            assertEquals("uploaded", viewModel.state.value.torrents.single().hash)
            assertNull(viewModel.state.value.mutation.error)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun detailMetadataUpdateAndDeleteExposeCompletionState() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var patchRequests = 0
        var deleteRequests = 0
        val engine = MockEngine { request ->
            when {
                request.method.value == "GET" && request.url.encodedPath == "/api/v1/torrents/hash" -> respond(
                    """{"hash":"hash","title":"Original"}""",
                    HttpStatusCode.OK,
                    jsonHeaders,
                )
                request.method.value == "GET" && request.url.encodedPath == "/api/v1/torrents/hash/files" ->
                    respond("[]", HttpStatusCode.OK, jsonHeaders)
                request.method.value == "PATCH" && request.url.encodedPath == "/api/v1/torrents/hash" -> {
                    patchRequests++
                    respond("""{"hash":"hash","title":"Renamed"}""", HttpStatusCode.OK, jsonHeaders)
                }
                request.method.value == "DELETE" && request.url.encodedPath == "/api/v1/torrents/hash" -> {
                    deleteRequests++
                    respond("", HttpStatusCode.NoContent)
                }
                else -> respondError(HttpStatusCode.NotFound)
            }
        }
        val container = testContainer(engine)
        val viewModel = TorrentDetailViewModel(container, "hash")
        try {
            advanceUntilIdle()
            viewModel.updateTorrent(TorrentMetadataInput(title = "Renamed"))
            advanceUntilIdle()
            assertEquals(1, patchRequests)
            assertEquals("Renamed", viewModel.state.value.torrent?.title)

            viewModel.deleteTorrent()
            advanceUntilIdle()
            assertEquals(1, deleteRequests)
            assertNull(viewModel.state.value.torrent)
            assertTrue(viewModel.state.value.deleted)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
            Dispatchers.resetMain()
        }
    }

    private fun testContainer(engine: MockEngine): AppContainer {
        // Keep MockEngine work on the test coroutine so runCurrent/advanceUntilIdle are deterministic.
        engine.config.dispatcher = Dispatchers.Unconfined
        return AppContainer(
            tokenStorage = object : TokenStore {
                override fun getToken(): String? = "test-token"
                override fun setToken(token: String?) = Unit
            },
            serverUrlStorage = object : ServerUrlStore {
                override fun getServerUrl(): String = "https://example.test"
                override fun setServerUrl(url: String) = Unit
            },
            httpClient = HttpClient(engine) {
                install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; isLenient = true }) }
            },
            progressStorage = object : PlaybackProgressStorage {
                private var value: String? = null
                override fun read(): String? = value
                override fun write(value: String?) { this.value = value }
            },
        )
    }

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")
}
