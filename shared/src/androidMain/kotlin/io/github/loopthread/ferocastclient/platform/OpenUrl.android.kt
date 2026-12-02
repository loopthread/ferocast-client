package io.github.loopthread.ferocastclient.platform

import android.content.Intent
import android.net.Uri
import io.github.loopthread.ferocastclient.data.storage.AppContextHolder

actual fun openUrl(url: String): Boolean {
    val ctx = AppContextHolder.context ?: return false
    return runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(intent)
        true
    }.getOrDefault(false)
}
