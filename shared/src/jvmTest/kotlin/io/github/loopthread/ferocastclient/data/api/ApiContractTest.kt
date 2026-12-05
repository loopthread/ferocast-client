package io.github.loopthread.ferocastclient.data.api

import io.github.loopthread.ferocastclient.data.model.AddTorrentRequest
import io.github.loopthread.ferocastclient.data.model.AppSettings
import io.github.loopthread.ferocastclient.data.model.AuthOptions
import io.github.loopthread.ferocastclient.data.model.AuthResponse
import io.github.loopthread.ferocastclient.data.model.CacheSettings
import io.github.loopthread.ferocastclient.data.model.CastMember
import io.github.loopthread.ferocastclient.data.model.CreateMediaRequest
import io.github.loopthread.ferocastclient.data.model.FileInfo
import io.github.loopthread.ferocastclient.data.model.Health
import io.github.loopthread.ferocastclient.data.model.HttpsSettings
import io.github.loopthread.ferocastclient.data.model.LinkTorrentRequest
import io.github.loopthread.ferocastclient.data.model.LoginRequest
import io.github.loopthread.ferocastclient.data.model.MeResponse
import io.github.loopthread.ferocastclient.data.model.MediaDetails
import io.github.loopthread.ferocastclient.data.model.MediaItem
import io.github.loopthread.ferocastclient.data.model.MediaSearchResult
import io.github.loopthread.ferocastclient.data.model.PasswordRequest
import io.github.loopthread.ferocastclient.data.model.ProxySettings
import io.github.loopthread.ferocastclient.data.model.SignupRequest
import io.github.loopthread.ferocastclient.data.model.StreamTokenRequest
import io.github.loopthread.ferocastclient.data.model.StreamTokenResponse
import io.github.loopthread.ferocastclient.data.model.TMDBConfig
import io.github.loopthread.ferocastclient.data.model.TorrentInfo
import io.github.loopthread.ferocastclient.data.model.TorrentStats
import io.github.loopthread.ferocastclient.data.model.TorznabConfig
import io.github.loopthread.ferocastclient.data.model.TorznabResult
import io.github.loopthread.ferocastclient.data.model.UpdateMediaRequest
import io.github.loopthread.ferocastclient.data.model.UpdateTorrentRequest
import io.github.loopthread.ferocastclient.data.model.UserRequest
import io.github.loopthread.ferocastclient.data.model.UserView
import io.github.loopthread.ferocastclient.data.model.ViewedEntry
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Fails when the hand-written client drifts from the pinned server contract in
 * `contract/openapi.json`. Update the contract with `scripts/update-contract.sh`
 * and review the JSON diff before changing any expectation here.
 */
class ApiContractTest {
    private val contract: JsonObject by lazy {
        Json.parseToJsonElement(contractFile().readText()).jsonObject
    }

    @Test
    fun supportedMajorMatchesPinnedContract() {
        val version = contract["info"]!!.jsonObject["version"]!!.jsonPrimitive.content
        assertEquals(
            ApiContract.SUPPORTED_MAJOR,
            ApiContract.majorOf(version),
            "Bump ApiContract.SUPPORTED_MAJOR or re-pin contract/openapi.json",
        )
    }

    @Test
    fun sourceNoteMatchesPinnedContract() {
        val source = contractFile().parentFile.resolve("SOURCE.md")
        assertTrue(source.isFile, "Missing contract/SOURCE.md")
        val text = source.readText()
        val version = contract["info"]!!.jsonObject["version"]!!.jsonPrimitive.content
        assertTrue(text.contains("API version: $version"), "contract/SOURCE.md has a stale API version")
        assertTrue(Regex("""Pinned ref: \S+""").containsMatchIn(text), "contract/SOURCE.md has no pinned ref")
    }

