package io.github.loopthread.ferocastclient.data.storage

import platform.Foundation.NSUserDefaults

actual class ServerUrlStorage : ServerUrlStore {
    private val key = "ferocast_server_url"

    actual override fun getServerUrl(): String? = NSUserDefaults.standardUserDefaults.stringForKey(key)

    actual override fun setServerUrl(url: String) {
        NSUserDefaults.standardUserDefaults.setObject(url, key)
    }
}
