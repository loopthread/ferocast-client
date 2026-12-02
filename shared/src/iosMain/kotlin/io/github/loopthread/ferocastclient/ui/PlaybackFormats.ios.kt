package io.github.loopthread.ferocastclient.ui

import platform.AVFoundation.AVURLAsset

/** AVFoundation decides container support; unsupported codecs can still fail at playback time. */
fun isIosVideoFormatSupported(path: String): Boolean {
    val extension = path.substringAfterLast('.', "").lowercase()
    val mimeType = when (extension) {
        "mp4", "m4v" -> "video/mp4"
        "mov" -> "video/quicktime"
        "mkv" -> "video/x-matroska"
        "avi" -> "video/x-msvideo"
        "ts", "m2ts" -> "video/mp2t"
        "webm" -> "video/webm"
        else -> return false
    }
    return AVURLAsset.isPlayableExtendedMIMEType(mimeType)
}
