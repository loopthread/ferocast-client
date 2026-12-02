package io.github.loopthread.ferocastclient.viewmodel

import androidx.lifecycle.viewModelScope
import io.github.loopthread.ferocastclient.data.model.AppSettings
import io.github.loopthread.ferocastclient.data.model.TMDBConfig
import io.github.loopthread.ferocastclient.data.model.TorznabConfig
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AdminSettingsViewModelTest {
    @Test
    fun resourceLoadErrorsAndRetriesStayIndependent() = runMainTest {
        var failSettings = true
        var failTmdb = true
        var failUsers = true
        val gets = mutableMapOf<String, Int>()
        val mutations = mutableListOf<String>()
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            if (request.method.value != "GET") mutations += "${request.method.value} $path"
            when (path) {
                "/api/v1/settings" -> {
                    gets[path] = (gets[path] ?: 0) + 1
                    if (failSettings) {
                        respond("""{"error":"settings unavailable"}""", HttpStatusCode.ServiceUnavailable, jsonHeaders)
                    } else {
                        respond(settingsJson, HttpStatusCode.OK, jsonHeaders)
                    }
                }
                "/api/v1/tmdb/settings" -> {
                    gets[path] = (gets[path] ?: 0) + 1
                    if (failTmdb) {
                        respond("""{"error":"tmdb unavailable"}""", HttpStatusCode.ServiceUnavailable, jsonHeaders)
                    } else {
                        respond(tmdbJson, HttpStatusCode.OK, jsonHeaders)
                    }
                }
                "/api/v1/auth/users" -> {
                    gets[path] = (gets[path] ?: 0) + 1
                    if (failUsers) {
                        respond("""{"error":"users unavailable"}""", HttpStatusCode.ServiceUnavailable, jsonHeaders)
                    } else {
                        respond(usersJson, HttpStatusCode.OK, jsonHeaders)
                    }
                }
                else -> respond("{}", HttpStatusCode.NotFound, jsonHeaders)
            }
        }
        val container = testContainer(engine)
        val viewModel = AdminSettingsViewModel(container, "admin")
        try {
            advanceUntilIdle()
            val failed = viewModel.state.value
            assertEquals("settings unavailable", failed.settingsError)
            assertEquals("tmdb unavailable", failed.tmdbError)
            assertEquals("users unavailable", failed.usersError)
            assertFalse(failed.settingsLoaded)
            assertFalse(failed.tmdbLoaded)
            assertFalse(failed.usersLoaded)

            failSettings = false
            viewModel.loadAppSettings()
            advanceUntilIdle()
            val settingsRetried = viewModel.state.value
            assertTrue(settingsRetried.settingsLoaded)
            assertNull(settingsRetried.settingsError)
            assertEquals("tmdb unavailable", settingsRetried.tmdbError)
            assertEquals("users unavailable", settingsRetried.usersError)
            assertEquals(1, gets["/api/v1/tmdb/settings"])
            assertEquals(1, gets["/api/v1/auth/users"])

            failTmdb = false
            failUsers = false
            viewModel.loadTmdbSettings()
            viewModel.loadUsers()
            advanceUntilIdle()
            val allLoaded = viewModel.state.value
            assertTrue(allLoaded.tmdbLoaded)
            assertTrue(allLoaded.usersLoaded)
            assertNull(allLoaded.tmdbError)
            assertNull(allLoaded.usersError)
            assertEquals(listOf("admin", "viewer"), allLoaded.users.map { it.username })
            assertEquals(2, gets["/api/v1/settings"])
            assertEquals(2, gets["/api/v1/tmdb/settings"])
            assertEquals(2, gets["/api/v1/auth/users"])
            assertTrue(mutations.isEmpty(), "Load retries issued mutations: $mutations")
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
        }
    }

    @Test
    fun settingsSaveSerializesEveryFieldAndPreservesUnrelatedDrafts() = runMainTest {
        var savedRequest: AppSettings? = null
        var userLoads = 0
        val engine = MockEngine { request ->
            when (request.method.value to request.url.encodedPath) {
                "GET" to "/api/v1/settings" -> respond(settingsJson, HttpStatusCode.OK, jsonHeaders)
                "GET" to "/api/v1/tmdb/settings" -> respond(tmdbJson, HttpStatusCode.OK, jsonHeaders)
                "GET" to "/api/v1/auth/users" -> {
                    userLoads++
                    respond(usersJson, HttpStatusCode.OK, jsonHeaders)
                }
                "PUT" to "/api/v1/settings" -> {
                    val text = (request.body as TextContent).text
                    savedRequest = Json.decodeFromString(AppSettings.serializer(), text)
                    respond(text, HttpStatusCode.OK, jsonHeaders)
                }
                else -> respond("{}", HttpStatusCode.NotFound, jsonHeaders)
            }
        }
        val container = testContainer(engine)
        val viewModel = AdminSettingsViewModel(container, "admin")
        try {
            advanceUntilIdle()
            val initial = viewModel.state.value.settingsDraft
            assertEquals(2, initial.torznab.size)
            val editedId = initial.torznab[0].id
            val removedId = initial.torznab[1].id
            viewModel.updateAppSettings {
                it.copy(
                    allowSignup = true,
                    proxyMode = "all",
                    proxyUrl = " http://proxy.test:8080 ",
                    httpsEnabled = true,
                    httpsPort = "8443",
                    httpsCertPath = " /tls/cert.pem ",
                    httpsKeyPath = " /tls/key.pem ",
                    httpsRedirectHttp = true,
                    httpsKeepMediaHttp = true,
                    cacheUseDisk = false,
                    cacheSizeMb = "2048",
                )
            }
            viewModel.updateTorznab(editedId) {
                it.copy(
                    host = " https://indexer.test/api ",
                    key = " indexer-key ",
                    name = " Edited indexer ",
                    categories = " 2000,5000 ",
                    catType = " movies ",
                )
            }
            viewModel.removeTorznab(removedId)
            viewModel.addTorznab()
            val added = viewModel.state.value.settingsDraft.torznab.last()
            viewModel.updateTorznab(added.id) {
                TorznabConfig(host = "https://second.test", key = "second-key", name = "Second")
            }
            viewModel.updateTmdb {
                it.copy(apiKey = "unsaved-tmdb-key", apiUrl = "https://tmdb.test", imageUrl = "https://img.test", cacheHours = "12")
            }

            viewModel.loadUsers()
            advanceUntilIdle()
            assertEquals(2, userLoads)
            assertTrue(viewModel.state.value.settingsDirty)
            assertEquals(" http://proxy.test:8080 ", viewModel.state.value.settingsDraft.proxyUrl)
            assertEquals(" Edited indexer ", viewModel.state.value.settingsDraft.torznab.first().config.name)
            assertEquals("unsaved-tmdb-key", viewModel.state.value.tmdbDraft.apiKey)

            viewModel.saveAppSettings()
            viewModel.saveAppSettings()
            advanceUntilIdle()
            val sent = assertNotNull(savedRequest)
            assertTrue(sent.allowSignup)
            assertEquals("all", sent.proxy.mode)
            assertEquals("http://proxy.test:8080", sent.proxy.url)
            assertTrue(sent.https.enabled)
            assertEquals(8443, sent.https.port)
            assertEquals("/tls/cert.pem", sent.https.certPath)
            assertEquals("/tls/key.pem", sent.https.keyPath)
            assertTrue(sent.https.redirectHttp)
            assertTrue(sent.https.keepMediaHttp)
            assertFalse(sent.cache.useDisk)
            assertEquals(2048L, sent.cache.sizeMb)
            assertEquals(2, sent.torznabUrls.size)
            assertEquals("Edited indexer", sent.torznabUrls[0].name)
            assertEquals("https://indexer.test/api", sent.torznabUrls[0].host)
            assertEquals("indexer-key", sent.torznabUrls[0].key)
            assertEquals("2000,5000", sent.torznabUrls[0].categories)
            assertEquals("movies", sent.torznabUrls[0].catType)
            assertEquals("Second", sent.torznabUrls[1].name)
            assertEquals("server-tmdb-key", sent.tmdb.apiKey, "App save must not publish the separate TMDB draft")
            assertEquals("Server settings saved", viewModel.state.value.settingsFeedback)
            assertFalse(viewModel.state.value.settingsDirty)
            assertTrue(viewModel.state.value.tmdbDirty)
            assertEquals("unsaved-tmdb-key", viewModel.state.value.tmdbDraft.apiKey)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
        }
    }

    @Test
    fun userDeleteBlocksCurrentAccountAndDeduplicatesPendingDeletes() = runMainTest {
        var deleteRequests = 0
        val deleteGate = CompletableDeferred<Unit>()
        val engine = MockEngine { request ->
            when (request.method.value to request.url.encodedPath) {
                "GET" to "/api/v1/settings" -> respond(settingsJson, HttpStatusCode.OK, jsonHeaders)
                "GET" to "/api/v1/tmdb/settings" -> respond(tmdbJson, HttpStatusCode.OK, jsonHeaders)
                "GET" to "/api/v1/auth/users" -> respond(usersJson, HttpStatusCode.OK, jsonHeaders)
                "DELETE" to "/api/v1/auth/users/viewer" -> {
                    deleteRequests++
                    deleteGate.await()
                    respond("", HttpStatusCode.NoContent)
                }
                else -> respond("{}", HttpStatusCode.NotFound, jsonHeaders)
            }
        }
        val container = testContainer(engine)
        val viewModel = AdminSettingsViewModel(container, "admin")
        try {
            advanceUntilIdle()
            assertFalse(viewModel.canDeleteUser("admin"))
            assertFalse(viewModel.requestUserDelete("ADMIN"))
            viewModel.deleteUser("admin")
            runCurrent()
            assertEquals(0, deleteRequests)
            assertEquals("You cannot delete the account you are signed in as", viewModel.state.value.deleteUserError?.message)

            assertTrue(viewModel.requestUserDelete("viewer"))
            viewModel.deleteUser("viewer")
            viewModel.deleteUser("viewer")
            runCurrent()
            assertEquals(1, deleteRequests)
            assertEquals("viewer", viewModel.state.value.deleteUserPending)
            assertFalse(viewModel.canDeleteUser("admin"))
            deleteGate.complete(Unit)
            advanceUntilIdle()
            assertEquals(listOf("admin"), viewModel.state.value.users.map { it.username })
            assertNull(viewModel.state.value.deleteUserPending)
            assertNull(viewModel.state.value.deleteUserError)
            assertEquals("User viewer deleted", viewModel.state.value.deleteUserFeedback)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
        }
    }

    @Test
    fun userAddGuardsDuplicatesAndPendingRequests() = runMainTest {
        var addRequests = 0
        val addGate = CompletableDeferred<Unit>()
        val engine = MockEngine { request ->
            when (request.method.value to request.url.encodedPath) {
                "GET" to "/api/v1/settings" -> respond(settingsJson, HttpStatusCode.OK, jsonHeaders)
                "GET" to "/api/v1/tmdb/settings" -> respond(tmdbJson, HttpStatusCode.OK, jsonHeaders)
                "GET" to "/api/v1/auth/users" -> respond(usersJson, HttpStatusCode.OK, jsonHeaders)
                "POST" to "/api/v1/auth/users" -> {
                    addRequests++
                    addGate.await()
                    respond("""{"username":"new-user"}""", HttpStatusCode.Created, jsonHeaders)
                }
                else -> respond("{}", HttpStatusCode.NotFound, jsonHeaders)
            }
        }
        val container = testContainer(engine)
        val viewModel = AdminSettingsViewModel(container, "admin")
        try {
            advanceUntilIdle()
            viewModel.onNewUsernameChange(" ADMIN ")
            viewModel.onNewPasswordChange("secret")
            assertFalse(viewModel.state.value.canAddUser)
            viewModel.addUser()
            runCurrent()
            assertEquals(0, addRequests)
            assertEquals("That username already exists", viewModel.state.value.addUserError)

            viewModel.onNewUsernameChange("new-user")
            viewModel.addUser()
            viewModel.addUser()
            runCurrent()
            assertEquals(1, addRequests)
            assertTrue(viewModel.state.value.addUserPending)
            addGate.complete(Unit)
            advanceUntilIdle()
            assertEquals(listOf("admin", "viewer", "new-user"), viewModel.state.value.users.map { it.username })
            assertEquals("", viewModel.state.value.newUsername)
            assertEquals("", viewModel.state.value.newPassword)
            assertEquals("User new-user added", viewModel.state.value.addUserFeedback)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
        }
    }

    @Test
    fun torznabTestUsesTheEditedIndexerAndScopesPendingAndErrorState() = runMainTest {
        var testRequests = 0
        var failTest = false
        var testedConfig: TorznabConfig? = null
        val testGate = CompletableDeferred<Unit>()
        val engine = MockEngine { request ->
            when (request.method.value to request.url.encodedPath) {
                "GET" to "/api/v1/settings" -> respond(settingsJson, HttpStatusCode.OK, jsonHeaders)
                "GET" to "/api/v1/tmdb/settings" -> respond(tmdbJson, HttpStatusCode.OK, jsonHeaders)
                "GET" to "/api/v1/auth/users" -> respond(usersJson, HttpStatusCode.OK, jsonHeaders)
                "POST" to "/api/v1/torznab/test" -> {
                    testRequests++
                    testedConfig = Json.decodeFromString(TorznabConfig.serializer(), (request.body as TextContent).text)
                    testGate.await()
                    if (failTest) {
                        respond("""{"error":"indexer unavailable"}""", HttpStatusCode.BadGateway, jsonHeaders)
                    } else {
                        respond("", HttpStatusCode.OK)
                    }
                }
                else -> respond("{}", HttpStatusCode.NotFound, jsonHeaders)
            }
        }
        val container = testContainer(engine)
        val viewModel = AdminSettingsViewModel(container, "admin")
        try {
            advanceUntilIdle()
            val id = viewModel.state.value.settingsDraft.torznab.first().id
            viewModel.updateTorznab(id) { it.copy(host = "https://edited.test/api", key = "edited-key") }
            viewModel.testTorznab(id)
            viewModel.testTorznab(id)
            runCurrent()
            assertEquals(1, testRequests)
            assertEquals("https://edited.test/api", testedConfig?.host)
            assertEquals("edited-key", testedConfig?.key)
            assertTrue(viewModel.state.value.torznabTests.getValue(id).pending)
            assertFalse(viewModel.state.value.canSaveSettings)
            testGate.complete(Unit)
            advanceUntilIdle()
            assertTrue(viewModel.state.value.torznabTests.getValue(id).succeeded)
            assertTrue(viewModel.state.value.canSaveSettings)

            viewModel.updateTorznab(id) { it.copy(key = "next-key") }
            assertFalse(viewModel.state.value.torznabTests.containsKey(id))
            failTest = true
            viewModel.testTorznab(id)
            advanceUntilIdle()
            val failure = viewModel.state.value.torznabTests.getValue(id)
            assertFalse(failure.pending)
            assertFalse(failure.succeeded)
            assertEquals("Test failed: indexer unavailable", failure.error)
            assertNull(viewModel.state.value.settingsSaveError)
            assertNull(viewModel.state.value.settingsError)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
        }
    }

    @Test
    fun tmdbSaveAndCacheClearHaveSeparatePendingGuardsAndFeedback() = runMainTest {
        var saveRequests = 0
        var clearRequests = 0
        var savedConfig: TMDBConfig? = null
        val saveGate = CompletableDeferred<Unit>()
        val clearGate = CompletableDeferred<Unit>()
        val engine = MockEngine { request ->
            when (request.method.value to request.url.encodedPath) {
                "GET" to "/api/v1/settings" -> respond(settingsJson, HttpStatusCode.OK, jsonHeaders)
                "GET" to "/api/v1/tmdb/settings" -> respond(tmdbJson, HttpStatusCode.OK, jsonHeaders)
                "GET" to "/api/v1/auth/users" -> respond(usersJson, HttpStatusCode.OK, jsonHeaders)
                "PUT" to "/api/v1/tmdb/settings" -> {
                    saveRequests++
                    val text = (request.body as TextContent).text
                    savedConfig = Json.decodeFromString(TMDBConfig.serializer(), text)
                    saveGate.await()
                    respond(text, HttpStatusCode.OK, jsonHeaders)
                }
                "DELETE" to "/api/v1/tmdb/cache" -> {
                    clearRequests++
                    clearGate.await()
                    respond("", HttpStatusCode.NoContent)
                }
                else -> respond("{}", HttpStatusCode.NotFound, jsonHeaders)
            }
        }
        val container = testContainer(engine)
        val viewModel = AdminSettingsViewModel(container, "admin")
        try {
            advanceUntilIdle()
            viewModel.updateAppSettings { it.copy(allowSignup = true) }
            viewModel.updateTmdb {
                it.copy(apiKey = "new-key", apiUrl = "https://tmdb.test", imageUrl = "https://images.test", cacheHours = "24")
            }
            viewModel.saveTmdbSettings()
            viewModel.saveTmdbSettings()
            runCurrent()
            assertEquals(1, saveRequests)
            assertTrue(viewModel.state.value.tmdbSaving)
            assertFalse(viewModel.state.value.canClearTmdbCache)
            saveGate.complete(Unit)
            advanceUntilIdle()
            val saved = assertNotNull(savedConfig)
            assertEquals("new-key", saved.apiKey)
            assertEquals("https://tmdb.test", saved.apiUrl)
            assertEquals("https://images.test", saved.imageUrl)
            assertEquals(24L, saved.cacheHours)
            assertEquals("TMDB settings saved", viewModel.state.value.tmdbSaveFeedback)
            assertTrue(viewModel.state.value.settingsDirty)
            assertTrue(viewModel.state.value.settingsDraft.allowSignup)

            viewModel.clearTmdbCache()
            viewModel.clearTmdbCache()
            runCurrent()
            assertEquals(1, clearRequests)
            assertTrue(viewModel.state.value.tmdbClearingCache)
            assertFalse(viewModel.state.value.canSaveTmdb)
            clearGate.complete(Unit)
            advanceUntilIdle()
            assertEquals("TMDB cache cleared", viewModel.state.value.tmdbCacheFeedback)
            assertEquals("new-key", viewModel.state.value.tmdbDraft.apiKey)
            assertNull(viewModel.state.value.tmdbCacheError)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
        }
    }

    private companion object {
        val jsonHeaders = headersOf("Content-Type", "application/json")
        const val tmdbJson = """{"api_key":"server-tmdb-key","api_url":"https://api.tmdb.test","image_url":"https://image.tmdb.test","cache_hours":168}"""
        const val usersJson = """[{"username":"admin"},{"username":"viewer"}]"""
        val settingsJson = """
            {
              "allow_signup": false,
              "torznab_urls": [
                {"host":"https://first.test/api","key":"first-key","name":"First","categories":"2000","cat_type":"movies"},
                {"host":"https://remove.test/api","key":"remove-key","name":"Remove","categories":"5000","cat_type":"tv"}
              ],
              "tmdb": {"api_key":"server-tmdb-key","api_url":"https://api.tmdb.test","image_url":"https://image.tmdb.test","cache_hours":168}
            }
        """.trimIndent()
    }
}
