package io.github.loopthread.ferocastclient.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.loopthread.ferocastclient.data.api.ApiContract
import io.github.loopthread.ferocastclient.data.api.ApiException
import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.api.FerocastApi
import io.github.loopthread.ferocastclient.data.model.AuthOptions
import io.github.loopthread.ferocastclient.data.model.AuthResponse
import io.github.loopthread.ferocastclient.data.model.MeResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class LoginUiState(
    val serverUrl: String = AppContainer.DEFAULT_SERVER_URL,
    val username: String = "",
    val password: String = "",
    val allowSignup: Boolean = false,
    val isLoading: Boolean = false,
    val isRestoring: Boolean = false,
    val isLoggingOut: Boolean = false,
    val error: String? = null,
    val user: MeResponse? = null,
) {
    val isBusy: Boolean get() = isLoading || isRestoring || isLoggingOut
}

private sealed interface ApiVersionCheck {
    data object Compatible : ApiVersionCheck
    data class Incompatible(val message: String) : ApiVersionCheck
    data object Unreachable : ApiVersionCheck
}

class LoginViewModel(
    private val container: AppContainer,
) : ViewModel() {
    private val api: FerocastApi get() = container.api
    private val tokenStorage get() = container.tokenStorage
    private val _state = MutableStateFlow(
        LoginUiState(
            serverUrl = container.serverUrl,
            isRestoring = !tokenStorage.getToken().isNullOrBlank(),
            error = if (container.consumeSessionExpiredNotice()) SESSION_EXPIRED_MESSAGE else null,
        ),
    )
    val state: StateFlow<LoginUiState> = _state.asStateFlow()
    private var authOptionsJob: Job? = null

    init {
        viewModelScope.launch {
            runCatching { api.authOptions() }
                .onSuccess { opts: AuthOptions ->
                    _state.value = _state.value.copy(allowSignup = opts.allowSignup)
                }
            restoreSession()
        }
    }

    private suspend fun restoreSession() {
        val token = tokenStorage.getToken()
        val server = container.serverUrl
        if (token.isNullOrBlank()) {
            _state.value = _state.value.copy(isRestoring = false)
            return
        }
        val check = checkApiVersion(server)
        if (check is ApiVersionCheck.Incompatible) {
            _state.value = _state.value.copy(isRestoring = false, error = check.message)
            return
        }
        // An unreachable /health falls through to me(), which keeps the existing
        // connection guidance and still works with servers that predate /health.
        runCatching { api.me() }
            .onSuccess { me ->
                if (container.serverUrl == server && tokenStorage.getToken() == token) {
                    container.completeSignIn(me)
                    _state.value = _state.value.copy(isRestoring = false, user = me, error = null)
                } else {
                    _state.value = _state.value.copy(isRestoring = false)
                }
            }
            .onFailure { error ->
                // Only a rejected token is discarded. An unreachable server keeps it,
                // so the next launch can try again. Never clear a newer window's token.
                val expired = error is ApiException && error.status == 401
                if (expired && container.serverUrl == server && tokenStorage.getToken() == token) {
                    container.clearSession(expired = true)
                }
                _state.value = _state.value.copy(
                    isRestoring = false,
                    error = when {
                        _state.value.user != null -> null
                        expired -> SESSION_EXPIRED_MESSAGE
                        else -> "Couldn't reach the server to restore your session. Check the server address and sign in."
                    },
                )
            }
    }

    /** Edits a draft only; the active server is pinned when an auth request starts. */
    fun onServerUrlChange(v: String) {
        if (_state.value.isBusy) return
        val draft = v.trim()
        _state.value = _state.value.copy(serverUrl = draft, allowSignup = false, error = null)
        authOptionsJob?.cancel()
        if (draft.isBlank()) return
        authOptionsJob = viewModelScope.launch {
            delay(400)
            runCatching { api.authOptions(draft) }
                .onSuccess { opts ->
                    if (_state.value.serverUrl == draft) {
                        _state.value = _state.value.copy(allowSignup = opts.allowSignup)
                    }
                }
        }
    }

    fun onUsernameChange(v: String) {
        if (!_state.value.isBusy) _state.value = _state.value.copy(username = v)
    }

    fun onPasswordChange(v: String) {
        if (!_state.value.isBusy) _state.value = _state.value.copy(password = v)
    }

    fun login() {
        if (_state.value.isBusy) return
        val s = _state.value
        if (s.username.isBlank() || s.password.isBlank()) {
            _state.value = s.copy(error = "Username and password required")
            return
        }
        val server = normalizeServerUrl(s.serverUrl) ?: run {
            _state.value = s.copy(error = "Enter a valid HTTP or HTTPS server URL")
            return
        }
        authenticate(server, "Couldn't sign in. Check your connection and try again.") {
            api.login(s.username, s.password)
        }
    }

    fun signup() {
        if (_state.value.isBusy || !_state.value.allowSignup) return
        val s = _state.value
        if (s.username.isBlank() || s.password.isBlank()) {
            _state.value = s.copy(error = "Username and password required")
            return
        }
        val server = normalizeServerUrl(s.serverUrl) ?: run {
            _state.value = s.copy(error = "Enter a valid HTTP or HTTPS server URL")
            return
        }
        authenticate(server, "Couldn't create your account. Check your connection and try again.") {
            api.signup(s.username, s.password)
        }
    }

    /** Reads `/health` at most once per server per process, then enforces the API major. */
    private suspend fun checkApiVersion(server: String): ApiVersionCheck {
        val known = container.cachedApiVersion(server)
        if (known != null) {
            return if (ApiContract.isCompatible(known)) {
                ApiVersionCheck.Compatible
            } else {
                ApiVersionCheck.Incompatible(ApiContract.mismatchMessage(known))
            }
        }
        return try {
            val version = api.health(server).apiVersion
            container.rememberApiVersion(server, version)
            if (ApiContract.isCompatible(version)) {
                ApiVersionCheck.Compatible
            } else {
                ApiVersionCheck.Incompatible(ApiContract.mismatchMessage(version))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ApiVersionCheck.Unreachable
        }
    }

    private fun authenticate(server: String, fallbackMessage: String, request: suspend () -> AuthResponse) {
        authOptionsJob?.cancel()
        // Never leave a token issued by the previous server attached to a new draft.
        if (tokenStorage.getToken() != null || container.serverUrl != server) container.clearSession()
        container.serverUrl = server
        _state.value = _state.value.copy(serverUrl = server, isLoading = true, error = null)
        viewModelScope.launch {
            var savedToken: String? = null
            try {
                when (val check = checkApiVersion(server)) {
                    is ApiVersionCheck.Incompatible -> {
                        if (container.serverUrl == server) {
                            _state.value = _state.value.copy(isLoading = false, error = check.message)
                        }
                        return@launch
                    }
                    ApiVersionCheck.Unreachable -> {
                        if (container.serverUrl == server) {
                            _state.value = _state.value.copy(isLoading = false, error = fallbackMessage)
                        }
                        return@launch
                    }
                    ApiVersionCheck.Compatible -> Unit
                }
                val response = request()
                savedToken = response.token
                tokenStorage.setToken(response.token)
                val me = api.me()
                if (container.serverUrl != server || tokenStorage.getToken() != response.token) {
                    // A different window/server won while this request was in flight.
                    return@launch
                }
                container.rememberServerUrl(server)
                container.completeSignIn(me)
                _state.value = _state.value.copy(isLoading = false, user = me, password = "")
            } catch (e: CancellationException) {
                if (savedToken != null && container.serverUrl == server && tokenStorage.getToken() == savedToken) {
                    tokenStorage.setToken(null)
                }
                throw e
            } catch (e: Exception) {
                if (savedToken != null && container.serverUrl == server && tokenStorage.getToken() == savedToken) {
                    tokenStorage.setToken(null)
                }
                _state.value = _state.value.copy(
                    isLoading = false,
                    error = friendlyAuthError(e, fallbackMessage),
                )
            } finally {
                if (_state.value.isLoading) _state.value = _state.value.copy(isLoading = false)
            }
        }
    }

    /** Awaited by the caller so navigation does not reset before local auth is cleared. */
    suspend fun logout() {
        if (_state.value.isLoggingOut) return
        _state.value = _state.value.copy(isLoggingOut = true, error = null)
        try {
            container.logout()
        } finally {
            _state.value = _state.value.copy(isLoggingOut = false, user = null, password = "")
        }
    }

    /** Changes servers as an explicit session transition; the old token is revoked/cleared first. */
    suspend fun changeServer(url: String) {
        if (_state.value.isBusy) return
        val normalized = normalizeServerUrl(url) ?: run {
            _state.value = _state.value.copy(error = "Enter a valid HTTP or HTTPS server URL")
            return
        }
        _state.value = _state.value.copy(serverUrl = normalized, isLoggingOut = true, error = null)
        try {
            container.logout()
        } finally {
            _state.value = _state.value.copy(serverUrl = normalized, user = null, isLoggingOut = false, password = "")
        }
    }

    fun onAuthenticated(user: MeResponse) {
        _state.value = _state.value.copy(user = user, isRestoring = false, isLoading = false, error = null)
    }

    fun onSignedOut() {
        _state.value = _state.value.copy(user = null, password = "")
    }

    /** Clears UI authentication after the API layer has already rejected and removed the token. */
    fun onSessionExpired() {
        _state.value = _state.value.copy(
            user = null,
            isLoggingOut = false,
            password = "",
            error = SESSION_EXPIRED_MESSAGE,
        )
    }

    private fun normalizeServerUrl(value: String): String? {
        val normalized = value.trim().trimEnd('/')
        return normalized.takeIf { it.startsWith("http://") || it.startsWith("https://") }
    }

    private fun friendlyAuthError(error: Exception, fallbackMessage: String): String {
        if (error !is ApiException) return fallbackMessage
        return when (error.status) {
            401 -> "The username or password is incorrect. Please try again."
            429 -> "Too many attempts. Please wait a minute and try again."
            else -> error.message?.trim()?.takeIf {
                it.isNotEmpty() && !it.equals("null", ignoreCase = true) &&
                    !it.equals("unknown error", ignoreCase = true)
            } ?: fallbackMessage
        }
    }

    companion object {
        const val SESSION_EXPIRED_MESSAGE = "Your session has expired. Please sign in again."
    }
}
