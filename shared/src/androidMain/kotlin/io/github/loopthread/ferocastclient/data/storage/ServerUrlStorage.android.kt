package io.github.loopthread.ferocastclient.data.storage

import android.content.Context

actual class ServerUrlStorage : ServerUrlStore {
    actual override fun getServerUrl(): String? {
        val ctx = AppContextHolder.context ?: return null
        return runCatching {
            ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null)
        }.getOrNull()
    }

    actual override fun setServerUrl(url: String) {
        val ctx = AppContextHolder.context ?: return
        runCatching {
            ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, url).apply()
        }
    }

    companion object {
        private const val FILE = "ferocast_session"
        private const val KEY = "server_url"
    }
}
