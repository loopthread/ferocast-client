package io.github.loopthread.ferocastclient.data.api

import io.github.loopthread.ferocastclient.data.model.ViewedEntry
import io.github.loopthread.ferocastclient.data.storage.PlaybackProgressStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class PendingProgress(
    @kotlinx.serialization.SerialName("server_url") val serverUrl: String,
    val entry: ViewedEntry,
)

/**
 * Checkpoints are written locally before any network request. Failed writes remain queued across
 * process restarts and are retried by an application-owned scope, not a screen's disposable scope.
 */
class PlaybackProgressStore(
    private val api: FerocastApi,
    private val storage: PlaybackProgressStorage,
    private val serverUrlProvider: () -> String,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    autoStart: Boolean = true,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()

    init {
        if (autoStart) {
            scope.launch {
                while (scope.isActive) {
                    flushOnce()
                    delay(15_000)
                }
            }
        }
    }

    suspend fun record(entry: ViewedEntry) {
        if (entry.hash.isBlank() || !entry.timeCode.isFinite() || entry.timeCode <= 0.0) return
        mutex.withLock {
            val server = serverUrlProvider()
            val pending = readPending().toMutableList()
            pending.removeAll { it.serverUrl == server && it.entry.hash == entry.hash && it.entry.fileIndex == entry.fileIndex }
            pending += PendingProgress(server, entry)
            storage.write(json.encodeToString(pending))
        }
    }

    /** Queues a final checkpoint on the application scope, which survives screen disposal. */
    fun checkpoint(entry: ViewedEntry) {
        scope.launch { record(entry) }
    }

    suspend fun flushOnce(): Boolean = mutex.withLock {
        val server = serverUrlProvider()
        val pending = readPending()
        val eligible = pending.filter { it.serverUrl == server }
        if (eligible.isEmpty()) return@withLock true
        val completed = mutableSetOf<PendingProgress>()
        var failed = false
        for (item in eligible) {
            try {
                api.markViewed(item.entry)
                completed += item
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            }
        }
        if (completed.isNotEmpty()) {
            val remaining = pending.filterNot { it in completed }
            storage.write(if (remaining.isEmpty()) null else json.encodeToString(remaining))
        }
        !failed
    }

    fun close() {
        scope.cancel()
    }

    private fun readPending(): List<PendingProgress> {
        val raw = storage.read() ?: return emptyList()
        return runCatching { json.decodeFromString<List<PendingProgress>>(raw) }.getOrDefault(emptyList())
    }
}
