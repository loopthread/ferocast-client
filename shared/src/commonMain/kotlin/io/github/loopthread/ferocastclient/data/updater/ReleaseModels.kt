package io.github.loopthread.ferocastclient.data.updater

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * DTOs for the subset of the GitHub Releases API the updater consumes.
 * See https://docs.github.com/en/rest/releases/releases.
 */

@Serializable
data class GithubRelease(
    val id: Long = 0,
    @SerialName("tag_name") val tagName: String = "",
    val name: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("published_at") val publishedAt: String? = null,
    val body: String? = null,
    val assets: List<GithubAsset> = emptyList(),
)

/**
 * The release `manifest.json` attached by the shared publish workflow
 * (release-contract §4). Authoritative for asset names, sizes, and checksums.
 */
@Serializable
data class ReleaseManifest(
    val schemaVersion: Int = 0,
    val app: String = "",
    val version: String = "",
    val channel: String = "",
    val tag: String = "",
    val commit: String = "",
    @SerialName("publishedAt") val publishedAt: String = "",
    val assets: List<ManifestAsset> = emptyList(),
)

@Serializable
data class ManifestAsset(
    val name: String = "",
    val sha256: String = "",
    val size: Long = 0,
)

@Serializable
data class GithubAsset(
    val id: Long = 0,
    val name: String = "",
    val size: Long = 0,
    @SerialName("content_type") val contentType: String? = null,
    val digest: String? = null,
    @SerialName("browser_download_url") val downloadUrl: String = "",
    @SerialName("download_count") val downloadCount: Long = 0,
)
