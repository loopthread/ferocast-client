package io.github.loopthread.ferocastclient.data.api

import io.github.loopthread.ferocastclient.data.model.ViewedEntry
import io.github.loopthread.ferocastclient.data.storage.PlaybackProgressStorage
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaybackProgressStoreTest {
    @Test
    fun checkpointIsDurableBeforeNetworkAndFailedUploadIsRetried() = runTest {
        var requests = 0
        val engine = MockEngine {
            requests++
            if (requests == 1) respondError(HttpStatusCode.InternalServerError) else respond("", HttpStatusCode.NoContent)
        }
        val api = FerocastApi({ "https://example.test" }, { "token" }, httpClient = mockClient(engine))
        val storage = FakeProgressStorage()
        val store = PlaybackProgressStore(api, storage, { "https://example.test" }, autoStart = false)
        try {
            store.record(ViewedEntry("hash", 2, 125.5))
            assertEquals(0, requests)
            assertNotNull(storage.read())
            assertFalse(store.flushOnce())
            assertEquals(1, requests)
            assertNotNull(storage.read())
            assertTrue(store.flushOnce())
            assertEquals(2, requests)
            assertNull(storage.read())
        } finally {
            store.close()
            api.close()
        }
    }

    @Test
    fun latestCheckpointReplacesPreviousPositionForSameFile() = runTest {
        val engine = MockEngine { respond("", HttpStatusCode.NoContent) }
        val api = FerocastApi({ "https://example.test" }, { "token" }, httpClient = mockClient(engine))
        val storage = FakeProgressStorage()
        val store = PlaybackProgressStore(api, storage, { "https://example.test" }, autoStart = false)
        try {
            store.record(ViewedEntry("hash", 0, 10.0))
            store.record(ViewedEntry("hash", 0, 80.0))
            assertTrue(storage.read()!!.contains("80.0"))
            assertFalse(storage.read()!!.contains("10.0"))
        } finally {
            store.close()
            api.close()
        }
    }

    @Test
    fun checkpointForAnotherServerIsNotSentToCurrentServer() = runTest {
        var requests = 0
        val engine = MockEngine { requests++; respond("", HttpStatusCode.NoContent) }
        val api = FerocastApi({ "https://example.test" }, { "token" }, httpClient = mockClient(engine))
        val storage = FakeProgressStorage()
        var server = "https://one.test"
        val store = PlaybackProgressStore(api, storage, { server }, autoStart = false)
        try {
            store.record(ViewedEntry("hash", 0, 10.0))
            server = "https://two.test"
            assertTrue(store.flushOnce())
            assertEquals(0, requests)
            assertNotNull(storage.read())
        } finally {
            store.close()
            api.close()
        }
    }

    private fun mockClient(engine: MockEngine): HttpClient = HttpClient(engine) {
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
    }

    private class FakeProgressStorage : PlaybackProgressStorage {
        private var value: String? = null
        override fun read(): String? = value
        override fun write(value: String?) { this.value = value }
    }
}
