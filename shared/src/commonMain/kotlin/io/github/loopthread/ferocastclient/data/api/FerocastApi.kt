package io.github.loopthread.ferocastclient.data.api

import io.github.loopthread.ferocastclient.data.model.AddTorrentRequest
import io.github.loopthread.ferocastclient.data.model.AppSettings
import io.github.loopthread.ferocastclient.data.model.AuthOptions
import io.github.loopthread.ferocastclient.data.model.AuthResponse
import io.github.loopthread.ferocastclient.data.model.ErrorBody
import io.github.loopthread.ferocastclient.data.model.Health
import io.github.loopthread.ferocastclient.data.model.LoginRequest
import io.github.loopthread.ferocastclient.data.model.SignupRequest
import io.github.loopthread.ferocastclient.data.model.MeResponse
import io.github.loopthread.ferocastclient.data.model.CreateMediaRequest
import io.github.loopthread.ferocastclient.data.model.LinkTorrentRequest
import io.github.loopthread.ferocastclient.data.model.MediaDetails
import io.github.loopthread.ferocastclient.data.model.MediaItem
import io.github.loopthread.ferocastclient.data.model.MediaSearchResult
import io.github.loopthread.ferocastclient.data.model.PasswordRequest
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
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

class ApiException(val status: Int, message: String) : Exception(message)

