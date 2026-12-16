package io.github.loopthread.ferocastclient.data.updater

import kotlinx.coroutines.CancellationException

/** A concrete update discovered on GitHub, with resolved download URLs. */
data class UpdateAsset(
    val name: String,
    val size: Long,
    val url: String,
    val digest: String? = null,
)

data class UpdateInfo(
    val version: ReleaseVersion,
    val tagName: String,
    val notes: String,
    val assets: List<UpdateAsset>,
)

sealed interface UpdateCheckResult {
    data class Available(val update: UpdateInfo) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data class Failed(val message: String) : UpdateCheckResult
}

/**
 * Looks up the highest stable release for a GitHub repository and compares its
 * version to the running app.
 */
class UpdateChecker(
    private val api: ReleaseApi,
    private val owner: String = UpdateConfig.GITHUB_OWNER,
    private val repository: String = UpdateConfig.GITHUB_REPO,
) {
    suspend fun check(currentVersion: ReleaseVersion): UpdateCheckResult {
        return try {
            val releases = api.fetchReleases(owner, repository)

            val latest = releases
                .filterNot { it.draft || it.prerelease }
                .mapNotNull { release ->
                    parseReleaseVersion(release.tagName)?.let { version -> version to release }
                }
                .filter { (version, _) -> version.preRelease == null }
                .maxByOrNull { (version, _) -> version }
                ?: return UpdateCheckResult.Failed("No stable releases found for \"$owner/$repository\".")

            val (version, release) = latest
            if (version <= currentVersion) return UpdateCheckResult.UpToDate

            val assets = manifestBackedAssets(version, release)
                ?: return UpdateCheckResult.Failed(
                    "The latest release has no usable manifest.json; refusing to update.",
                )

            UpdateCheckResult.Available(
                UpdateInfo(
                    version = version,
                    tagName = release.tagName,
                    notes = release.body.orEmpty(),
                    assets = assets,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            UpdateCheckResult.Failed(e.message ?: "Could not check for updates")
        }
    }

    /**
     * Intersects the release assets with its `manifest.json` (release-contract §4/§5):
     * only manifest-listed assets are offered, sized and checksummed from the manifest.
     * Returns null when the manifest is missing or does not describe this release.
     */
    private suspend fun manifestBackedAssets(version: ReleaseVersion, release: GithubRelease): List<UpdateAsset>? {
        val manifestAsset = release.assets.firstOrNull { it.name == "manifest.json" && it.downloadUrl.isNotBlank() }
            ?: return null
        val manifest = api.fetchManifest(manifestAsset.downloadUrl)
        if (manifest.schemaVersion != 1) return null
        if (manifest.version != version.toString()) return null
        if (manifest.tag.isNotBlank() && manifest.tag != release.tagName) return null

        val entries = manifest.assets.associateBy { it.name }
        val assets = release.assets.mapNotNull { asset ->
            val entry = entries[asset.name] ?: return@mapNotNull null
            if (asset.downloadUrl.isBlank() || !SHA_256_HEX.matches(entry.sha256)) {
                return@mapNotNull null
            }
            UpdateAsset(
                name = asset.name,
                size = entry.size,
                url = asset.downloadUrl,
                digest = "sha256:${entry.sha256.lowercase()}",
            )
        }
        return assets.takeIf { it.isNotEmpty() }
    }
}
