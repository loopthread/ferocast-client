package io.github.loopthread.ferocastclient.data.updater

internal val SHA_256_HEX = Regex("^[0-9a-fA-F]{64}$")

class UpdateDownloadException(message: String) : Exception(message)

/** Platform file hashing keeps the download stream itself in common code. */
expect fun hashFileSha256(path: String): String

internal fun expectedSha256(asset: UpdateAsset): String? {
    val raw = asset.digest?.trim().orEmpty()
    if (raw.isEmpty()) return null

    val algorithm = raw.substringBefore(':', missingDelimiterValue = "sha256").lowercase()
    if (algorithm != "sha256") {
        throw UpdateDownloadException("Unsupported update checksum algorithm: $algorithm")
    }

    val hex = raw.substringAfter(':', missingDelimiterValue = raw).trim()
    if (!SHA_256_HEX.matches(hex)) {
        throw UpdateDownloadException("The update catalog contains an invalid SHA-256 checksum.")
    }
    return hex.lowercase()
}

internal fun verifyDownloadedAsset(asset: UpdateAsset, actualSize: Long, actualSha256: String) {
    if (asset.size > 0 && actualSize != asset.size) {
        throw UpdateDownloadException(
            "Update size mismatch: expected ${asset.size} bytes, downloaded $actualSize.",
        )
    }

    // Manifest-backed assets always carry a checksum; never install without one.
    val expectedHash = expectedSha256(asset)
        ?: throw UpdateDownloadException("The update catalog contains no SHA-256 checksum; refusing to install.")
    if (!actualSha256.equals(expectedHash, ignoreCase = true)) {
        throw UpdateDownloadException("Update checksum mismatch. The download was discarded.")
    }
}
