package io.github.loopthread.ferocastclient.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AuthOptions(
    @SerialName("allow_signup") val allowSignup: Boolean = false,
)

@Serializable
data class Health(
    val status: String = "",
    val name: String = "",
    @SerialName("api_version") val apiVersion: String = "",
)

@Serializable
data class LoginRequest(
    val username: String,
    val password: String,
)

@Serializable
data class SignupRequest(
    val username: String,
    val password: String,
)

@Serializable
data class PasswordRequest(
    @SerialName("current_password") val currentPassword: String,
    @SerialName("new_password") val newPassword: String,
)

@Serializable
data class AuthResponse(
    val token: String,
    val username: String,
    val role: String,
)

@Serializable
data class MeResponse(
    val username: String,
    val role: String,
)

@Serializable
data class FileInfo(
    val id: Int,
    val path: String,
    val length: Long,
    val downloaded: Long = 0,
)

@Serializable
data class TorrentInfo(
    val hash: String,
    val title: String,
    val category: String = "",
    val poster: String = "",
    val data: String = "",
    val size: Long = 0,
    val downloaded: Long = 0,
    val finished: Boolean = false,
    val files: List<FileInfo> = emptyList(),
    val owner: String? = null,
    val peers: Int = 0,
    val seeds: Int = 0,
    @SerialName("download_speed_mbps") val downloadSpeedMbps: Double = 0.0,
    @SerialName("upload_speed_mbps") val uploadSpeedMbps: Double = 0.0,
    val state: String = "",
)

@Serializable
data class TorrentStats(
    val hash: String,
    val state: String = "",
    val peers: Int = 0,
    val seeds: Int = 0,
    @SerialName("download_speed_mbps") val downloadSpeedMbps: Double = 0.0,
    @SerialName("upload_speed_mbps") val uploadSpeedMbps: Double = 0.0,
    val downloaded: Long = 0,
    val total: Long = 0,
    val progress: Double = 0.0,
    val finished: Boolean = false,
    val error: String? = null,
)

@Serializable
data class MediaItem(
    val id: String = "",
    @SerialName("user_id") val userId: String = "",
    @SerialName("tmdb_id") val tmdbId: Long = 0,
    @SerialName("media_type") val mediaType: String = "",
    val title: String = "",
    val overview: String = "",
    val poster: String = "",
    val backdrop: String = "",
    val year: String = "",
    val rating: Double = 0.0,
    val tags: String = "",
    @SerialName("linked_torrents") val linkedTorrents: List<TorrentInfo> = emptyList(),
)

@Serializable
data class MediaSearchResult(
    val id: Long,
    val title: String,
    val overview: String = "",
    val poster: String = "",
    val backdrop: String = "",
    val year: String = "",
    val rating: Double = 0.0,
    @SerialName("media_type") val mediaType: String = "",
)

@Serializable
data class CastMember(
    val name: String,
    val character: String = "",
    val profile: String = "",
)

@Serializable
data class MediaDetails(
    val id: Long,
    @SerialName("media_type") val mediaType: String = "",
    val title: String = "",
    val overview: String = "",
    val poster: String = "",
    val backdrop: String = "",
    val year: String = "",
    val rating: Double = 0.0,
    val runtime: Long = 0,
    val genres: List<String> = emptyList(),
    val cast: List<CastMember> = emptyList(),
    @SerialName("trailer_key") val trailerKey: String = "",
)

@Serializable
data class CreateMediaRequest(
    @SerialName("tmdb_id") val tmdbId: Long,
    @SerialName("media_type") val mediaType: String,
    val title: String,
    val overview: String? = null,
    val poster: String? = null,
    val backdrop: String? = null,
    val year: String? = null,
    val rating: Double? = null,
)

@Serializable
data class UpdateMediaRequest(
    val title: String? = null,
    val overview: String? = null,
    val tags: String? = null,
)

@Serializable
data class AddTorrentRequest(
    val link: String,
    val title: String? = null,
    val category: String? = null,
    val poster: String? = null,
    val data: String? = null,
    val owner: String? = null,
)

@Serializable
data class UpdateTorrentRequest(
    val title: String? = null,
    val category: String? = null,
    val poster: String? = null,
    val data: String? = null,
)

@Serializable
data class LinkTorrentRequest(
    val link: String = "",
    val title: String? = null,
    val category: String? = null,
)

@Serializable
data class ViewedEntry(
    val hash: String,
    @SerialName("file_index") val fileIndex: Int,
    @SerialName("time_code") val timeCode: Double,
)

@Serializable
data class StreamTokenRequest(
    val hash: String,
    @SerialName("file_id") val fileId: Int,
)

@Serializable
data class StreamTokenResponse(
    val url: String,
    @SerialName("expires_in_secs") val expiresInSecs: Long,
)

@Serializable
data class TMDBConfig(
    @SerialName("api_key") val apiKey: String = "",
    @SerialName("api_url") val apiUrl: String = "",
    @SerialName("image_url") val imageUrl: String = "",
    @SerialName("cache_hours") val cacheHours: Long = 168,
)

@Serializable
data class ProxySettings(
    val url: String = "",
    val mode: String = "peers",
)

@Serializable
data class HttpsSettings(
    val enabled: Boolean = false,
    val port: Int = 8091,
    @SerialName("cert_path") val certPath: String = "",
    @SerialName("key_path") val keyPath: String = "",
    @SerialName("redirect_http") val redirectHttp: Boolean = false,
    @SerialName("keep_media_http") val keepMediaHttp: Boolean = false,
)

@Serializable
data class CacheSettings(
    @SerialName("use_disk") val useDisk: Boolean = true,
    @SerialName("size_mb") val sizeMb: Long = 0,
)

@Serializable
data class TorznabConfig(
    val host: String = "",
    val key: String = "",
    val name: String = "",
    val categories: String = "",
    @SerialName("cat_type") val catType: String = "",
)

@Serializable
data class AppSettings(
    @SerialName("allow_signup") val allowSignup: Boolean = false,
    val proxy: ProxySettings = ProxySettings(),
    val https: HttpsSettings = HttpsSettings(),
    val cache: CacheSettings = CacheSettings(),
    @SerialName("torznab_urls") val torznabUrls: List<TorznabConfig> = emptyList(),
    val tmdb: TMDBConfig = TMDBConfig(),
)

@Serializable
data class UserView(
    val username: String,
)

@Serializable
data class UserRequest(
    val username: String,
    val password: String,
)

@Serializable
data class TorznabResult(
    val title: String,
    val link: String,
    val indexer: String,
    val peers: Long? = null,
    val seeders: Long? = null,
    val size: Long? = null,
)

// Error body
@Serializable
data class ErrorBody(
    val error: String = "",
)