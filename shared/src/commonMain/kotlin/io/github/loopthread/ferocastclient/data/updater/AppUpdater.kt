package io.github.loopthread.ferocastclient.data.updater

/** Version string of the running app, e.g. "1.0.0". */
expect fun currentAppVersion(): String

/**
 * Downloads the platform-appropriate asset for [update] and launches the system
 * installer (APK on Android, installer package on desktop). No-op where updates
 * are unsupported. [assetMatcher] narrows asset selection (e.g. phone vs TV APK).
 */
expect suspend fun installUpdate(update: UpdateInfo, assetMatcher: ((String) -> Boolean)? = null)
