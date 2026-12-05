package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.loopthread.ferocastclient.viewmodel.LoginViewModel

@Composable
fun LoginScreen(
    viewModel: LoginViewModel,
    config: PlatformUiConfig = LocalPlatformUiConfig.current,
) {
    val state by viewModel.state.collectAsState()
    val focusManager = LocalFocusManager.current
    val serverFocus = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    val serverEditing = remember { mutableStateOf(false) }
    val usernameEditing = remember { mutableStateOf(false) }
    val passwordEditing = remember { mutableStateOf(false) }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var creatingAccount by rememberSaveable { mutableStateOf(false) }

    @Composable
    fun UsernameField(fieldModifier: Modifier) {
        OutlinedTextField(
            value = state.username,
            onValueChange = viewModel::onUsernameChange,
            label = { Text("Username") },
            leadingIcon = { Icon(AppIcons.Person, contentDescription = null) },
            singleLine = true,
            enabled = !state.isBusy,
            readOnly = state.isBusy || (config.isTv && !usernameEditing.value),
            modifier = fieldModifier.then(
                if (config.isTv) {
                    Modifier
                        .editOnCenter(usernameEditing)
                        .moveFocusOnVerticalKeys(focusManager)
                } else {
                    Modifier
                },
            ),
        )
    }

    @Composable
    fun PasswordField(fieldModifier: Modifier) {
        OutlinedTextField(
            value = state.password,
            onValueChange = viewModel::onPasswordChange,
            label = { Text("Password") },
            singleLine = true,
            visualTransformation = if (passwordVisible) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailingIcon = {
                IconButton(
                    onClick = { passwordVisible = !passwordVisible },
                    enabled = !state.isBusy,
                    modifier = if (config.isTv) {
                        Modifier.focusHighlight(shape = CircleShape, scaleFactor = 1f)
                    } else {
                        Modifier
                    },
                ) {
                    Icon(
                        imageVector = if (passwordVisible) AppIcons.VisibilityOff else AppIcons.Visibility,
                        contentDescription = if (passwordVisible) "Hide password" else "Show password",
                    )
                }
            },
            enabled = !state.isBusy,
            readOnly = state.isBusy || (config.isTv && !passwordEditing.value),
            modifier = fieldModifier.then(
                if (config.isTv) {
                    Modifier
                        .editOnCenter(passwordEditing)
                        .moveFocusOnVerticalKeys(focusManager)
                } else {
                    Modifier
                },
            ),
        )
    }

    // The first field is always usable on a fresh TV session; the sign-in action is not.
    LaunchedEffect(state.isRestoring, state.isLoading, state.isLoggingOut) {
        if (config.isTv && !state.isBusy) {
            serverFocus.requestFocusWhenReady()
        }
    }
    Box(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentAlignment = if (config.isTv) Alignment.TopCenter else Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = if (config.isTv) 720.dp else 520.dp)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(
                    horizontal = if (config.isTv) 32.dp else 24.dp,
                    vertical = if (config.isTv) 20.dp else 32.dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = if (config.isTv) Arrangement.Top else Arrangement.Center,
        ) {
            if (config.isTv) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Ferocast,
                        contentDescription = null,
                        tint = Color.Unspecified,
                        modifier = Modifier.size(40.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "Ferocast",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            "Self-hosted torrent streaming",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            } else {
                Icon(
                    imageVector = AppIcons.Ferocast,
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(48.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "Ferocast",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    "Self-hosted torrent streaming",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(28.dp))
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            ) {
                Column(
                    modifier = Modifier.padding(if (config.isTv) 16.dp else 20.dp),
                    verticalArrangement = Arrangement.spacedBy(if (config.isTv) 10.dp else 14.dp),
                ) {
                    Text(
                        text = "Connect to your server",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        "Enter your server address and account details to continue.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (config.isTv) {
                        // One hint for the whole form instead of repeating it under every field.
                        // Reserve its line so entering edit mode does not shift the layout.
                        Box(modifier = Modifier.fillMaxWidth().heightIn(min = 18.dp)) {
                            if (!serverEditing.value && !usernameEditing.value && !passwordEditing.value) {
                                Text(
                                    "Select a field to edit",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = state.serverUrl,
                        onValueChange = viewModel::onServerUrlChange,
                        label = { Text("Server URL") },
                        placeholder = { Text("http://your-server:8090") },
                        leadingIcon = { Icon(AppIcons.Server, contentDescription = null) },
                        singleLine = true,
                        enabled = !state.isBusy,
                        readOnly = state.isBusy || (config.isTv && !serverEditing.value),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(serverFocus)
                            .then(
                                if (config.isTv) {
                                    Modifier
                                        .editOnCenter(serverEditing)
                                        .moveFocusOnVerticalKeys(focusManager)
                                } else {
                                    Modifier
                                },
                            ),
                    )
                    if (config.isTv) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            UsernameField(Modifier.weight(1f))
                            PasswordField(Modifier.weight(1f))
                        }
                    } else {
                        UsernameField(Modifier.fillMaxWidth())
                        PasswordField(Modifier.fillMaxWidth())
                    }
                    if (state.isBusy) {
                        val busyLabel = when {
                            state.isLoggingOut -> "Signing out…"
                            state.isRestoring -> "Restoring your session…"
                            creatingAccount -> "Creating account…"
                            else -> "Signing in…"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics(mergeDescendants = true) {
                                    liveRegion = LiveRegionMode.Polite
                                }
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(
                                busyLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        ) {
                            if (state.allowSignup) {
                                TextButton(
                                    onClick = {
                                        creatingAccount = true
                                        viewModel.signup()
                                    },
                                    enabled = state.username.isNotBlank() && state.password.isNotBlank(),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .then(if (config.isTv) Modifier.focusHighlight() else Modifier),
                                ) {
                                    Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Sign up")
                                }
                            }
                            Button(
                                onClick = {
                                    creatingAccount = false
                                    viewModel.login()
                                },
                                enabled = state.username.isNotBlank() && state.password.isNotBlank(),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .then(if (config.isTv) Modifier.focusHighlight() else Modifier),
                            ) { Text("Sign in") }
                        }
                    }
                    state.error?.let { message ->
                        ErrorState(
                            message = message,
                            modifier = Modifier.semantics(mergeDescendants = true) {
                                liveRegion = LiveRegionMode.Polite
                            },
                        )
                    }
                }
            }
        }
    }
}
