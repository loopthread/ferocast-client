package io.github.loopthread.ferocastclient.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class SubtitleTrackInfo(
    val index: Int,
    val name: String = "",
    val title: String = "",
    val lang: String = "",
    val format: String = "",
    val url: String = "",
) {
    val label: String get() = title.ifBlank { name }.ifBlank { lang }.ifBlank { "Subtitle ${index + 1}" }
}

fun parseSubtitleTracks(element: JsonElement): List<SubtitleTrackInfo> {
    val array = when (element) {
        is JsonArray -> element
        is JsonObject -> (element["subtitles"] ?: element["tracks"]) as? JsonArray ?: return emptyList()
        else -> return emptyList()
    }
    return array.mapNotNull { entry ->
        val obj = entry as? JsonObject ?: return@mapNotNull null
        val index = obj["index"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
        SubtitleTrackInfo(
            index = index,
            name = obj["name"]?.jsonPrimitive?.content.orEmpty(),
            title = obj["title"]?.jsonPrimitive?.content.orEmpty(),
            lang = obj["lang"]?.jsonPrimitive?.content.orEmpty(),
            format = obj["format"]?.jsonPrimitive?.content.orEmpty(),
            url = obj["url"]?.jsonPrimitive?.content.orEmpty(),
        )
    }
}