class FerocastApi(
    private val baseUrlProvider: () -> String,
    private val tokenProvider: () -> String?,
    private val onUnauthorized: () -> Unit = {},
    httpClient: HttpClient? = null,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = false
    }

    val client: HttpClient = httpClient ?: HttpClient {
        install(ContentNegotiation) {
            json(json)
        }
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 20_000
            socketTimeoutMillis = 20_000
        }
        install(Logging) {
            level = LogLevel.INFO
            sanitizeHeader { header -> header == HttpHeaders.Authorization || header == HttpHeaders.Cookie }
        }
    }

    private fun url(path: String): String {
        val base = baseUrlProvider().trimEnd('/')
        return base + path
    }

    private fun auth(builder: HttpRequestBuilder, token: String? = tokenProvider()) {
        token?.let { builder.header("Authorization", "Bearer $it") }
    }

    private suspend fun <T> handle(response: HttpResponse, parse: suspend (HttpResponse) -> T): T {
        if (response.status.value in 200..299) {
            return parse(response)
        }
        // A rejected token on any authenticated call ends the session. Credential
        // endpoints are excluded: a wrong password is also a 401.
        val path = response.call.request.url.encodedPath
        val credentialEndpoint = path.startsWith("/api/v1/auth/login") || path.startsWith("/api/v1/auth/signup")
        val requestToken = response.call.request.headers["Authorization"]
            ?.takeIf { it.startsWith("Bearer ") }
            ?.removePrefix("Bearer ")
        val requestUrl = response.call.request.url
        val activeUrl = runCatching { Url(baseUrlProvider()) }.getOrNull()
        val sameServer = activeUrl != null && requestUrl.protocol == activeUrl.protocol &&
            requestUrl.host == activeUrl.host && requestUrl.port == activeUrl.port
        // A late 401 from an old request/server must not sign out a newer window/session.
        if (response.status.value == 401 && !credentialEndpoint && sameServer && requestToken != null && tokenProvider() == requestToken) {
            onUnauthorized()
        }
        val msg = runCatching { response.body<ErrorBody>().error }.getOrNull()
            ?: response.status.description
        throw ApiException(response.status.value, msg.ifBlank { "HTTP ${response.status.value}" })
    }

    suspend fun authOptions(baseUrl: String? = null): AuthOptions {
        val endpoint = (baseUrl?.trimEnd('/') ?: baseUrlProvider().trimEnd('/')) + "/api/v1/auth/options"
        val resp = client.get(endpoint)
        return handle(resp) { r -> r.body() }
    }

    suspend fun login(username: String, password: String): AuthResponse {
        val resp = client.post(url("/api/v1/auth/login")) {
            contentType(ContentType.Application.Json)
            setBody(LoginRequest(username, password))
        }
        return handle(resp) { r -> r.body() }
    }

    suspend fun signup(username: String, password: String): AuthResponse {
        val resp = client.post(url("/api/v1/auth/signup")) {
            contentType(ContentType.Application.Json)
            setBody(SignupRequest(username, password))
        }
        return handle(resp) { r -> r.body() }
    }

    suspend fun changePassword(req: PasswordRequest) {
        val resp = client.put(url("/api/v1/auth/password")) {
            auth(this)
            contentType(ContentType.Application.Json)
            setBody(req)
        }
        handle(resp) { }
    }

    suspend fun me(): MeResponse {
        val resp = client.get(url("/api/v1/auth/me")) { auth(this) }
        return handle(resp) { r -> r.body() }
    }

    suspend fun listUsers(): List<UserView> {
        val resp = client.get(url("/api/v1/auth/users")) { auth(this) }
        return handle(resp) { r -> r.body() }
    }

    suspend fun addUser(req: UserRequest): UserView {
        val resp = client.post(url("/api/v1/auth/users")) {
            auth(this)
            contentType(ContentType.Application.Json)
            setBody(req)
        }
        return handle(resp) { r -> r.body() }
    }

    suspend fun deleteUser(username: String) {
        val resp = client.delete(url("/api/v1/auth/users/${encodePathSegment(username)}")) { auth(this) }
        handle(resp) { }
    }

    suspend fun logout(token: String? = tokenProvider()) {
        val resp = client.post(url("/api/v1/auth/logout")) { auth(this, token) }
        handle(resp) { }
    }

    suspend fun listTorrents(limit: Int? = null, offset: Int? = null): List<TorrentInfo> {
        val resp = client.get(url("/api/v1/torrents")) {
            auth(this)
            if (limit != null) parameter("limit", limit)
            if (offset != null) parameter("offset", offset)
        }
        return handle(resp) { r -> r.body() }
    }

    suspend fun addTorrent(req: AddTorrentRequest): TorrentInfo {
        val resp = client.post(url("/api/v1/torrents")) {
            auth(this)
            contentType(ContentType.Application.Json)
            setBody(req)
        }
        return handle(resp) { r -> r.body() }
    }

    suspend fun uploadTorrent(
        fileName: String,
        fileBytes: ByteArray,
        title: String? = null,
        category: String? = null,
        poster: String? = null,
        data: String? = null,
    ): TorrentInfo {
        val safeName = fileName.replace('"', '_').replace('\r', '_').replace('\n', '_')
        val resp = client.submitFormWithBinaryData(
            url = url("/api/v1/torrents/upload"),
            formData = formData {
                append(
                    "torrent",
                    fileBytes,
                    io.ktor.http.headersOf(
                        HttpHeaders.ContentType to listOf(ContentType.Application.OctetStream.toString()),
                        HttpHeaders.ContentDisposition to listOf("form-data; name=\"torrent\"; filename=\"$safeName\""),
                    ),
                )
                title?.let { append("title", it) }
                category?.let { append("category", it) }
                poster?.let { append("poster", it) }
                data?.let { append("data", it) }
            },
        ) { auth(this) }
        return handle(resp) { r -> r.body() }
    }

    suspend fun updateTorrent(hash: String, req: UpdateTorrentRequest): TorrentInfo {
        val resp = client.patch(url("/api/v1/torrents/$hash")) {
            auth(this)
            contentType(ContentType.Application.Json)
            setBody(req)
        }
        return handle(resp) { r -> r.body() }
    }

    suspend fun deleteTorrent(hash: String) {
        val resp = client.delete(url("/api/v1/torrents/$hash")) { auth(this) }
        handle(resp) { }
    }

    suspend fun getTorrent(hash: String): TorrentInfo {
        val resp = client.get(url("/api/v1/torrents/$hash")) { auth(this) }
        return handle(resp) { r -> r.body() }
    }

    suspend fun torrentStats(hash: String): TorrentStats {
        val resp = client.get(url("/api/v1/torrents/$hash/stats")) { auth(this) }
        return handle(resp) { r -> r.body() }
    }

    suspend fun torrentFiles(hash: String): List<io.github.loopthread.ferocastclient.data.model.FileInfo> {
        val resp = client.get(url("/api/v1/torrents/$hash/files")) { auth(this) }
        return handle(resp) { r -> r.body() }
    }

    suspend fun health(baseUrl: String? = null): Health {
        val endpoint = (baseUrl?.trimEnd('/') ?: baseUrlProvider().trimEnd('/')) + "/health"
        val resp = client.get(endpoint)
        return handle(resp) { r -> r.body() }
    }

    suspend fun appSettings(): AppSettings {
        val resp = client.get(url("/api/v1/settings")) { auth(this) }
        return handle(resp) { r -> r.body() }
    }

    suspend fun updateAppSettings(settings: AppSettings): AppSettings {
        val resp = client.put(url("/api/v1/settings")) {
            auth(this)
            contentType(ContentType.Application.Json)
            setBody(settings)
        }
        return handle(resp) { r -> r.body() }
    }

    suspend fun tmdbSettings(): TMDBConfig {
        val resp = client.get(url("/api/v1/tmdb/settings")) { auth(this) }
        return handle(resp) { r -> r.body() }
    }

    suspend fun updateTmdbSettings(config: TMDBConfig): TMDBConfig {
        val resp = client.put(url("/api/v1/tmdb/settings")) {
            auth(this)
            contentType(ContentType.Application.Json)
            setBody(config)
        }
        return handle(resp) { r -> r.body() }
    }

    suspend fun clearTmdbCache() {
        val resp = client.delete(url("/api/v1/tmdb/cache")) { auth(this) }
        handle(resp) { }
    }

    suspend fun listMedia(
        search: String? = null,
        tag: String? = null,
        sort: String? = null,
        limit: Int? = null,
        offset: Int? = null,
    ): List<MediaItem> {
        val resp = client.get(url("/api/v1/media")) {
            auth(this)
            if (search != null) parameter("search", search)
            if (tag != null) parameter("tag", tag)
            if (sort != null) parameter("sort", sort)
            if (limit != null) parameter("limit", limit)
            if (offset != null) parameter("offset", offset)
        }
        return handle(resp) { r -> r.body() }
    }

    suspend fun getMedia(id: String): MediaItem {
        val resp = client.get(url("/api/v1/media/$id")) { auth(this) }
        return handle(resp) { r -> r.body() }
    }

    suspend fun createMedia(req: CreateMediaRequest): MediaItem {
        val resp = client.post(url("/api/v1/media")) {
            auth(this)
            contentType(ContentType.Application.Json)
            setBody(req)
        }
        return handle(resp) { r -> r.body() }
    }

    suspend fun updateMedia(id: String, req: UpdateMediaRequest): MediaItem {
        val resp = client.put(url("/api/v1/media/$id")) {
            auth(this)
            contentType(ContentType.Application.Json)
            setBody(req)
        }
        return handle(resp) { r -> r.body() }
    }

    suspend fun deleteMedia(id: String) {
        val resp = client.delete(url("/api/v1/media/$id")) { auth(this) }
        handle(resp) { }
    }

    suspend fun linkTorrent(mediaId: String, req: LinkTorrentRequest): String {
        val resp = client.post(url("/api/v1/media/$mediaId/torrents")) {
            auth(this)
            contentType(ContentType.Application.Json)
            setBody(req)
        }
        val json = handle(resp) { r -> r.body<kotlinx.serialization.json.JsonObject>() }
        return json["hash"]?.toString()?.trim('"') ?: ""
    }

    suspend fun unlinkTorrent(mediaId: String, hash: String) {
        val resp = client.delete(url("/api/v1/media/$mediaId/torrents/$hash")) { auth(this) }
        handle(resp) { }
    }

    suspend fun mediaByTmdb(query: String, mediaType: String): MediaItem? {
        val resp = client.get(url("/api/v1/media/by_tmdb")) {
            auth(this)
            parameter("query", query)
            parameter("media_type", mediaType)
        }
        return handle(resp) { r -> r.body() }
    }

    suspend fun continueWatching(): List<MediaItem> {
        val resp = client.get(url("/api/v1/media/continue")) { auth(this) }
        return handle(resp) { r -> r.body() }
    }

    suspend fun tmdbSearch(query: String, mediaType: String = "movie"): List<MediaSearchResult> {
        val resp = client.get(url("/api/v1/tmdb/search")) {
            auth(this)
            parameter("query", query)
            parameter("media_type", mediaType)
        }
        return handle(resp) { r -> r.body() }
    }

    suspend fun tmdbTrending(mediaType: String = "movie"): List<MediaSearchResult> {
        val resp = client.get(url("/api/v1/tmdb/trending")) {
            auth(this)
            parameter("media_type", mediaType)
        }
        return handle(resp) { r -> r.body() }
    }

    suspend fun tmdbPopular(mediaType: String = "movie"): List<MediaSearchResult> {
        val resp = client.get(url("/api/v1/tmdb/popular")) {
            auth(this)
            parameter("media_type", mediaType)
        }
        return handle(resp) { r -> r.body() }
    }

    suspend fun tmdbTopRated(mediaType: String = "movie"): List<MediaSearchResult> {
        val resp = client.get(url("/api/v1/tmdb/top_rated")) {
            auth(this)
            parameter("media_type", mediaType)
        }
        return handle(resp) { r -> r.body() }
    }

    suspend fun tmdbNowPlaying(): List<MediaSearchResult> {
        val resp = client.get(url("/api/v1/tmdb/now_playing")) { auth(this) }
        return handle(resp) { r -> r.body() }
    }

    suspend fun tmdbUpcoming(): List<MediaSearchResult> {
        val resp = client.get(url("/api/v1/tmdb/upcoming")) { auth(this) }
        return handle(resp) { r -> r.body() }
    }

    suspend fun tmdbAiringToday(): List<MediaSearchResult> {
        val resp = client.get(url("/api/v1/tmdb/airing_today")) { auth(this) }
        return handle(resp) { r -> r.body() }
    }

    suspend fun tmdbOnTheAir(): List<MediaSearchResult> {
        val resp = client.get(url("/api/v1/tmdb/on_the_air")) { auth(this) }
        return handle(resp) { r -> r.body() }
    }

    suspend fun tmdbDetails(id: Long, mediaType: String = "movie"): MediaDetails {
        val resp = client.get(url("/api/v1/tmdb/details")) {
            auth(this)
            parameter("query", id.toString())
            parameter("media_type", mediaType)
        }
        return handle(resp) { r -> r.body() }
    }

    suspend fun listSubtitles(hash: String, fileId: Int): kotlinx.serialization.json.JsonElement {
        val resp = client.get(url("/subs/$hash/$fileId")) { auth(this) }
        return handle(resp) { r -> r.body() }
    }

    suspend fun getSubtitleTrack(hash: String, fileId: Int, track: Int, format: String? = null, encoding: String? = null): String {
        val resp = client.get(url("/subs/$hash/$fileId")) {
            auth(this)
            parameter("track", track)
            if (format != null) parameter("format", format)
            if (encoding != null) parameter("encoding", encoding)
        }
        return handle(resp) { r -> r.body() }
    }

    /** Checks media authorization through Ktor so AVPlayer 401s share session-expiry handling. */
    suspend fun checkStreamAccess(hash: String, fileId: Int) {
        val resp = client.get(url("/stream/$hash/$fileId")) {
            auth(this)
            header("Range", "bytes=0-0")
        }
        if (resp.status.value == 416) return // Authorization succeeded; this file has no byte zero.
        handle(resp) { r -> r.bodyAsChannel().cancel(null) }
    }

    suspend fun markViewed(entry: io.github.loopthread.ferocastclient.data.model.ViewedEntry) {
        val resp = client.post(url("/viewed")) {
            auth(this)
            contentType(ContentType.Application.Json)
            setBody(entry)
        }
        handle(resp) { }
    }

    suspend fun listViewed(hash: String): List<io.github.loopthread.ferocastclient.data.model.ViewedEntry> {
        val resp = client.get(url("/viewed/$hash")) { auth(this) }
        return handle(resp) { r -> r.body() }
    }

    suspend fun torznabSearch(query: String): List<TorznabResult> {
        val resp = client.get(url("/api/v1/torznab/search")) {
            auth(this)
            parameter("query", query)
        }
        return handle(resp) { r -> r.body() }
    }

    suspend fun testTorznab(config: TorznabConfig) {
        val resp = client.post(url("/api/v1/torznab/test")) {
            auth(this)
            contentType(ContentType.Application.Json)
            setBody(config)
        }
        handle(resp) { }
    }

    suspend fun mintStreamToken(hash: String, fileId: Int): StreamTokenResponse {
        val resp = client.post(url("/api/v1/stream-tokens")) {
            auth(this)
            contentType(ContentType.Application.Json)
            setBody(StreamTokenRequest(hash, fileId))
        }
        return handle(resp) { r -> r.body() }
    }

    /** Mints a short-lived, stream-scoped URL instead of exposing the 30-day bearer token. */
    suspend fun mintStreamUrl(hash: String, fileId: Int): String {
        val ticket = mintStreamToken(hash, fileId)
        if (ticket.url.startsWith("http://") || ticket.url.startsWith("https://")) return ticket.url
        val base = baseUrlProvider().trimEnd('/')
        return base + if (ticket.url.startsWith("/")) ticket.url else "/${ticket.url}"
    }

    fun streamUrl(hash: String, fileId: Int): String {
        val base = baseUrlProvider().trimEnd('/')
        val token = tokenProvider()
        val url = "$base/stream/$hash/$fileId"
        return if (token.isNullOrBlank()) url else "$url?token=${encodeQueryValue(token)}"
    }

    fun subtitleUrl(hash: String, fileId: Int, track: Int): String {
        val base = baseUrlProvider().trimEnd('/')
        val token = tokenProvider()
        val url = "$base/subs/$hash/$fileId?track=$track"
        return if (token.isNullOrBlank()) url else "$url&token=${encodeQueryValue(token)}"
    }

    fun playlistUrl(hash: String? = null, tokenQuery: Boolean = true): String {
        val base = baseUrlProvider().trimEnd('/')
        val token = tokenProvider()
        val path = if (hash == null) "/playlist/all.m3u" else "/playlist/$hash.m3u"
        val url = base + path
        return if (tokenQuery && !token.isNullOrBlank()) "$url?token=${encodeQueryValue(token)}" else url
    }

    fun close() = client.close()

    private fun encodeQueryValue(value: String): String = percentEncode(value)

    private fun encodePathSegment(value: String): String = percentEncode(value)

    private fun percentEncode(value: String): String = buildString {
        val hex = "0123456789ABCDEF"
        for (byte in value.encodeToByteArray()) {
            val unsigned = byte.toInt() and 0xFF
            val char = unsigned.toChar()
            if (char in 'A'..'Z' || char in 'a'..'z' || char in '0'..'9' || char in "-._~") {
                append(char)
            } else {
                append('%')
                append(hex[unsigned shr 4])
                append(hex[unsigned and 0x0F])
            }
        }
    }
}