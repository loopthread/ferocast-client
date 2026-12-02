package io.github.loopthread.ferocastclient.data.updater

internal fun selectDesktopAsset(
    assets: List<UpdateAsset>,
    osName: String,
    osArchitecture: String,
): UpdateAsset? {
    val os = osName.lowercase()
    val extensions = when {
        os.contains("win") -> listOf(".msi", ".exe")
        os.contains("mac") || os.contains("darwin") -> listOf(".dmg", ".pkg")
        else -> listOf(".deb", ".rpm", ".tar.gz")
    }
    val candidates = assets.filter { asset ->
        extensions.any { asset.name.endsWith(it, ignoreCase = true) }
    }
    val architecture = normalizeArchitecture(osArchitecture)
    if (architecture == null) return candidates.firstOrNull()

    return candidates.firstOrNull { normalizeArchitecture(it.name) == architecture }
        ?: candidates.firstOrNull { normalizeArchitecture(it.name) == null }
}

private fun normalizeArchitecture(value: String): String? {
    val normalized = value.lowercase()
    return when {
        normalized.contains("arm64") || normalized.contains("aarch64") -> "arm64"
        normalized.contains("x64") || normalized.contains("x86_64") || normalized.contains("amd64") -> "x64"
        else -> null
    }
}
