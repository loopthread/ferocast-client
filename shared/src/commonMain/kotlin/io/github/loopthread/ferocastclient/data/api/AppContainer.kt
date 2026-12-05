package io.github.loopthread.ferocastclient.data.api

import io.github.loopthread.ferocastclient.data.model.MeResponse
import io.github.loopthread.ferocastclient.data.storage.PlaybackProgressStorage
import io.github.loopthread.ferocastclient.data.storage.PlatformPlaybackProgressStorage
import io.github.loopthread.ferocastclient.data.storage.ServerUrlStorage
import io.github.loopthread.ferocastclient.data.storage.ServerUrlStore
import io.github.loopthread.ferocastclient.data.storage.TokenStorage
import io.github.loopthread.ferocastclient.data.storage.TokenStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withTimeout

sealed interface SessionEvent {
    data class SignedIn(val user: MeResponse) : SessionEvent
    data object SignedOut : SessionEvent
    data object Expired : SessionEvent
}

class AppContainer(
    val tokenStorage: TokenStore,
    private val serverUrlStorage: ServerUrlStore = ServerUrlStorage(),
    httpClient: io.ktor.client.HttpClient? = null,
    progressStorage: PlaybackProgressStorage = PlatformPlaybackProgressStorage(),
) {
    private val _sessionExpired = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** Emits when the server rejects the stored token mid-session. The token is already cleared. */
    val sessionExpired: SharedFlow<Unit> = _sessionExpired.asSharedFlow()

    private val _sessionEvents = MutableSharedFlow<SessionEvent>(extraBufferCapacity = 8)
    val sessionEvents: SharedFlow<SessionEvent> = _sessionEvents.asSharedFlow()

    private var sessionExpiredNotice = false

    /** API versions already read from `/health`, keyed by normalized server URL. */
    private val apiVersions = mutableMapOf<String, String>()

    var serverUrl: String = serverUrlStorage.getServerUrl()?.takeIf { it.isNotBlank() } ?: DEFAULT_SERVER_URL
        internal set
    val api: FerocastApi = FerocastApi(
        baseUrlProvider = { serverUrl },
        tokenProvider = { tokenStorage.getToken() },
        onUnauthorized = { clearSession(expired = true) },
        httpClient = httpClient,
    )

    val playbackProgress = PlaybackProgressStore(
        api = api,
        storage = progressStorage,
        serverUrlProvider = { serverUrl },
    )

    /** Saves the address used by a completed sign-in, never a subsequently edited draft. */
    fun rememberServerUrl(url: String = serverUrl) {
        if (url == serverUrl) serverUrlStorage.setServerUrl(url)
    }

    /** Last API version seen for [serverUrl], or null if this process has not checked it yet. */
    fun cachedApiVersion(serverUrl: String = this.serverUrl): String? =
        apiVersions[serverUrl.trimEnd('/')]

    /** Records a successful `/health` read so other windows on this server skip the handshake. */
    fun rememberApiVersion(serverUrl: String, apiVersion: String) {
        apiVersions[serverUrl.trimEnd('/')] = apiVersion
    }

    /** Broadcasts a successful sign-in/restore so every open window updates its auth state. */
    fun completeSignIn(user: MeResponse) {
        _sessionEvents.tryEmit(SessionEvent.SignedIn(user))
    }

    /** Clears local auth and tells every open window. Safe to call more than once. */
    fun clearSession(expired: Boolean = false) {
        tokenStorage.setToken(null)
        if (expired) {
            sessionExpiredNotice = true
            _sessionExpired.tryEmit(Unit)
        }
        _sessionEvents.tryEmit(if (expired) SessionEvent.Expired else SessionEvent.SignedOut)
    }

    /** Called by the UI when an active session ends, so the next sign-in screen can explain why. */
    fun markSessionExpired() {
        sessionExpiredNotice = true
    }

    /** Returns true once after [markSessionExpired], so the notice shows on the next sign-in screen only. */
    fun consumeSessionExpiredNotice(): Boolean {
        val pending = sessionExpiredNotice
        sessionExpiredNotice = false
        return pending
    }

    suspend fun logout() {
        val token = tokenStorage.getToken()
        // Update every window immediately; server revocation is best-effort and bounded.
        clearSession()
        try {
            withTimeout(5_000) { api.logout(token) }
        } catch (_: TimeoutCancellationException) {
            // Local sign-out is already complete when the server is unreachable.
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Local sign-out is already complete when the server is unreachable.
        }
    }

    fun close() {
        playbackProgress.close()
        api.close()
    }

    companion object {
        const val DEFAULT_SERVER_URL = "http://127.0.0.1:8090"
    }
}
