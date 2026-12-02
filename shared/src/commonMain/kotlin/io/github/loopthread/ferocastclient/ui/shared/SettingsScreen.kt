package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.model.MeResponse
import io.github.loopthread.ferocastclient.data.storage.ThemeMode
import io.github.loopthread.ferocastclient.data.updater.currentAppVersion
import io.github.loopthread.ferocastclient.platform.openUrl
import io.github.loopthread.ferocastclient.ui.LocalRailFocused
import io.github.loopthread.ferocastclient.viewmodel.UpdateViewModel

@Composable
fun SettingsScreen(
    container: AppContainer,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    currentUser: MeResponse?,
    onLogout: () -> Unit,
    onChangeServer: (String) -> Unit = {},
    onOpenAdmin: () -> Unit = {},
    updateViewModel: UpdateViewModel? = null,
    config: PlatformUiConfig = LocalPlatformUiConfig.current,
    showHeader: Boolean = config.isTv,
) {
    var showLogoutConfirm by rememberSaveable { mutableStateOf(false) }
    var showServerDialog by rememberSaveable { mutableStateOf(false) }
    var serverDraft by rememberSaveable { mutableStateOf(container.serverUrl) }
    var serverError by rememberSaveable { mutableStateOf<String?>(null) }
    val serverEditing = remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val railFocused = LocalRailFocused.current
    val scrollState = rememberScrollState()
    val firstContentFocus = remember { FocusRequester() }
    val serverFocus = remember { FocusRequester() }
    val logoutFocus = remember { FocusRequester() }
    val cancelFocus = remember { FocusRequester() }
    val isAdmin = currentUser?.role.equals("admin", ignoreCase = true)
    // With no admin button, the server action is the first control on TV.
    val serverReturnFocus = if (isAdmin) serverFocus else firstContentFocus
    var initialFocusDone by remember { mutableStateOf(false) }
    var screenHasFocus by remember { mutableStateOf(false) }
    var firstControlFocused by remember { mutableStateOf(false) }
    var dialogReturnFocus by remember { mutableStateOf<FocusRequester?>(null) }

    LaunchedEffect(isAdmin, screenHasFocus, railFocused.value, config.isTv) {
        if (config.isTv && !initialFocusDone && !screenHasFocus && !railFocused.value) {
            initialFocusDone = firstContentFocus.requestFocusWhenReady()
        }
    }
    LaunchedEffect(firstControlFocused) {
        // The first control represents the top of the page. Reaching it with Up must also
        // reveal the account/header content above it, even after visiting the last control.
        if (config.isTv && firstControlFocused) scrollState.animateScrollTo(0)
    }
    LaunchedEffect(showLogoutConfirm, showServerDialog, config.isTv) {
        if (!config.isTv) return@LaunchedEffect
        if (showLogoutConfirm || showServerDialog) {
            cancelFocus.requestFocusWhenReady()
        } else {
            dialogReturnFocus?.let { focus ->
                dialogReturnFocus = null
                focus.requestFocusWhenReady()
            }
        }
    }

    fun dismissServerDialog() {
        dialogReturnFocus = if (config.isTv) serverReturnFocus else null
        showServerDialog = false
    }

    fun dismissLogoutDialog() {
        dialogReturnFocus = if (config.isTv) logoutFocus else null
        showLogoutConfirm = false
    }

    fun runUpdateAction(action: () -> Unit) {
        // Checking/downloading replaces the update button. Move to its next neighbour first
        // instead of leaving focus attached to a composable that is about to be unmounted.
        if (config.isTv) logoutFocus.requestFocus()
        action()
    }

    Box(
        modifier = Modifier.fillMaxSize().onFocusChanged { screenHasFocus = it.hasFocus },
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = if (config.isTv) 40.dp else 16.dp, vertical = if (config.isTv) 24.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (showHeader) {
                SharedScreenHeader(title = "Settings")
            }
            SettingsCard(title = "Account", icon = AppIcons.Person) {
                SettingsRow(
                    icon = AppIcons.Person,
                    label = "Username",
                    value = currentUser?.username ?: "Unknown user",
                )
                currentUser?.role?.takeIf { it.isNotBlank() }?.let {
                    SettingsRow(
                        icon = if (it.equals("admin", ignoreCase = true)) AppIcons.Admin else AppIcons.Person,
                        label = "Role",
                        value = it.replaceFirstChar { char -> char.uppercase() },
                    )
                }
                if (isAdmin) {
                    OutlinedButton(
                        onClick = onOpenAdmin,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .then(if (config.isTv) Modifier.focusRequester(firstContentFocus) else Modifier)
                            .then(
                                if (config.isTv) {
                                    Modifier.onFocusChanged { firstControlFocused = it.isFocused }
                                } else {
                                    Modifier
                                },
                            )
                            .then(if (config.isTv) Modifier.focusHighlight() else Modifier),
                    ) {
                        Icon(AppIcons.Admin, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open admin settings")
                    }
                }
            }
            // TV keeps a single, predictable theme (Ferocast Dark), so the
            // selector would only add a remote-unfriendly dead end.
            if (!config.isTv) {
                SettingsCard(title = "Appearance", icon = AppIcons.Settings) {
                    Text("Theme", style = MaterialTheme.typography.titleMedium)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        ThemeMode.entries.forEachIndexed { index, mode ->
                            SegmentedButton(
                                selected = themeMode == mode,
                                onClick = { onThemeModeChange(mode) },
                                shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(mode.displayName)
                            }
                        }
                    }
                    SettingsNote(
                        text = "Ferocast Dark is the signature look. Ferocast Light keeps the same accents on a bright background.",
                        icon = AppIcons.Info,
                    )
                }
            }
            SettingsCard(title = "Server", icon = AppIcons.Server) {
                SettingsRow(
                    icon = AppIcons.Server,
                    label = "Connected server",
                    value = container.serverUrl,
                )
                SettingsNote(
                    text = "Changing servers signs you out and clears the current token before reconnecting.",
                    icon = AppIcons.Info,
                )
                OutlinedButton(
                    onClick = {
                        serverDraft = container.serverUrl
                        serverError = null
                        serverEditing.value = false
                        dialogReturnFocus = null
                        showServerDialog = true
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .then(if (config.isTv) Modifier.focusRequester(serverReturnFocus) else Modifier)
                        .then(
                            if (config.isTv && !isAdmin) {
                                Modifier.onFocusChanged { firstControlFocused = it.isFocused }
                            } else {
                                Modifier
                            },
                        )
                        .then(if (config.isTv) Modifier.focusHighlight() else Modifier),
                ) {
                    Icon(AppIcons.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Change server")
                }
            }
            updateViewModel?.let { viewModel ->
                val updateState by viewModel.state.collectAsState()
                UpdateSettingsCard(
                    state = updateState,
                    currentVersion = remember { currentAppVersion() },
                    onCheck = { runUpdateAction(viewModel::check) },
                    onInstall = { runUpdateAction(viewModel::install) },
                    onOpenReleasePage = config.releasePageUrl?.let { url ->
                        { openUrl(url) }
                    },
                )
            }
            OutlinedButton(
                onClick = {
                    dialogReturnFocus = null
                    showLogoutConfirm = true
                },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .then(if (config.isTv) Modifier.focusRequester(logoutFocus) else Modifier)
                    .then(if (config.isTv) Modifier.focusHighlight() else Modifier),
            ) {
                Icon(AppIcons.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Log out")
            }
        }
    }

    if (showServerDialog) {
        AlertDialog(
            onDismissRequest = ::dismissServerDialog,
            icon = { Icon(AppIcons.Server, contentDescription = null) },
            title = { Text("Change server") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Enter another Ferocast server address. You will be signed out and returned to the sign-in screen.")
                    OutlinedTextField(
                        value = serverDraft,
                        onValueChange = {
                            serverDraft = it
                            serverError = null
                        },
                        label = { Text("Server URL") },
                        leadingIcon = { Icon(AppIcons.Server, contentDescription = null) },
                        singleLine = true,
                        readOnly = config.isTv && !serverEditing.value,
                        supportingText = tvEditSupportingText(serverEditing.value),
                        modifier = Modifier
                            .fillMaxWidth()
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
                    serverError?.let {
                        ErrorState(
                            message = it,
                            modifier = Modifier.semantics(mergeDescendants = true) {
                                liveRegion = LiveRegionMode.Polite
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val normalized = serverDraft.trim().trimEnd('/')
                        if (normalized.startsWith("http://") || normalized.startsWith("https://")) {
                            dialogReturnFocus = null
                            showServerDialog = false
                            onChangeServer(normalized)
                        } else {
                            serverError = "Enter a valid HTTP or HTTPS server URL"
                        }
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .then(if (config.isTv) Modifier.focusHighlight() else Modifier),
                ) {
                    Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Change server")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = ::dismissServerDialog,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .focusRequester(cancelFocus)
                        .then(if (config.isTv) Modifier.focusHighlight() else Modifier),
                ) { Text("Cancel") }
            },
        )
    }

    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = ::dismissLogoutDialog,
            icon = { Icon(AppIcons.Logout, contentDescription = null) },
            title = { Text("Log out?") },
            text = { Text("You will need to sign in again to use Ferocast.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        dialogReturnFocus = null
                        showLogoutConfirm = false
                        onLogout()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .then(if (config.isTv) Modifier.focusHighlight() else Modifier),
                ) {
                    Icon(AppIcons.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Log out")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = ::dismissLogoutDialog,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .then(if (config.isTv) Modifier.focusRequester(cancelFocus) else Modifier)
                        .then(if (config.isTv) Modifier.focusHighlight() else Modifier),
                ) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            content()
        }
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { }
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp).padding(top = 2.dp),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(text = value, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun SettingsNote(
    text: String,
    icon: ImageVector = AppIcons.Info,
) {
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp).padding(top = 2.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