    @Test
    fun versionCompatibilityPolicy() {
        assertTrue(ApiContract.isCompatible(""))
        assertTrue(ApiContract.isCompatible("1"))
        assertTrue(ApiContract.isCompatible("1.4.0"))
        assertFalse(ApiContract.isCompatible("2.0.0"))
        assertFalse(ApiContract.isCompatible("not-a-version"))
        assertNull(ApiContract.majorOf(""))
        assertEquals(1, ApiContract.majorOf("1.4.0"))
        assertEquals(2, ApiContract.majorOf("2"))
    }

    @Test
    fun everyClientRouteExistsInPinnedContract() = runTest {
        val recorded = mutableListOf<Pair<String, String>>()
        val engine = MockEngine { request ->
            recorded += request.method.value.lowercase() to request.url.encodedPath
            respondFor(request)
        }
        val api = FerocastApi(
            baseUrlProvider = { "https://example.test" },
            tokenProvider = { "token" },
            httpClient = HttpClient(engine) {
                install(ContentNegotiation) {
                    json(Json { ignoreUnknownKeys = true; isLenient = true })
                }
            },
        )
        try {
            exerciseEveryNetworkMethod(api)
            recorded += "get" to Url(api.streamUrl("abc", 0)).encodedPath
            recorded += "get" to Url(api.subtitleUrl("abc", 0, 0)).encodedPath
            recorded += "get" to Url(api.playlistUrl()).encodedPath
            recorded += "get" to Url(api.playlistUrl("abc")).encodedPath
        } finally {
            api.close()
        }

        assertEquals(
            publicSuspendMethods(),
            exercisedMethodNames,
            "Add the new FerocastApi method to ApiContractTest so its route is checked",
        )
        assertEquals(
            publicUrlBuilderMethods(),
            urlBuilderMethodNames,
            "Add the new FerocastApi URL builder to ApiContractTest so its route is checked",
        )

        val operations = specOperations()
        recorded.forEach { (method, path) ->
            assertTrue(
                operations.any { (specMethod, template) -> specMethod == method && matchesPath(template, path) },
                "Client calls $method $path but no matching operation exists in contract/openapi.json",
            )
        }
    }

    @Test
    fun clientDtosOnlyUseFieldsPresentInPinnedContract() {
        val schemas = contract["components"]!!.jsonObject["schemas"]!!.jsonObject
        contractModels().forEach { (schemaName, serializer) ->
            val schema = schemas[schemaName]?.jsonObject
                ?: fail("Contract is missing schema $schemaName")
            val properties = schema["properties"]?.jsonObject?.keys ?: emptySet()
            val descriptor = serializer.descriptor
            repeat(descriptor.elementsCount) { index ->
                val element = descriptor.getElementName(index)
                assertTrue(
                    element in properties,
                    "Client model $schemaName uses '$element', but contract/openapi.json does not define it",
                )
            }
        }
    }

    private suspend fun exerciseEveryNetworkMethod(api: FerocastApi) {
        api.authOptions()
        api.login("user", "password")
        api.signup("user", "password")
        api.changePassword(PasswordRequest("old", "new"))
        api.me()
        api.listUsers()
        api.addUser(UserRequest("new", "password"))
        api.deleteUser("a/b")
        api.logout("token")
        api.listTorrents(limit = 1, offset = 0)
        api.addTorrent(AddTorrentRequest(link = "magnet:?xt=abc"))
        api.uploadTorrent("example.torrent", byteArrayOf(1, 2, 3), title = "Example")
        api.updateTorrent("abc", UpdateTorrentRequest(title = "Example"))
        api.deleteTorrent("abc")
        api.getTorrent("abc")
        api.torrentStats("abc")
        api.torrentFiles("abc")
        api.health()
        api.appSettings()
        api.updateAppSettings(AppSettings())
        api.tmdbSettings()
        api.updateTmdbSettings(TMDBConfig())
        api.clearTmdbCache()
        api.listMedia(search = "x", tag = "t", sort = "s", limit = 1, offset = 0)
        api.getMedia("id")
        api.createMedia(CreateMediaRequest(tmdbId = 1, mediaType = "movie", title = "Example"))
        api.updateMedia("id", UpdateMediaRequest(title = "Example"))
        api.deleteMedia("id")
        api.linkTorrent("id", LinkTorrentRequest(link = "magnet:?xt=abc"))
        api.unlinkTorrent("id", "abc")
        api.mediaByTmdb("query", "movie")
        api.continueWatching()
        api.tmdbSearch("query")
        api.tmdbTrending()
        api.tmdbPopular()
        api.tmdbTopRated()
        api.tmdbNowPlaying()
        api.tmdbUpcoming()
        api.tmdbAiringToday()
        api.tmdbOnTheAir()
        api.tmdbDetails(1)
        api.listSubtitles("abc", 0)
        api.getSubtitleTrack("abc", 0, track = 1)
        api.checkStreamAccess("abc", 0)
        api.markViewed(ViewedEntry("abc", 0, 1.0))
        api.listViewed("abc")
        api.torznabSearch("query")
        api.testTorznab(TorznabConfig(host = "https://indexer.test"))
        api.mintStreamToken("abc", 0)
        api.mintStreamUrl("abc", 0)
    }

