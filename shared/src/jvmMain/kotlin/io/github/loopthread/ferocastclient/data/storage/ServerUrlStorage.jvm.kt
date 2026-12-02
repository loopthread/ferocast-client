package io.github.loopthread.ferocastclient.data.storage

import java.io.File

actual class ServerUrlStorage : ServerUrlStore {
    private val file: File = File(System.getProperty("user.home"), ".ferocast/server_url.txt")

    actual override fun getServerUrl(): String? =
        runCatching { file.takeIf { it.exists() }?.readText()?.trim()?.ifBlank { null } }.getOrNull()

    actual override fun setServerUrl(url: String) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(url.trim())
        }
    }
}
