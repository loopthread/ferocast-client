package io.github.loopthread.ferocastclient.util

fun isVideoFile(path: String): Boolean {
    val p = path.lowercase()
    return listOf(".mkv", ".mp4", ".avi", ".m4v", ".ts", ".mov", ".webm").any { p.endsWith(it) }
}

fun videoFileName(path: String): String = path.substringAfterLast('/').substringAfterLast('\\')

fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 MB"
    val mb = bytes / 1024.0 / 1024.0
    if (mb >= 1024) {
        val gb = mb / 1024.0
        return "${(gb * 100).toInt() / 100.0} GB"
    }
    return "${(mb * 10).toInt() / 10.0} MB"
}

fun percent(part: Long, total: Long): Int {
    if (total <= 0) return 0
    return minOf(100, ((part.toDouble() / total.toDouble()) * 100).toInt())
}

fun formatSpeed(mbps: Double): String {
    if (mbps <= 0.0) return "—"
    val rounded = kotlin.math.round(mbps * 10.0) / 10.0
    val value = if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
    return "$value Mb/s"
}