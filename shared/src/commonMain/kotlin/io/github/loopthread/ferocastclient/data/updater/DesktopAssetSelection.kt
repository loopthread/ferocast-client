package io.github.loopthread.ferocastclient.data.updater

/**
 * Selects the desktop asset by its exact release-contract §8 filename for the
 * running OS/architecture and release version. Anything not exactly named —
 * including architectures we do not publish (macOS x64, Linux arm64) — refuses.
 */
internal fun selectDesktopAsset(
    assets: List<UpdateAsset>,
    version: ReleaseVersion,
    osName: String,
    osArchitecture: String,
): UpdateAsset? {
    val architecture = normalizeArchitecture(osArchitecture) ?: return null
    val os = osName.lowercase()
    val expected = when {
        os.contains("win") ->
            if (architecture == "x64") "ferocast-client-$version-windows-amd64.msi" else null
        os.contains("mac") || os.contains("darwin") ->
            if (architecture == "arm64") "ferocast-client-$version-macos-arm64.dmg" else null
        os.contains("linux") ->
            if (architecture == "x64") "ferocast-client-$version-linux-x86_64.AppImage" else null
        else -> null
    } ?: return null

    return assets.firstOrNull { it.name == expected }
}

private fun normalizeArchitecture(value: String): String? {
    val normalized = value.lowercase()
    return when {
        normalized.contains("arm64") || normalized.contains("aarch64") -> "arm64"
        normalized.contains("x64") || normalized.contains("x86_64") || normalized.contains("amd64") -> "x64"
        else -> null
    }
}
