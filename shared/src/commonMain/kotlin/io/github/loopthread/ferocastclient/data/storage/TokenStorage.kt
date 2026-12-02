package io.github.loopthread.ferocastclient.data.storage

interface TokenStore {
    fun getToken(): String?
    fun setToken(token: String?)
}

expect class TokenStorage() : TokenStore {
    override fun getToken(): String?
    override fun setToken(token: String?)
}
