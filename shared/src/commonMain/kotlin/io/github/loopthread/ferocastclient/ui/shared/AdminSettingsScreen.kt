package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.loopthread.ferocastclient.viewmodel.AdminSettingsUiState
import io.github.loopthread.ferocastclient.viewmodel.AdminSettingsViewModel
import io.github.loopthread.ferocastclient.viewmodel.AdminTorznabDraft
import io.github.loopthread.ferocastclient.viewmodel.AdminTorznabTestState

@Composable
fun AdminSettingsScreen(
    viewModel: AdminSettingsViewModel,
    onBack: () -> Unit,
    config: PlatformUiConfig = LocalPlatformUiConfig.current,
    showHeader: Boolean = config.isTv,
) {
    val state by viewModel.state.collectAsState()
    val scrollState = rememberScrollState()
    val cancelDeleteFocus = remember { FocusRequester() }
    var deleteConfirmation by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(deleteConfirmation, config.isTv) {
        if (config.isTv && deleteConfirmation != null) cancelDeleteFocus.requestFocusWhenReady()
    }

    Box(
        modifier = Modifier.fillMaxSize().imePadding(),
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
                SharedScreenHeader(title = "Admin settings", onBack = onBack)
            }
            AppSettingsSection(state = state, viewModel = viewModel, config = config)
            TmdbSettingsSection(state = state, viewModel = viewModel, config = config)
            UsersSection(
                state = state,
                viewModel = viewModel,
                config = config,
                onDeleteRequest = { username -> deleteConfirmation = username },
            )
        }
    }

    deleteConfirmation?.let { username ->
        AlertDialog(
            onDismissRequest = { deleteConfirmation = null },
            icon = { Icon(AppIcons.Warning, contentDescription = null) },
            title = { Text("Delete user?") },
            text = { Text("Permanently delete $username? This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteConfirmation = null
                        viewModel.deleteUser(username)
                    },
                    enabled = state.canDeleteUser(username),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .adminFocus(config),
                ) {
                    AdminActionContent(label = "Delete", pending = false, icon = AppIcons.Delete)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { deleteConfirmation = null },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .focusRequester(cancelDeleteFocus)
                        .adminFocus(config),
                ) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun AppSettingsSection(
    state: AdminSettingsUiState,
    viewModel: AdminSettingsViewModel,
    config: PlatformUiConfig,
) {
    AdminSectionCard(title = "Server settings", icon = AppIcons.Server) {
        when {
            state.settingsLoading && !state.settingsLoaded -> AdminSectionLoading("Loading server settings…")
            else -> {
                state.settingsError?.let { message ->
                    AdminLoadError(
                        message = "Could not load server settings: $message",
                        onRetry = viewModel::loadAppSettings,
                    )
                }
                if (state.settingsLoaded) {
                    val draft = state.settingsDraft
                    val controlsEnabled = !state.settingsSaving
                    if (state.settingsDirty) {
                        AdminUnsavedChanges()
                    }
                    AdminSwitchRow(
                        label = "Allow new user sign-ups",
                        checked = draft.allowSignup,
                        enabled = controlsEnabled,
                        config = config,
                        onCheckedChange = { value -> viewModel.updateAppSettings { it.copy(allowSignup = value) } },
                    )
                    AdminSubheading(text = "Proxy", icon = AppIcons.Link)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        listOf("peers" to "Peers only", "all" to "All requests").forEachIndexed { index, (mode, label) ->
                            val shape = SegmentedButtonDefaults.itemShape(index, 2)
                            SegmentedButton(
                                selected = draft.proxyMode == mode,
                                enabled = controlsEnabled,
                                onClick = { viewModel.updateAppSettings { it.copy(proxyMode = mode) } },
                                shape = shape,
                                modifier = Modifier.heightIn(min = 48.dp).adminFocus(config, shape),
                            ) { Text(label) }
                        }
                    }
                    AdminTextField(
                        value = draft.proxyUrl,
                        onValueChange = { value -> viewModel.updateAppSettings { it.copy(proxyUrl = value) } },
                        label = "Proxy URL",
                        enabled = controlsEnabled,
                        config = config,
                    )
                    AdminSubheading(text = "HTTPS", icon = AppIcons.Link)
                    AdminSwitchRow(
                        label = "Enable HTTPS",
                        checked = draft.httpsEnabled,
                        enabled = controlsEnabled,
                        config = config,
                        onCheckedChange = { value -> viewModel.updateAppSettings { it.copy(httpsEnabled = value) } },
                    )
                    val httpsControlsEnabled = controlsEnabled && draft.httpsEnabled
                    AdminTextField(
                        value = draft.httpsPort,
                        onValueChange = { value -> viewModel.updateAppSettings { it.copy(httpsPort = value) } },
                        label = "HTTPS port",
                        enabled = httpsControlsEnabled,
                        config = config,
                        keyboardType = KeyboardType.Number,
                    )
                    AdminTextField(
                        value = draft.httpsCertPath,
                        onValueChange = { value -> viewModel.updateAppSettings { it.copy(httpsCertPath = value) } },
                        label = "Certificate path (optional)",
                        enabled = httpsControlsEnabled,
                        config = config,
                    )
                    AdminTextField(
                        value = draft.httpsKeyPath,
                        onValueChange = { value -> viewModel.updateAppSettings { it.copy(httpsKeyPath = value) } },
                        label = "Private key path (optional)",
                        enabled = httpsControlsEnabled,
                        config = config,
                    )
                    AdminSwitchRow(
                        label = "Redirect HTTP to HTTPS",
                        checked = draft.httpsRedirectHttp,
                        enabled = httpsControlsEnabled,
                        config = config,
                        onCheckedChange = { value -> viewModel.updateAppSettings { it.copy(httpsRedirectHttp = value) } },
                    )
                    AdminSwitchRow(
                        label = "Keep streaming and playlists on HTTP",
                        checked = draft.httpsKeepMediaHttp,
                        enabled = httpsControlsEnabled,
                        config = config,
                        onCheckedChange = { value -> viewModel.updateAppSettings { it.copy(httpsKeepMediaHttp = value) } },
                    )
                    AdminSubheading(text = "Cache", icon = AppIcons.Download)
                    AdminSwitchRow(
                        label = "Use disk cache",
                        checked = draft.cacheUseDisk,
                        enabled = controlsEnabled,
                        config = config,
                        onCheckedChange = { value -> viewModel.updateAppSettings { it.copy(cacheUseDisk = value) } },
                    )
                    AdminTextField(
                        value = draft.cacheSizeMb,
                        onValueChange = { value -> viewModel.updateAppSettings { it.copy(cacheSizeMb = value) } },
                        label = "Cache size limit (MB; 0 = unlimited)",
                        enabled = controlsEnabled && draft.cacheUseDisk,
                        config = config,
                        keyboardType = KeyboardType.Number,
                    )
                    AdminSubheading(text = "Torznab indexers", icon = AppIcons.Search)
                    if (draft.torznab.isEmpty()) {
                        EmptyState(
                            title = "No indexers configured",
                            message = "Add an indexer to search additional torrent sources.",
                            icon = AppIcons.Search,
                        )
                    }
                    draft.torznab.forEachIndexed { index, indexer ->
                        key(indexer.id) {
                            TorznabIndexerCard(
                                indexer = indexer,
                                number = index + 1,
                                testState = state.torznabTests[indexer.id],
                                controlsEnabled = controlsEnabled,
                                viewModel = viewModel,
                                config = config,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = viewModel::addTorznab,
                        enabled = controlsEnabled,
                        modifier = Modifier.heightIn(min = 48.dp).adminFocus(config),
                    ) {
                        AdminActionContent(label = "Add indexer", pending = false, icon = AppIcons.Add)
                    }
                    state.settingsSaveError?.let { AdminFeedback(it, isError = true) }
                    state.settingsFeedback?.let { AdminFeedback(it, isError = false) }
                    Button(
                        onClick = viewModel::saveAppSettings,
                        enabled = state.canSaveSettings,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).adminFocus(config),
                    ) {
                        AdminActionContent(
                            label = if (state.settingsSaving) "Saving…" else "Save server settings",
                            pending = state.settingsSaving,
                            icon = AppIcons.Check,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TorznabIndexerCard(
    indexer: AdminTorznabDraft,
    number: Int,
    testState: AdminTorznabTestState?,
    controlsEnabled: Boolean,
    viewModel: AdminSettingsViewModel,
    config: PlatformUiConfig,
) {
    val testPending = testState?.pending == true
    val fieldsEnabled = controlsEnabled && !testPending
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AdminSubheading(text = "Indexer $number", icon = AppIcons.Search)
            AdminTextField(
                value = indexer.config.name,
                onValueChange = { value -> viewModel.updateTorznab(indexer.id) { it.copy(name = value) } },
                label = "Name",
                enabled = fieldsEnabled,
                config = config,
            )
            AdminTextField(
                value = indexer.config.host,
                onValueChange = { value -> viewModel.updateTorznab(indexer.id) { it.copy(host = value) } },
                label = "Indexer URL",
                enabled = fieldsEnabled,
                config = config,
            )
            AdminTextField(
                value = indexer.config.key,
                onValueChange = { value -> viewModel.updateTorznab(indexer.id) { it.copy(key = value) } },
                label = "API key",
                enabled = fieldsEnabled,
                config = config,
                password = true,
            )
            AdminTextField(
                value = indexer.config.categories,
                onValueChange = { value -> viewModel.updateTorznab(indexer.id) { it.copy(categories = value) } },
                label = "Categories",
                enabled = fieldsEnabled,
                config = config,
            )
            AdminTextField(
                value = indexer.config.catType,
                onValueChange = { value -> viewModel.updateTorznab(indexer.id) { it.copy(catType = value) } },
                label = "Category type",
                enabled = fieldsEnabled,
                config = config,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = { viewModel.testTorznab(indexer.id) },
                    enabled = fieldsEnabled && indexer.config.host.isNotBlank(),
                    modifier = Modifier.heightIn(min = 48.dp).adminFocus(config),
                ) {
                    AdminActionContent(
                        label = if (testPending) "Testing…" else "Test",
                        pending = testPending,
                        icon = AppIcons.Refresh,
                    )
                }
                TextButton(
                    onClick = { viewModel.removeTorznab(indexer.id) },
                    enabled = fieldsEnabled,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.heightIn(min = 48.dp).adminFocus(config),
                ) {
                    AdminActionContent(label = "Remove", pending = false, icon = AppIcons.Delete)
                }
            }
            testState?.error?.let { AdminFeedback(it, isError = true) }
            if (testState?.succeeded == true) {
                AdminFeedback("Connected to indexer", isError = false)
            }
        }
    }
}

@Composable
private fun TmdbSettingsSection(
    state: AdminSettingsUiState,
    viewModel: AdminSettingsViewModel,
    config: PlatformUiConfig,
) {
    AdminSectionCard(title = "TMDB", icon = AppIcons.Movie) {
        when {
            state.tmdbLoading && !state.tmdbLoaded -> AdminSectionLoading("Loading TMDB settings…")
            else -> {
                state.tmdbError?.let { message ->
                    AdminLoadError(
                        message = "Could not load TMDB settings: $message",
                        onRetry = viewModel::loadTmdbSettings,
                    )
                }
                if (state.tmdbLoaded) {
                    val draft = state.tmdbDraft
                    val controlsEnabled = !state.tmdbOperationPending && !state.settingsSaving
                    if (state.tmdbDirty) {
                        AdminUnsavedChanges()
                    }
                    AdminTextField(
                        value = draft.apiKey,
                        onValueChange = { value -> viewModel.updateTmdb { it.copy(apiKey = value) } },
                        label = "API key",
                        enabled = controlsEnabled,
                        config = config,
                        password = true,
                    )
                    AdminTextField(
                        value = draft.apiUrl,
                        onValueChange = { value -> viewModel.updateTmdb { it.copy(apiUrl = value) } },
                        label = "API URL",
                        enabled = controlsEnabled,
                        config = config,
                    )
                    AdminTextField(
                        value = draft.imageUrl,
                        onValueChange = { value -> viewModel.updateTmdb { it.copy(imageUrl = value) } },
                        label = "Image URL",
                        enabled = controlsEnabled,
                        config = config,
                    )
                    AdminTextField(
                        value = draft.cacheHours,
                        onValueChange = { value -> viewModel.updateTmdb { it.copy(cacheHours = value) } },
                        label = "Cache hours (0 = off)",
                        enabled = controlsEnabled,
                        config = config,
                        keyboardType = KeyboardType.Number,
                    )
                    state.tmdbSaveError?.let { AdminFeedback(it, isError = true) }
                    state.tmdbSaveFeedback?.let { AdminFeedback(it, isError = false) }
                    Button(
                        onClick = viewModel::saveTmdbSettings,
                        enabled = state.canSaveTmdb,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).adminFocus(config),
                    ) {
                        AdminActionContent(
                            label = if (state.tmdbSaving) "Saving…" else "Save TMDB settings",
                            pending = state.tmdbSaving,
                            icon = AppIcons.Check,
                        )
                    }
                    state.tmdbCacheError?.let { AdminFeedback(it, isError = true) }
                    state.tmdbCacheFeedback?.let { AdminFeedback(it, isError = false) }
                    OutlinedButton(
                        onClick = viewModel::clearTmdbCache,
                        enabled = state.canClearTmdbCache,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).adminFocus(config),
                    ) {
                        AdminActionContent(
                            label = if (state.tmdbClearingCache) "Clearing…" else "Clear TMDB cache",
                            pending = state.tmdbClearingCache,
                            icon = AppIcons.Delete,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UsersSection(
    state: AdminSettingsUiState,
    viewModel: AdminSettingsViewModel,
    config: PlatformUiConfig,
    onDeleteRequest: (String) -> Unit,
) {
    AdminSectionCard(title = "Users", icon = AppIcons.Person) {
        when {
            state.usersLoading && !state.usersLoaded -> AdminSectionLoading("Loading users…")
            else -> {
                state.usersError?.let { message ->
                    AdminLoadError(
                        message = "Could not load users: $message",
                        onRetry = viewModel::loadUsers,
                    )
                }
                if (state.usersLoaded) {
                    if (state.users.isEmpty()) {
                        EmptyState(
                            title = "No users found",
                            message = "Add the first account using the form below.",
                            icon = AppIcons.Person,
                        )
                    }
                    state.users.forEach { user ->
                        key(user.username) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = AppIcons.Person,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(user.username, style = MaterialTheme.typography.titleSmall)
                                    }
                                    if (user.username.equals(state.currentUsername, ignoreCase = true)) {
                                        Text(
                                            "Current account",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    state.deleteUserError?.takeIf { it.username.equals(user.username, ignoreCase = true) }
                                        ?.let { AdminFeedback(it.message, isError = true) }
                                    val deletePending = state.deleteUserPending == user.username
                                    TextButton(
                                        onClick = {
                                            if (viewModel.requestUserDelete(user.username)) {
                                                onDeleteRequest(user.username)
                                            }
                                        },
                                        enabled = state.canDeleteUser(user.username),
                                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                        modifier = Modifier.heightIn(min = 48.dp).adminFocus(config),
                                    ) {
                                        AdminActionContent(
                                            label = if (deletePending) "Deleting…" else "Delete",
                                            pending = deletePending,
                                            icon = AppIcons.Delete,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    state.deleteUserFeedback?.let { AdminFeedback(it, isError = false) }
                    AdminSubheading(text = "Add user", icon = AppIcons.Add)
                    val formEnabled = !state.userMutationPending && !state.usersLoading
                    AdminTextField(
                        value = state.newUsername,
                        onValueChange = viewModel::onNewUsernameChange,
                        label = "Username",
                        enabled = formEnabled,
                        config = config,
                    )
                    AdminTextField(
                        value = state.newPassword,
                        onValueChange = viewModel::onNewPasswordChange,
                        label = "Password",
                        enabled = formEnabled,
                        config = config,
                        password = true,
                    )
                    if (state.usernameTaken) {
                        AdminFeedback("That username already exists", isError = true)
                    }
                    state.addUserError?.let { AdminFeedback(it, isError = true) }
                    state.addUserFeedback?.let { AdminFeedback(it, isError = false) }
                    Button(
                        onClick = viewModel::addUser,
                        enabled = state.canAddUser,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).adminFocus(config),
                    ) {
                        AdminActionContent(
                            label = if (state.addUserPending) "Adding…" else "Add user",
                            pending = state.addUserPending,
                            icon = AppIcons.Add,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminSectionCard(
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
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            content()
        }
    }
}

@Composable
private fun AdminSectionLoading(label: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
            }
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun AdminLoadError(message: String, onRetry: () -> Unit) {
    ErrorState(
        message = message,
        onRetry = onRetry,
        modifier = Modifier.semantics(mergeDescendants = true) {
            liveRegion = LiveRegionMode.Polite
        },
    )
}

@Composable
private fun AdminSubheading(text: String, icon: ImageVector) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
    }
}

@Composable
private fun AdminUnsavedChanges() {
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) {
            liveRegion = LiveRegionMode.Polite
        },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = AppIcons.Edit,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = "Unsaved changes",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun AdminSwitchRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    config: PlatformUiConfig,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .semantics(mergeDescendants = true) {
                stateDescription = if (checked) "On" else "Off"
            }
            .adminFocus(config)
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
        )
    }
}

@Composable
private fun AdminTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    enabled: Boolean,
    config: PlatformUiConfig,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
) {
    val focusManager = LocalFocusManager.current
    val editing = remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        readOnly = config.isTv && !editing.value,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (config.isTv) {
                    Modifier
                        .editOnCenter(editing)
                        .moveFocusOnVerticalKeys(focusManager)
                } else {
                    Modifier
                },
            ),
    )
}

@Composable
private fun AdminFeedback(text: String, isError: Boolean) {
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(containerColor, MaterialTheme.shapes.small)
            .semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (isError) AppIcons.Error else AppIcons.Check,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = contentColor,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun AdminActionContent(
    label: String,
    pending: Boolean,
    icon: ImageVector,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (pending) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = LocalContentColor.current,
            )
        } else {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        Text(label)
    }
}

private fun Modifier.adminFocus(
    config: PlatformUiConfig,
    shape: androidx.compose.ui.graphics.Shape? = null,
): Modifier = if (config.isTv) {
    if (shape != null) focusHighlight(shape = shape) else focusHighlight()
} else {
    this
}