    private fun specOperations(): Set<Pair<String, String>> =
        buildSet {
            contract["paths"]!!.jsonObject.forEach { (path, item) ->
                item.jsonObject.keys
                    .filter { it.lowercase() in HTTP_METHODS }
                    .forEach { add(it.lowercase() to path) }
            }
        }

    /** Matches OpenAPI path templates, including `{*path}` catch-all segments. */
    private fun matchesPath(template: String, actual: String): Boolean {
        if (template == actual) return true
        val templateSegments = template.trim('/').split('/')
        val actualSegments = actual.trim('/').split('/')
        var templateIndex = 0
        var actualIndex = 0
        while (templateIndex < templateSegments.size) {
            val segment = templateSegments[templateIndex]
            if (segment.startsWith("{*") && segment.endsWith("}")) return true
            if (actualIndex >= actualSegments.size) return false
            val matches = (segment.startsWith("{") && segment.endsWith("}")) ||
                segment == actualSegments[actualIndex]
            if (!matches) return false
            templateIndex++
            actualIndex++
        }
        return actualIndex == actualSegments.size
    }

    private fun publicSuspendMethods(): Set<String> =
        FerocastApi::class.java.declaredMethods
            .filter { Modifier.isPublic(it.modifiers) && !it.isSynthetic }
            .filter { it.parameterTypes.lastOrNull()?.name == "kotlin.coroutines.Continuation" }
            .map { it.name }
            .toSet()

    private fun publicUrlBuilderMethods(): Set<String> =
        FerocastApi::class.java.declaredMethods
            .filter { Modifier.isPublic(it.modifiers) && !it.isSynthetic }
            .filter { it.parameterTypes.lastOrNull()?.name != "kotlin.coroutines.Continuation" }
            .filter { it.returnType == String::class.java }
            .map { it.name }
            .toSet()

    private fun contractModels(): List<Pair<String, KSerializer<*>>> = listOf(
        "AddTorrentRequest" to AddTorrentRequest.serializer(),
        "AppSettings" to AppSettings.serializer(),
        "AuthOptions" to AuthOptions.serializer(),
        "AuthResp" to AuthResponse.serializer(),
        "CacheSettings" to CacheSettings.serializer(),
        "CastMember" to CastMember.serializer(),
        "CreateMediaReq" to CreateMediaRequest.serializer(),
        "FileInfo" to FileInfo.serializer(),
        "Health" to Health.serializer(),
        "HttpsSettings" to HttpsSettings.serializer(),
        "LinkTorrentRequest" to LinkTorrentRequest.serializer(),
        "LoginReq" to LoginRequest.serializer(),
        "MeResponse" to MeResponse.serializer(),
        "MediaDetails" to MediaDetails.serializer(),
        "MediaItem" to MediaItem.serializer(),
        "MediaSearchResult" to MediaSearchResult.serializer(),
        "PasswordReq" to PasswordRequest.serializer(),
        "ProxySettings" to ProxySettings.serializer(),
        "SignupReq" to SignupRequest.serializer(),
        "StreamTokenReq" to StreamTokenRequest.serializer(),
        "StreamTokenResp" to StreamTokenResponse.serializer(),
        "TMDBConfig" to TMDBConfig.serializer(),
        "TorrentInfo" to TorrentInfo.serializer(),
        "TorrentStats" to TorrentStats.serializer(),
        "TorznabConfig" to TorznabConfig.serializer(),
        "TorznabResult" to TorznabResult.serializer(),
        "UpdateMediaReq" to UpdateMediaRequest.serializer(),
        "UpdateTorrentRequest" to UpdateTorrentRequest.serializer(),
        "UserReq" to UserRequest.serializer(),
        "UserView" to UserView.serializer(),
        "ViewedEntry" to ViewedEntry.serializer(),
    )

