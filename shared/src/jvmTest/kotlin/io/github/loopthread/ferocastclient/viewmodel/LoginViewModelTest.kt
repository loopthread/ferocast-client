package io.github.loopthread.ferocastclient.viewmodel

import androidx.lifecycle.viewModelScope
import io.github.loopthread.ferocastclient.data.api.ApiContract
import io.github.loopthread.ferocastclient.data.api.SessionEvent
import io.github.loopthread.ferocastclient.data.model.MeResponse
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {
    @Test
    fun serverEditDuringLoginCannotRedirectTokenValidation() = runMainTest {
        val loginGate = CompletableDeferred<Unit>()
        val hosts = mutableListOf<String>()
        val engine = MockEngine { request ->
            hosts += request.url.host
            when (request.url.encodedPath) {
                "/health" -> respond("""{"status":"ok","name":"ferocast","api_version":"1.0.0"}""", headers = jsonHeaders)
                "/api/v1/auth/options" -> respond("""{"allow_signup":false}""", headers = jsonHeaders)
                "/api/v1/auth/login" -> {
                    loginGate.await()
                    respond("""{"token":"issued-token","username":"user","role":"user"}""", headers = jsonHeaders)
                }
                "/api/v1/auth/me" -> respond("""{"username":"user","role":"user"}""", headers = jsonHeaders)
                else -> respond("", HttpStatusCode.NotFound)
            }
        }
        val tokens = FakeTokenStore()
        val servers = FakeServerUrlStore("https://first.test")
        val container = testContainer(engine, tokens, servers)
        val viewModel = LoginViewModel(container)
        try {
            runCurrent()
            viewModel.onUsernameChange("user")
            viewModel.onPasswordChange("password")
            viewModel.login()
            runCurrent()
            viewModel.onServerUrlChange("https://attacker.test")
            assertEquals("https://first.test", viewModel.state.value.serverUrl)
            loginGate.complete(Unit)
            runCurrent()
            assertEquals("user", viewModel.state.value.user?.username)
            assertEquals("issued-token", tokens.currentToken)
            assertEquals("https://first.test", servers.value)
            assertTrue(hosts.isNotEmpty())
            assertTrue(hosts.all { it == "first.test" })
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
        }
    }

    @Test
    fun logoutClearsEveryWindowBeforeSlowServerCompletes() = runMainTest {
        val logoutGate = CompletableDeferred<Unit>()
        val engine = MockEngine { request ->
            if (request.url.encodedPath == "/api/v1/auth/logout") {
                logoutGate.await()
                respond("", HttpStatusCode.NoContent)
            } else {
                respond("{}", HttpStatusCode.NotFound)
            }
        }
        val tokens = FakeTokenStore("token")
        val container = testContainer(engine, tokens)
        val events = mutableListOf<SessionEvent>()
        val collector = backgroundScope.launch { container.sessionEvents.collect { events += it } }
        try {
            val logout = launch { container.logout() }
            runCurrent()
            assertNull(tokens.currentToken)
            assertFalse(logout.isCompleted)
            assertTrue(events.contains(SessionEvent.SignedOut))
            logoutGate.complete(Unit)
            runCurrent()
            assertTrue(logout.isCompleted)
        } finally {
            collector.cancel()
            container.close()
        }
    }

    @Test
    fun signInIsBroadcastToAllWindowCollectors() = runMainTest {
        val container = testContainer(MockEngine { respond("{}", HttpStatusCode.NotFound) })
        val first = mutableListOf<SessionEvent>()
        val second = mutableListOf<SessionEvent>()
        val firstCollector = backgroundScope.launch { container.sessionEvents.collect { first += it } }
        val secondCollector = backgroundScope.launch { container.sessionEvents.collect { second += it } }
        try {
            runCurrent()
            val user = MeResponse("user", "admin")
            container.completeSignIn(user)
            runCurrent()
            assertEquals(listOf<SessionEvent>(SessionEvent.SignedIn(user)), first.toList())
            assertEquals(first.toList(), second.toList())
        } finally {
            firstCollector.cancel()
            secondCollector.cancel()
            container.close()
        }
    }

    @Test
    fun rejectedSignInShowsCredentialGuidance() = runMainTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/health" -> respond("""{"status":"ok","name":"ferocast","api_version":"1.0.0"}""", headers = jsonHeaders)
                "/api/v1/auth/options" -> respond("""{"allow_signup":false}""", headers = jsonHeaders)
                "/api/v1/auth/login" -> respond(
                    content = """{"error":"Invalid credentials"}""",
                    status = HttpStatusCode.Unauthorized,
                    headers = jsonHeaders,
                )
                else -> respond("", HttpStatusCode.NotFound)
            }
        }
        val container = testContainer(engine)
        val viewModel = LoginViewModel(container)
        try {
            runCurrent()
            viewModel.onUsernameChange("user")
            viewModel.onPasswordChange("wrong")
            viewModel.login()
            runCurrent()

            assertEquals(
                "The username or password is incorrect. Please try again.",
                viewModel.state.value.error,
            )
            assertFalse(viewModel.state.value.isLoading)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
        }
    }

    @Test
    fun signInWithoutExceptionMessageShowsConnectionGuidance() = runMainTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/health" -> respond("""{"status":"ok","name":"ferocast","api_version":"1.0.0"}""", headers = jsonHeaders)
                "/api/v1/auth/options" -> respond("""{"allow_signup":false}""", headers = jsonHeaders)
                else -> throw IllegalStateException()
            }
        }
        val container = testContainer(engine)
        val viewModel = LoginViewModel(container)
        try {
            runCurrent()
            viewModel.onUsernameChange("user")
            viewModel.onPasswordChange("password")
            viewModel.login()
            runCurrent()

            assertEquals(
                "Couldn't sign in. Check your connection and try again.",
                viewModel.state.value.error,
            )
            assertFalse(viewModel.state.value.isLoading)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
        }
    }

    @Test
    fun compatibleApiVersionAllowsSignIn() = runMainTest {
        val requests = mutableListOf<String>()
        val engine = signingInEngine(requests, """{"status":"ok","name":"ferocast","api_version":"1.4.0"}""")
        val container = testContainer(engine)
        val viewModel = LoginViewModel(container)
        try {
            runCurrent()
            viewModel.onUsernameChange("user")
            viewModel.onPasswordChange("password")
            viewModel.login()
            runCurrent()

            assertEquals("user", viewModel.state.value.user?.username)
            assertTrue(requests.contains("POST /api/v1/auth/login"))
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
        }
    }

    @Test
    fun incompatibleApiVersionRejectsCredentialsBeforeLogin() = runMainTest {
        val requests = mutableListOf<String>()
        val tokens = FakeTokenStore()
        val engine = MockEngine { request ->
            requests += "${request.method.value} ${request.url.encodedPath}"
            when (request.url.encodedPath) {
                "/health" -> respond("""{"status":"ok","name":"ferocast","api_version":"2.0.0"}""", headers = jsonHeaders)
                "/api/v1/auth/options" -> respond("""{"allow_signup":false}""", headers = jsonHeaders)
                else -> respond("", HttpStatusCode.NotFound)
            }
        }
        val container = testContainer(engine, tokens)
        val viewModel = LoginViewModel(container)
        try {
            runCurrent()
            viewModel.onUsernameChange("user")
            viewModel.onPasswordChange("password")
            viewModel.login()
            runCurrent()

            assertEquals(ApiContract.mismatchMessage("2.0.0"), viewModel.state.value.error)
            assertFalse(requests.any { it.contains("/api/v1/auth/login") })
            assertNull(tokens.currentToken)
            assertFalse(viewModel.state.value.isLoading)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
        }
    }

    @Test
    fun incompatibleApiVersionRejectsStoredSessionBeforeMe() = runMainTest {
        val requests = mutableListOf<String>()
        val tokens = FakeTokenStore("stored-token")
        val engine = MockEngine { request ->
            requests += "${request.method.value} ${request.url.encodedPath}"
            when (request.url.encodedPath) {
                "/health" -> respond("""{"status":"ok","name":"ferocast","api_version":"2.0.0"}""", headers = jsonHeaders)
                "/api/v1/auth/options" -> respond("""{"allow_signup":false}""", headers = jsonHeaders)
                else -> respond("", HttpStatusCode.NotFound)
            }
        }
        val container = testContainer(engine, tokens)
        val viewModel = LoginViewModel(container)
        try {
            runCurrent()

            assertEquals(ApiContract.mismatchMessage("2.0.0"), viewModel.state.value.error)
            assertFalse(requests.any { it.contains("/api/v1/auth/me") })
            assertEquals("stored-token", tokens.currentToken)
            assertFalse(viewModel.state.value.isRestoring)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
        }
    }

    @Test
    fun incompatibleApiVersionRejectsSignupBeforeAccountCreation() = runMainTest {
        val requests = mutableListOf<String>()
        val tokens = FakeTokenStore()
        val engine = MockEngine { request ->
            requests += "${request.method.value} ${request.url.encodedPath}"
            when (request.url.encodedPath) {
                "/health" -> respond("""{"status":"ok","name":"ferocast","api_version":"2.0.0"}""", headers = jsonHeaders)
                "/api/v1/auth/options" -> respond("""{"allow_signup":true}""", headers = jsonHeaders)
                else -> respond("", HttpStatusCode.NotFound)
            }
        }
        val container = testContainer(engine, tokens)
        val viewModel = LoginViewModel(container)
        try {
            runCurrent()
            assertTrue(viewModel.state.value.allowSignup)
            viewModel.onUsernameChange("new-user")
            viewModel.onPasswordChange("password")
            viewModel.signup()
            runCurrent()

            assertEquals(ApiContract.mismatchMessage("2.0.0"), viewModel.state.value.error)
            assertFalse(requests.any { it.contains("/api/v1/auth/signup") })
            assertNull(tokens.currentToken)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
        }
    }

    @Test
    fun missingApiVersionIsTreatedAsLegacyServer() = runMainTest {
        val requests = mutableListOf<String>()
        val engine = signingInEngine(requests, """{"status":"ok","name":"ferocast"}""")
        val container = testContainer(engine)
        val viewModel = LoginViewModel(container)
        try {
            runCurrent()
            viewModel.onUsernameChange("user")
            viewModel.onPasswordChange("password")
            viewModel.login()
            runCurrent()

            assertEquals("user", viewModel.state.value.user?.username)
            assertTrue(requests.contains("POST /api/v1/auth/login"))
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
        }
    }

    @Test
    fun healthFailureKeepsConnectionGuidanceAndSendsNoCredentials() = runMainTest {
        val requests = mutableListOf<String>()
        val tokens = FakeTokenStore()
        val engine = MockEngine { request ->
            requests += "${request.method.value} ${request.url.encodedPath}"
            when (request.url.encodedPath) {
                "/health" -> respond("unavailable", HttpStatusCode.InternalServerError)
                "/api/v1/auth/options" -> respond("""{"allow_signup":false}""", headers = jsonHeaders)
                else -> respond("", HttpStatusCode.NotFound)
            }
        }
        val container = testContainer(engine, tokens)
        val viewModel = LoginViewModel(container)
        try {
            runCurrent()
            viewModel.onUsernameChange("user")
            viewModel.onPasswordChange("password")
            viewModel.login()
            runCurrent()

            assertEquals(
                "Couldn't sign in. Check your connection and try again.",
                viewModel.state.value.error,
            )
            assertFalse(requests.any { it.contains("/api/v1/auth/login") })
            assertNull(tokens.currentToken)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
        }
    }

    private fun signingInEngine(requests: MutableList<String>, healthBody: String): MockEngine =
        MockEngine { request ->
            requests += "${request.method.value} ${request.url.encodedPath}"
            when (request.url.encodedPath) {
                "/health" -> respond(healthBody, headers = jsonHeaders)
                "/api/v1/auth/options" -> respond("""{"allow_signup":false}""", headers = jsonHeaders)
                "/api/v1/auth/login" -> respond(
                    """{"token":"issued-token","username":"user","role":"user"}""",
                    headers = jsonHeaders,
                )
                "/api/v1/auth/me" -> respond("""{"username":"user","role":"user"}""", headers = jsonHeaders)
                else -> respond("", HttpStatusCode.NotFound)
            }
        }

    private companion object {
        val jsonHeaders = headersOf("Content-Type", "application/json")
    }
}
