package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.lifecycle.viewModelScope
import io.github.loopthread.ferocastclient.ui.shared.theme.FerocastTheme
import io.github.loopthread.ferocastclient.viewmodel.LoginViewModel
import io.github.loopthread.ferocastclient.viewmodel.testContainer
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class FocusTest {
    @Test
    fun centerOnTrailingButtonClearsInsteadOfStartingTextFieldEditing() = runComposeUiTest {
        var cleared by mutableStateOf(false)
        val editing = mutableStateOf(false)
        setContent {
            val clearFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { clearFocus.requestFocusWhenReady() }
            FerocastTheme {
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = "query",
                        onValueChange = {},
                        readOnly = !editing.value,
                        modifier = Modifier.editOnCenter(editing),
                        trailingIcon = {
                            IconButton(
                                onClick = { cleared = true },
                                modifier = Modifier
                                    .focusRequester(clearFocus)
                                    .onCenterActivate { cleared = true },
                            ) {
                                Icon(AppIcons.Close, contentDescription = "Clear")
                            }
                        },
                    )
                }
            }
        }

        val clearButton = onNodeWithContentDescription("Clear")
        clearButton.assertIsFocused()
        clearButton.performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }

        assertTrue(cleared)
        assertFalse(editing.value)
    }

    @Test
    fun freshTvLoginFocusesServerFieldInsteadOfDisabledSignIn() = runComposeUiTest {
        Dispatchers.setMain(Dispatchers.Unconfined)
        val engine = MockEngine {
            respond(
                content = """{"allow_signup":false}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val container = testContainer(engine)
        val viewModel = LoginViewModel(container)
        val config = PlatformUiConfig(isTv = true)
        try {
            setContent {
                FerocastTheme(config = config) {
                    CompositionLocalProvider(LocalPlatformUiConfig provides config) {
                        LoginScreen(viewModel = viewModel, config = config)
                    }
                }
            }

            onNodeWithText("Server URL").assertIsFocused()
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
            Dispatchers.resetMain()
        }
    }
}
