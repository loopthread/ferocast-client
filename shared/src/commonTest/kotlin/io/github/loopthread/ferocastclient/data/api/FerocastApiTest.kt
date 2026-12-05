package io.github.loopthread.ferocastclient.data.api

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.pluginOrNull
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.github.loopthread.ferocastclient.data.model.AddTorrentRequest
import io.github.loopthread.ferocastclient.data.model.AppSettings
import io.github.loopthread.ferocastclient.data.model.PasswordRequest
import io.github.loopthread.ferocastclient.data.model.TMDBConfig
import io.github.loopthread.ferocastclient.data.model.TorznabConfig
import io.github.loopthread.ferocastclient.data.model.UpdateTorrentRequest
import io.github.loopthread.ferocastclient.data.model.UserRequest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class FerocastApiTest {
    @Test
    fun defaultClientInstallsJsonContentNegotiation() {
        val api = FerocastApi({ "https://example.test" }, { null })
        try {
            assertNotNull(api.client.pluginOrNull(ContentNegotiation))
        } finally {
            api.close()
        }
    }

    @Test
    fun mediaUrlsEncodeReservedCharactersInTokens() {
        val token = "a+b/c=d&e?f#g%h"
        val api = FerocastApi({ "https://example.test/" }, { token })
        try {
            val encoded = "a%2Bb%2Fc%3Dd%26e%3Ff%23g%25h"
            assertEquals("https://example.test/stream/abc/2?token=$encoded", api.streamUrl("abc", 2))
            assertEquals("https://example.test/subs/abc/2?track=3&token=$encoded", api.subtitleUrl("abc", 2, 3))
            assertEquals("https://example.test/playlist/all.m3u?token=$encoded", api.playlistUrl())
            assertEquals("https://example.test/playlist/all.m3u", api.playlistUrl(tokenQuery = false))
        } finally {
            api.close()
        }
    }

    @Test
    fun late401FromOldTokenDoesNotExpireNewSession() = kotlinx.coroutines.test.runTest {
        var unauthorized = false
        val engine = MockEngine { respondError(HttpStatusCode.Unauthorized) }
        val api = FerocastApi(
            baseUrlProvider = { "https://example.test" },
            tokenProvider = { "new-token" },
            onUnauthorized = { unauthorized = true },
            httpClient = mockClient(engine),
        )
        try {
            assertFailsWith<ApiException> { api.logout("old-token") }
            assertFalse(unauthorized)
        } finally {
            api.close()
        }
    }

    @Test
    fun matching401ExpiresSessionButWrongPasswordDoesNot() = kotlinx.coroutines.test.runTest {
        var unauthorized = 0
        val engine = MockEngine {
            respond("""{"error":"denied"}""", HttpStatusCode.Unauthorized, headers = io.ktor.http.headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val api = FerocastApi(
            baseUrlProvider = { "https://example.test" },
            tokenProvider = { "current-token" },
            onUnauthorized = { unauthorized++ },
            httpClient = mockClient(engine),
        )
        try {
            assertFailsWith<ApiException> { api.me() }
            assertEquals(1, unauthorized)
            assertFailsWith<ApiException> { api.login("user", "wrong") }
            assertEquals(1, unauthorized)
        } finally {
            api.close()
        }
    }

    @Test
    fun streamPreflight401ExpiresCurrentSession() = kotlinx.coroutines.test.runTest {
        var unauthorized = false
        val engine = MockEngine { respondError(HttpStatusCode.Unauthorized) }
        val api = FerocastApi(
            baseUrlProvider = { "https://example.test" },
            tokenProvider = { "current-token" },
            onUnauthorized = { unauthorized = true },
            httpClient = mockClient(engine),
        )
        try {
            assertFailsWith<ApiException> { api.checkStreamAccess("hash", 1) }
            assertTrue(unauthorized)
        } finally {
            api.close()
        }
    }

    @Test
    fun documentedTorrentMutationsUseAuthenticatedEndpoints() = kotlinx.coroutines.test.runTest {
        val requests = mutableListOf<String>()
        val engine = MockEngine { request ->
            requests += "${request.method.value} ${request.url.encodedPath}"
            val body = if (request.method.value == "DELETE") "" else """{"hash":"abc","title":"Example"}"""
            respond(
                body,
                if (request.method.value == "DELETE") HttpStatusCode.NoContent else HttpStatusCode.OK,
                headers = io.ktor.http.headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val api = FerocastApi(
            baseUrlProvider = { "https://example.test" },
            tokenProvider = { "token" },
            httpClient = mockClient(engine),
        )
        try {
            assertEquals("abc", api.addTorrent(AddTorrentRequest(link = "magnet:?xt=abc")).hash)
            assertEquals("abc", api.updateTorrent("abc", UpdateTorrentRequest(title = "Renamed")).hash)
            api.deleteTorrent("abc")
            assertEquals(
                listOf(
                    "POST /api/v1/torrents",
                    "PATCH /api/v1/torrents/abc",
                    "DELETE /api/v1/torrents/abc",
                ),
                requests,
            )
        } finally {
            api.close()
        }
    }

    @Test
    fun verifiedAdminEndpointsUseThePublishedSchemas() = kotlinx.coroutines.test.runTest {
        val requests = mutableListOf<String>()
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            requests += "${request.method.value} $path"
            when {
                path == "/api/v1/auth/users" && request.method.value == "GET" ->
                    respond("""[{"username":"admin"}]""", HttpStatusCode.OK, jsonHeaders)
                path == "/api/v1/auth/users" && request.method.value == "POST" ->
                    respond("""{"username":"new-user"}""", HttpStatusCode.Created, jsonHeaders)
                path.startsWith("/api/v1/auth/users/") && request.method.value == "DELETE" ->
                    respond("", HttpStatusCode.NoContent)
                path == "/api/v1/settings" && request.method.value == "GET" ->
                    respond("""{"allow_signup":true,"tmdb":{"cache_hours":12}}""", HttpStatusCode.OK, jsonHeaders)
                path == "/api/v1/settings" && request.method.value == "PUT" ->
                    respond("""{"allow_signup":false,"tmdb":{"cache_hours":24}}""", HttpStatusCode.OK, jsonHeaders)
                path == "/api/v1/tmdb/settings" && request.method.value == "GET" ->
                    respond("""{"api_key":"key","cache_hours":48}""", HttpStatusCode.OK, jsonHeaders)
                path == "/api/v1/tmdb/settings" && request.method.value == "PUT" ->
                    respond("""{"api_key":"updated","cache_hours":72}""", HttpStatusCode.OK, jsonHeaders)
                path == "/api/v1/tmdb/cache" && request.method.value == "DELETE" ->
                    respond("", HttpStatusCode.NoContent)
                path == "/api/v1/torznab/test" && request.method.value == "POST" ->
                    respond("", HttpStatusCode.OK)
                path == "/api/v1/auth/password" && request.method.value == "PUT" ->
                    respond("", HttpStatusCode.NoContent)
                else -> respondError(HttpStatusCode.NotFound)
            }
        }
        val api = FerocastApi(
            baseUrlProvider = { "https://example.test" },
            tokenProvider = { "token" },
            httpClient = mockClient(engine),
        )
        try {
            assertEquals("admin", api.listUsers().single().username)
            assertEquals("new-user", api.addUser(UserRequest("new-user", "password")).username)
            api.deleteUser("a/b")
            assertEquals(12L, api.appSettings().tmdb.cacheHours)
            assertEquals(24L, api.updateAppSettings(AppSettings()).tmdb.cacheHours)
            assertEquals(48L, api.tmdbSettings().cacheHours)
            assertEquals(72L, api.updateTmdbSettings(TMDBConfig(cacheHours = 72)).cacheHours)
            api.clearTmdbCache()
            api.testTorznab(TorznabConfig(host = "https://indexer.test"))
            api.changePassword(PasswordRequest("old", "new"))
            assertEquals(
                listOf(
                    "GET /api/v1/auth/users",
                    "POST /api/v1/auth/users",
                    "DELETE /api/v1/auth/users/a%2Fb",
                    "GET /api/v1/settings",
                    "PUT /api/v1/settings",
                    "GET /api/v1/tmdb/settings",
                    "PUT /api/v1/tmdb/settings",
                    "DELETE /api/v1/tmdb/cache",
                    "POST /api/v1/torznab/test",
                    "PUT /api/v1/auth/password",
                ),
                requests,
            )
            assertTrue(Json.encodeToString(TMDBConfig(cacheHours = 0)).contains("\"cache_hours\":0"))
        } finally {
            api.close()
        }
    }

    @Test
    fun mintedStreamUrlsAreShortLivedInsteadOfBearerUrls() = kotlinx.coroutines.test.runTest {
        val requests = mutableListOf<String>()
        val engine = MockEngine { request ->
            requests += "${request.method.value} ${request.url.encodedPath}"
            respond(
                """{"url":"/stream/hash/4?token=short-lived","expires_in_secs":60}""",
                HttpStatusCode.OK,
                jsonHeaders,
            )
        }
        val api = FerocastApi(
            baseUrlProvider = { "https://example.test" },
            tokenProvider = { "long-lived-bearer" },
            httpClient = mockClient(engine),
        )
        try {
            val ticket = api.mintStreamToken("hash", 4)
            assertEquals(60L, ticket.expiresInSecs)
            assertEquals("https://example.test/stream/hash/4?token=short-lived", api.mintStreamUrl("hash", 4))
            assertEquals(listOf("POST /api/v1/stream-tokens", "POST /api/v1/stream-tokens"), requests)
        } finally {
            api.close()
        }
    }

    @Test
    fun healthDecodesApiVersion() = kotlinx.coroutines.test.runTest {
        val engine = MockEngine {
            respond(
                """{"status":"ok","name":"ferocast","api_version":"1.4.0"}""",
                HttpStatusCode.OK,
                jsonHeaders,
            )
        }
        val api = FerocastApi(
            baseUrlProvider = { "https://example.test" },
            tokenProvider = { null },
            httpClient = mockClient(engine),
        )
        try {
            assertEquals("1.4.0", api.health().apiVersion)
        } finally {
            api.close()
        }
    }

    private val jsonHeaders = io.ktor.http.headersOf(HttpHeaders.ContentType, "application/json")

    private fun mockClient(engine: MockEngine): HttpClient = HttpClient(engine) {
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; isLenient = true }) }
    }

    @Test
    fun missingTokenDoesNotAddQueryParameters() {
        val api = FerocastApi({ "https://example.test" }, { null })
        try {
            assertEquals("https://example.test/stream/abc/2", api.streamUrl("abc", 2))
            assertEquals("https://example.test/subs/abc/2?track=3", api.subtitleUrl("abc", 2, 3))
            assertTrue(api.playlistUrl().endsWith("/playlist/all.m3u"))
        } finally {
            api.close()
        }
    }
}
