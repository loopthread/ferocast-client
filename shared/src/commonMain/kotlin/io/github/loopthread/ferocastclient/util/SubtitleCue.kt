package io.github.loopthread.ferocastclient.util

data class SubtitleCue(
    val startSeconds: Double,
    val endSeconds: Double,
    val text: String,
)

/** Parses the WebVTT/SRT subset emitted by common Ferocast subtitle sidecars. */
fun parseSubtitleCues(source: String): List<SubtitleCue> {
    val lines = source.replace("\r\n", "\n").replace('\r', '\n').lines()
    val cues = mutableListOf<SubtitleCue>()
    var index = 0
    while (index < lines.size) {
        val line = lines[index].trim()
        if (!line.contains("-->")) {
            index++
            continue
        }
        val times = line.split("-->", limit = 2)
        val start = parseTimestamp(times[0].trim())
        val end = parseTimestamp(times[1].trim().substringBefore(' '))
        if (start == null || end == null) {
            index++
            continue
        }
        index++
        val text = mutableListOf<String>()
        while (index < lines.size && lines[index].isNotBlank()) {
            val value = lines[index].trim()
            if (value !in setOf("WEBVTT", "STYLE", "REGION")) text += value
            index++
        }
        val cleanText = text.joinToString("\n")
            .replace(Regex("<[^>]*>"), "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .trim()
        if (cleanText.isNotEmpty() && end > start) cues += SubtitleCue(start, end, cleanText)
    }
    return cues.sortedBy { it.startSeconds }
}

private fun parseTimestamp(value: String): Double? {
    val normalized = value.replace(',', '.')
    val parts = normalized.split(':')
    val seconds = parts.lastOrNull()?.toDoubleOrNull() ?: return null
    val minutes = parts.getOrNull(parts.size - 2)?.toDoubleOrNull() ?: 0.0
    val hours = parts.getOrNull(parts.size - 3)?.toDoubleOrNull() ?: 0.0
    return hours * 3_600 + minutes * 60 + seconds
}

fun List<SubtitleCue>.textAt(positionSeconds: Double): String? =
    firstOrNull { positionSeconds >= it.startSeconds && positionSeconds < it.endSeconds }?.text
