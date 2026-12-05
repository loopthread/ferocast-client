package io.github.loopthread.ferocastclient.ui

/**
 * AVPlayer handles a limited set of containers/codecs natively. Formats it cannot
 * play in-app are offered as "Open externally" instead, so gate on the file
 * extension rather than probing AVFoundation: `AVURLAsset.isPlayableExtendedMIMEType`
 * requires an extended MIME type (with codec parameters) and otherwise returns
 * false for every plain container type, which made the in-app player unreachable.
 */
fun isIosVideoFormatSupported(path: String): Boolean {
    val extension = path
        .substringAfterLast('/', "")
        .substringAfterLast('.', "")
        .substringBefore('?')
        .substringBefore('#')
        .lowercase()
    return extension in setOf(
        "mp4", "m4v", "mov",          // MP4/MOV containers
        "m3u8", "m3u",                // HLS playlists
        "ts", "m2ts",                 // MPEG-TS
    )
}