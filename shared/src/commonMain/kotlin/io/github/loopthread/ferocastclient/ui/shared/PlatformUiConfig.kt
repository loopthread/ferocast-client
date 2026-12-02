package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.runtime.staticCompositionLocalOf

data class PlatformUiConfig(
    val isTv: Boolean = false,
    val isDesktop: Boolean = false,
    val showSearchTopLevel: Boolean = false,
    val supportsInAppPlayback: Boolean = false,
    val supportsVideoFormat: (String) -> Boolean = { true },
    /** GitHub repository name used by the auto-updater; null disables update checks. */
    val releaseRepository: String? = null,
    /** Selects this app's update asset by file name; platform default is used when null. */
    val releaseAssetMatcher: ((String) -> Boolean)? = null,
    /** Opens this page instead of installing in-app when the platform cannot self-update. */
    val releasePageUrl: String? = null,
)

val LocalPlatformUiConfig = staticCompositionLocalOf { PlatformUiConfig() }
