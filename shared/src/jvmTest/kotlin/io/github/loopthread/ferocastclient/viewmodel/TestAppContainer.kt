package io.github.loopthread.ferocastclient.viewmodel

import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.storage.PlaybackProgressStorage
import io.github.loopthread.ferocastclient.data.storage.ServerUrlStore
import io.github.loopthread.ferocastclient.data.storage.TokenStore
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json

internal class FakeTokenStore(initial: String? = null) : TokenStore {
    var currentToken: String? = initial
    override fun getToken(): String? = currentToken
    override fun setToken(token: String?) { currentToken = token }
}

internal class FakeServerUrlStore(initial: String? = null) : ServerUrlStore {
    var value = initial
    override fun getServerUrl(): String? = value
    override fun setServerUrl(url: String) { value = url }
}

internal class FakeProgressStorage : PlaybackProgressStorage {
    var value: String? = null
    override fun read(): String? = value
    override fun write(value: String?) { this.value = value }
}

internal fun testContainer(
    engine: MockEngine,
    tokens: FakeTokenStore = FakeTokenStore(),
    servers: FakeServerUrlStore = FakeServerUrlStore("https://example.test"),
): AppContainer {
    engine.config.dispatcher = Dispatchers.Unconfined
    return AppContainer(
        tokenStorage = tokens,
        serverUrlStorage = servers,
        progressStorage = FakeProgressStorage(),
        httpClient = HttpClient(engine) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; isLenient = true }) }
        },
    )
}
