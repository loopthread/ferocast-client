package io.github.loopthread.ferocastclient.data.storage

interface ServerUrlStore {
    fun getServerUrl(): String?
    fun setServerUrl(url: String)
}

/** Persists the last successfully used server address so a saved session can be restored. Not secret. */
expect class ServerUrlStorage() : ServerUrlStore {
    override fun getServerUrl(): String?
    override fun setServerUrl(url: String)
}
