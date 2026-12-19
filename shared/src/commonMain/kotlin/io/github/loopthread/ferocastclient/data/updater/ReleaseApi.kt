package io.github.loopthread.ferocastclient.data.updater

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.readAvailable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

private const val DOWNLOAD_BUFFER_SIZE = 8192
private const val RELEASES_PER_PAGE = 100

class ReleaseApiException(message: String) : Exception(message)

/**
 * Client for the GitHub Releases API, kept separate from [FerocastApi] because it
 * talks to GitHub rather than a Ferocast server.
 */
class ReleaseApi(
    private val baseUrl: String = UpdateConfig.GITHUB_API_BASE_URL,
    httpClient: HttpClient? = null,
) {
    private val base = baseUrl.trimEnd('/')

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = false
    }

    private val client: HttpClient = httpClient ?: HttpClient {
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 20_000
            socketTimeoutMillis = 20_000
        }
    }

    /** Fetches releases newest-first. Drafts are returned and filtered by the checker. */
    suspend fun fetchReleases(owner: String, repo: String): List<GithubRelease> {
        val response = client.get("$base/repos/$owner/$repo/releases") {
            parameter("per_page", RELEASES_PER_PAGE)
            header(HttpHeaders.Accept, "application/vnd.github+json")
            header(HttpHeaders.UserAgent, "ferocast-client-updater")
            header("X-GitHub-Api-Version", "2022-11-28")
        }
        if (!response.status.isSuccess()) {
            throw ReleaseApiException(
                when (response.status.value) {
                    403, 429 -> "Update check is temporarily unavailable. Try again later."
                    404 -> "No releases are available for $owner/$repo."
                    else -> "Update check failed with HTTP ${response.status.value}."
                },
            )
        }
        return response.body()
    }

    /** Fetches and parses a release's `manifest.json` from its download URL. */
    suspend fun fetchManifest(url: String): ReleaseManifest {
        val response = client.get(url) {
            header(HttpHeaders.Accept, "application/json")
            header(HttpHeaders.UserAgent, "ferocast-client-updater")
        }
        if (!response.status.isSuccess()) {
            throw ReleaseApiException(
                when (response.status.value) {
                    403, 429 -> "Update manifest is temporarily unavailable. Try again later."
                    else -> "Update manifest download failed with HTTP ${response.status.value}."
                },
            )
        }
        // GitHub serves release assets as application/octet-stream despite the
        // .json name, so ContentNegotiation cannot decode this response for us.
        val text = response.bodyAsText()
        return try {
            json.decodeFromString<ReleaseManifest>(text)
        } catch (e: SerializationException) {
            throw ReleaseApiException("Update manifest is invalid: ${e.message}")
        }
    }

    fun close() {
        client.close()
    }
}

/**
 * Streams a successful response into [onChunk] without buffering the whole
 * asset in memory. The caller owns the destination stream and checksum.
 */
internal suspend fun streamDownload(
    url: String,
    expectedSize: Long,
    httpClient: HttpClient? = null,
    onChunk: (ByteArray, Int) -> Unit,
): Long {
    val client = httpClient ?: HttpClient {
        install(HttpTimeout) {
            connectTimeoutMillis = 15_000
            requestTimeoutMillis = 120_000
            socketTimeoutMillis = 120_000
        }
    }
    return try {
        val response = client.get(url)
        if (!response.status.isSuccess()) {
            throw UpdateDownloadException("Update download failed with HTTP ${response.status.value}.")
        }

        val channel = response.bodyAsChannel()
        val buffer = ByteArray(DOWNLOAD_BUFFER_SIZE)
        var downloaded = 0L
        while (!channel.isClosedForRead) {
            val count = channel.readAvailable(buffer)
            if (count <= 0) continue
            onChunk(buffer, count)
            downloaded += count
        }

        if (expectedSize > 0 && downloaded != expectedSize) {
            throw UpdateDownloadException(
                "Update size mismatch: expected $expectedSize bytes, downloaded $downloaded.",
            )
        }
        downloaded
    } finally {
        if (httpClient == null) client.close()
    }
}
