package io.github.loopthread.ferocastclient.data.updater

/**
 * Semantic Versioning 2.0.0 release version: `MAJOR.MINOR.PATCH`, with optional
 * pre-release (`-rc.1`) and build metadata (`+20260101`) components.
 *
 * Ordering follows SemVer precedence: core version first, then pre-release (a
 * version without a pre-release has higher precedence), then pre-release
 * identifiers. Build metadata is ignored for precedence.
 */
data class ReleaseVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: String? = null,
    val buildMetadata: String? = null,
) : Comparable<ReleaseVersion> {
    override fun compareTo(other: ReleaseVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)

        // A version without a pre-release has higher precedence than one with.
        if (preRelease == null && other.preRelease != null) return 1
        if (preRelease != null && other.preRelease == null) return -1
        if (preRelease == null && other.preRelease == null) return 0

        val left = preRelease!!.split('.')
        val right = other.preRelease!!.split('.')
        val limit = minOf(left.size, right.size)
        for (index in 0 until limit) {
            val comparison = comparePreReleaseIdentifier(left[index], right[index])
            if (comparison != 0) return comparison
        }
        return left.size.compareTo(right.size)
    }

    override fun toString(): String = buildString {
        append("$major.$minor.$patch")
        if (!preRelease.isNullOrBlank()) append("-$preRelease")
        if (!buildMetadata.isNullOrBlank()) append("+$buildMetadata")
    }

    companion object {
        /** Used only when the running app cannot report a parseable version. */
        val MIN = ReleaseVersion(0, 0, 0)
    }
}

private fun comparePreReleaseIdentifier(left: String, right: String): Int {
    val leftNumeric = left.toIntOrNull()
    val rightNumeric = right.toIntOrNull()
    return when {
        leftNumeric != null && rightNumeric != null -> leftNumeric.compareTo(rightNumeric)
        leftNumeric != null && rightNumeric == null -> -1
        leftNumeric == null && rightNumeric != null -> 1
        else -> left.compareTo(right)
    }
}

private val SEMVER = Regex(
    """^[vV]?(\d+)\.(\d+)\.(\d+)(?:-([0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*))?(?:\+([0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*))?$""",
)

fun parseReleaseVersion(value: String?): ReleaseVersion? {
    val raw = value?.trim().orEmpty()
    val match = SEMVER.matchEntire(raw) ?: return null
    val major = match.groupValues[1].toIntOrNull() ?: return null
    val minor = match.groupValues[2].toIntOrNull() ?: return null
    val patch = match.groupValues[3].toIntOrNull() ?: return null
    // Reject leading zeros in numeric core identifiers.
    if (match.groupValues[1].length > 1 && match.groupValues[1].startsWith("0")) return null
    if (match.groupValues[2].length > 1 && match.groupValues[2].startsWith("0")) return null
    if (match.groupValues[3].length > 1 && match.groupValues[3].startsWith("0")) return null

    val preRelease = match.groupValues[4].takeIf { it.isNotBlank() }
    val buildMetadata = match.groupValues[5].takeIf { it.isNotBlank() }

    // Reject leading zeros in numeric pre-release identifiers.
    preRelease?.split('.')?.forEach { identifier ->
        if (identifier.toIntOrNull() != null && identifier.length > 1 && identifier.startsWith("0")) return null
    }

    return ReleaseVersion(major, minor, patch, preRelease, buildMetadata)
}