package io.github.loopthread.ferocastclient.data.storage

import java.io.File
import kotlin.io.copyTo

actual class PlatformPlaybackProgressStorage : PlaybackProgressStorage {
    private val file = File(System.getProperty("user.home"), ".ferocast/playback_progress.json")

    actual override fun read(): String? = runCatching { file.takeIf { it.exists() }?.readText() }.getOrNull()

    actual override fun write(value: String?) {
        runCatching {
            if (value == null) {
                file.delete()
            } else {
                file.parentFile?.mkdirs()
                val temporary = File(file.parentFile, "${file.name}.tmp")
                temporary.writeText(value)
                if (!temporary.renameTo(file)) {
                    temporary.copyTo(file, overwrite = true)
                    temporary.delete()
                }
            }
        }
    }
}
