package io.github.loopthread.ferocastclient.data.updater

/**
 * Central configuration for the auto-updater.
 *
 * Every supported platform reads GitHub Releases for the same public repository.
 * Platforms that cannot install updates in-app open the release page instead.
 */
object UpdateConfig {
    /** GitHub repository that publishes the client release assets. */
    const val GITHUB_OWNER = "loopthread"
    const val GITHUB_REPO = "ferocast-client"

    /** GitHub REST API base; releases live at `repos/{owner}/{repo}/releases`. */
    const val GITHUB_API_BASE_URL = "https://api.github.com"

    /** Human-facing page where release assets can be downloaded. */
    const val RELEASES_PAGE_URL = "https://github.com/loopthread/ferocast-client/releases"

    /** How long to remember a failed check before retrying, in milliseconds. */
    const val CHECK_COOLDOWN_MILLIS = 6 * 60 * 60 * 1000L
}