    private fun MockRequestHandleScope.respondFor(request: HttpRequestData) = when {
        request.url.encodedPath == "/health" ->
            json("""{"status":"ok","name":"ferocast","api_version":"1.0.0"}""")
        request.url.encodedPath == "/api/v1/auth/options" -> json("""{"allow_signup":true}""")
        request.url.encodedPath.startsWith("/api/v1/auth/login") ||
            request.url.encodedPath.startsWith("/api/v1/auth/signup") ->
            json("""{"token":"issued-token","username":"user","role":"admin"}""")
        request.url.encodedPath == "/api/v1/auth/me" -> json("""{"username":"user","role":"admin"}""")
        request.url.encodedPath == "/api/v1/auth/users" && request.method.value == "GET" ->
            json("""[{"username":"admin"}]""")
        request.url.encodedPath == "/api/v1/auth/users" && request.method.value == "POST" ->
            json("""{"username":"new-user"}""", HttpStatusCode.Created)
        request.url.encodedPath.startsWith("/api/v1/auth/users/") ->
            respond("", HttpStatusCode.NoContent)
        request.url.encodedPath == "/api/v1/auth/logout" -> respond("", HttpStatusCode.NoContent)
        request.url.encodedPath == "/api/v1/auth/password" -> respond("", HttpStatusCode.NoContent)
        request.url.encodedPath == "/api/v1/torrents" && request.method.value == "GET" ->
            json("[$TORRENT]")
        request.url.encodedPath == "/api/v1/torrents" && request.method.value == "POST" -> json(TORRENT)
        request.url.encodedPath == "/api/v1/torrents/upload" -> json(TORRENT)
        request.url.encodedPath.endsWith("/stats") -> json(TORRENT_STATS)
        request.url.encodedPath.endsWith("/files") ->
            json("""[{"id":0,"path":"example.mkv","length":1}]""")
        request.url.encodedPath.startsWith("/api/v1/torrents/") && request.method.value == "DELETE" ->
            respond("", HttpStatusCode.NoContent)
        request.url.encodedPath.startsWith("/api/v1/torrents/") -> json(TORRENT)
        request.url.encodedPath == "/api/v1/settings" -> json(SETTINGS)
        request.url.encodedPath == "/api/v1/tmdb/settings" -> json(TMDB_CONFIG)
        request.url.encodedPath == "/api/v1/tmdb/cache" -> respond("", HttpStatusCode.NoContent)
        request.url.encodedPath == "/api/v1/media/by_tmdb" -> json(MEDIA)
        request.url.encodedPath == "/api/v1/media/continue" -> json("[$MEDIA]")
        request.url.encodedPath == "/api/v1/media" && request.method.value == "GET" -> json("[$MEDIA]")
        request.url.encodedPath == "/api/v1/media" && request.method.value == "POST" -> json(MEDIA)
        request.url.encodedPath.endsWith("/torrents") && request.method.value == "POST" -> json("""{"hash":"abc"}""")
        request.url.encodedPath.contains("/torrents/") && request.method.value == "DELETE" ->
            respond("", HttpStatusCode.NoContent)
        request.url.encodedPath.startsWith("/api/v1/media/") && request.method.value == "DELETE" ->
            respond("", HttpStatusCode.NoContent)
        request.url.encodedPath.startsWith("/api/v1/media/") -> json(MEDIA)
        request.url.encodedPath == "/api/v1/tmdb/details" -> json(MEDIA_DETAILS)
        request.url.encodedPath.startsWith("/api/v1/tmdb/") -> json("[$MEDIA_SEARCH]")
        request.url.encodedPath.startsWith("/subs/") ->
            if (request.url.parameters["track"] != null) {
                respond("subtitle", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/plain"))
            } else {
                json("[]")
            }
        request.url.encodedPath.startsWith("/stream/") -> respond("", HttpStatusCode.OK)
        request.url.encodedPath == "/viewed" -> respond("", HttpStatusCode.NoContent)
        request.url.encodedPath.startsWith("/viewed/") -> json("[]")
        request.url.encodedPath == "/api/v1/torznab/search" ->
            json("""[{"title":"example","link":"magnet:?xt=abc","indexer":"test"}]""")
        request.url.encodedPath == "/api/v1/torznab/test" -> respond("", HttpStatusCode.NoContent)
        request.url.encodedPath == "/api/v1/stream-tokens" ->
            json("""{"url":"/stream/abc/0?token=short-lived","expires_in_secs":60}""")
        else -> respond("", HttpStatusCode.NotFound)
    }

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun contractFile(): File {
        System.getProperty("ferocast.contract")?.let { return File(it) }
        var directory: File? = File(System.getProperty("user.dir")).absoluteFile
        while (directory != null) {
            val candidate = File(directory, "contract/openapi.json")
            if (candidate.isFile) return candidate
            directory = directory.parentFile
        }
        fail("contract/openapi.json not found. Run scripts/update-contract.sh <tag-or-commit>.")
    }

    private companion object {
        val HTTP_METHODS = setOf("get", "post", "put", "patch", "delete", "head", "options")

        val exercisedMethodNames = setOf(
            "authOptions",
            "login",
            "signup",
            "changePassword",
            "me",
            "listUsers",
            "addUser",
            "deleteUser",
            "logout",
            "listTorrents",
            "addTorrent",
            "uploadTorrent",
            "updateTorrent",
            "deleteTorrent",
            "getTorrent",
            "torrentStats",
            "torrentFiles",
            "health",
            "appSettings",
            "updateAppSettings",
            "tmdbSettings",
            "updateTmdbSettings",
            "clearTmdbCache",
            "listMedia",
            "getMedia",
            "createMedia",
            "updateMedia",
            "deleteMedia",
            "linkTorrent",
            "unlinkTorrent",
            "mediaByTmdb",
            "continueWatching",
            "tmdbSearch",
            "tmdbTrending",
            "tmdbPopular",
            "tmdbTopRated",
            "tmdbNowPlaying",
            "tmdbUpcoming",
            "tmdbAiringToday",
            "tmdbOnTheAir",
            "tmdbDetails",
            "listSubtitles",
            "getSubtitleTrack",
            "checkStreamAccess",
            "markViewed",
            "listViewed",
            "torznabSearch",
            "testTorznab",
            "mintStreamToken",
            "mintStreamUrl",
        )

        val urlBuilderMethodNames = setOf("streamUrl", "subtitleUrl", "playlistUrl")

        const val TORRENT = """{"hash":"abc","title":"Example"}"""
        const val TORRENT_STATS = """{"hash":"abc","state":"downloading"}"""
        const val SETTINGS = """{"allow_signup":true,"tmdb":{"cache_hours":12}}"""
        const val TMDB_CONFIG = """{"api_key":"key","cache_hours":48}"""
        const val MEDIA = """{"id":"media","title":"Example","media_type":"movie"}"""
        const val MEDIA_DETAILS = """{"id":1,"title":"Example","media_type":"movie"}"""
        const val MEDIA_SEARCH = """{"id":1,"title":"Example","media_type":"movie"}"""
    }
}
