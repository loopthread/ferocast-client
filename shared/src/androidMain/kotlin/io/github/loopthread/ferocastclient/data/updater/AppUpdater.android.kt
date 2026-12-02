package io.github.loopthread.ferocastclient.data.updater

import android.content.Intent
import androidx.core.content.FileProvider
import io.github.loopthread.ferocastclient.data.storage.AppContextHolder
import java.io.File
import java.security.MessageDigest

actual fun currentAppVersion(): String {
    val context = AppContextHolder.context ?: return "0.0.0"
    return runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }.getOrDefault("0.0.0")
}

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
    val context = AppContextHolder.context
        ?: throw UpdateDownloadException("The update installer is not ready yet.")
    val asset = update.assets.firstOrNull { candidate ->
        assetMatcher?.invoke(candidate.name) ?: candidate.name.endsWith(".apk", ignoreCase = true)
    } ?: throw UpdateDownloadException("This release does not contain an update for this device.")

    val dir = File(context.cacheDir, "updates").apply { mkdirs() }
    val file = File(dir, "ferocast-${update.version}.apk")
    val partial = File(dir, "${file.name}.part")
    try {
        partial.outputStream().use { output ->
            streamDownload(asset.url, asset.size) { bytes, count ->
                output.write(bytes, 0, count)
            }
        }
        verifyDownloadedAsset(asset, partial.length(), hashFileSha256(partial.path))
        if (file.exists() && !file.delete()) {
            throw UpdateDownloadException("Could not replace the previous update package.")
        }
        if (!partial.renameTo(file)) {
            throw UpdateDownloadException("Could not finish preparing the update package.")
        }
    } finally {
        partial.delete()
    }

    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(intent)
}
