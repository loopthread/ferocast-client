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

            UpdateCheckResult.Available(
                UpdateInfo(
                    version = version,
                    tagName = release.tagName,
                    notes = release.body.orEmpty(),
                    assets = release.assets.mapNotNull { asset ->
                        asset.downloadUrl.takeIf { it.isNotBlank() }?.let { url ->
                            UpdateAsset(
                                name = asset.name,
                                size = asset.size,
                                url = url,
                                digest = asset.digest,
                            )
                        }
                    },
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            UpdateCheckResult.Failed(e.message ?: "Could not check for updates")
        }
    }
}
