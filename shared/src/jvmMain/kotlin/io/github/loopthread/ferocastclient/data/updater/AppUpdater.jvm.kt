package io.github.loopthread.ferocastclient.data.updater

import java.io.File
import java.security.MessageDigest

actual fun currentAppVersion(): String = JvmBuildConfig.APP_VERSION

actual fun hashFileSha256(path: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
    File(path).inputStream().use { input ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count > 0) digest.update(buffer, 0, count)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

actual suspend fun installUpdate(update: UpdateInfo, assetMatcher: ((String) -> Boolean)?) {
    val asset = selectDesktopAsset(
        assets = update.assets,
        version = update.version,
        osName = System.getProperty("os.name").orEmpty(),
        osArchitecture = System.getProperty("os.arch").orEmpty(),
    ) ?: throw UpdateDownloadException("This release does not contain an installer for this operating system.")

    val safeName = asset.name.substringAfterLast('/').substringAfterLast('\\')
    val file = File.createTempFile("ferocast-update-", "-$safeName")
    try {
        file.outputStream().use { output ->
            streamDownload(asset.url, asset.size) { bytes, count ->
                output.write(bytes, 0, count)
            }
        }
        verifyDownloadedAsset(asset, file.length(), hashFileSha256(file.path))
    } catch (e: Throwable) {
        file.delete()
        throw e
    }

    launchInstaller(file)
}

private fun launchInstaller(file: File) {
    val osName = System.getProperty("os.name").orEmpty().lowercase()
    val command = when {
        osName.contains("win") -> listOf("cmd", "/c", "start", "", file.absolutePath)
        osName.contains("mac") || osName.contains("darwin") -> listOf("open", file.absolutePath)
        else -> listOf("xdg-open", file.absolutePath)
    }
    try {
        ProcessBuilder(command).start()
    } catch (e: Throwable) {
        file.delete()
        throw UpdateDownloadException("Could not open the downloaded installer: ${e.message.orEmpty()}")
    }
}
