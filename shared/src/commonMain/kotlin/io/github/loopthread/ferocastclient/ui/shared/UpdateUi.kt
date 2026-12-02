package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.loopthread.ferocastclient.viewmodel.UpdateUiState

/**
 * Settings card for the auto-updater: shows the running version and drives
 * check / download-and-install flows. Rendered inside the Settings screen.
 */
@Composable
fun UpdateSettingsCard(
    state: UpdateUiState,
    currentVersion: String,
    onCheck: () -> Unit,
    onInstall: () -> Unit,
    onOpenReleasePage: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val config = LocalPlatformUiConfig.current
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            UpdateSectionHeading("Updates", AppIcons.Download)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            UpdateMetaRow("Current version", currentVersion.ifBlank { "unknown" })

            when (state) {
                UpdateUiState.Idle -> UpdateButton(
                    onClick = onCheck,
                    icon = AppIcons.Refresh,
                    text = "Check for updates",
                    config = config,
                )

                UpdateUiState.Checking -> UpdateNote("Checking for updates…")

                UpdateUiState.UpToDate -> {
                    UpdateNote("You're up to date.")
                    TextButton(
                        onClick = onCheck,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .then(if (config.isTv) Modifier.focusHighlight() else Modifier),
                    ) { Text("Check again") }
                }

                is UpdateUiState.Available -> {
                    Text(
                        "Version ${state.update.version} is available.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    if (state.update.notes.isNotBlank()) {
                        Text(
                            state.update.notes,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 5,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (onOpenReleasePage != null) {
                        UpdateNote(
                            "Open the Ferocast releases page to download the IPA, then sideload it " +
                                "with your preferred signing tool.",
                        )
                    }
                    UpdateButton(
                        onClick = onOpenReleasePage ?: onInstall,
                        icon = if (onOpenReleasePage != null) AppIcons.OpenExternal else AppIcons.Download,
                        text = if (onOpenReleasePage != null) "Open release page" else "Download & install",
                        config = config,
                    )
                }

                UpdateUiState.Downloading -> {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    UpdateNote("Downloading update…")
                }

                UpdateUiState.Installing -> UpdateNote("Opening the installer…")

                is UpdateUiState.Error -> {
                    Text(
                        state.message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(
                        onClick = onCheck,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .then(if (config.isTv) Modifier.focusHighlight() else Modifier),
                    ) { Text("Retry") }
                }
            }
        }
    }
}

/** On-launch prompt shown when an update is available but the user hasn't acted. */
@Composable
fun UpdateAvailableDialog(
    state: UpdateUiState,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
    onOpenReleasePage: (() -> Unit)? = null,
) {
    val config = LocalPlatformUiConfig.current
    val update = (state as? UpdateUiState.Available)?.update ?: return
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(AppIcons.Download, contentDescription = null) },
        title = { Text("Update available") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (onOpenReleasePage != null) {
                        "Version ${update.version} is available."
                    } else {
                        "Version ${update.version} is ready to install."
                    },
                )
                if (update.notes.isNotBlank()) {
                    Text(
                        update.notes,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (onOpenReleasePage != null) {
                    Text(
                        "Open the Ferocast releases page to download the unsigned IPA, then " +
                            "sideload it with your preferred signing tool.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onOpenReleasePage ?: onInstall,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .then(if (config.isTv) Modifier.focusHighlight() else Modifier),
            ) {
                Icon(
                    if (onOpenReleasePage != null) AppIcons.OpenExternal else AppIcons.Download,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(if (onOpenReleasePage != null) "Open release page" else "Download & install")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .then(if (config.isTv) Modifier.focusHighlight() else Modifier),
            ) { Text("Later") }
        },
    )
}

@Composable
private fun UpdateButton(
    onClick: () -> Unit,
    icon: ImageVector,
    text: String,
    config: PlatformUiConfig,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .then(if (config.isTv) Modifier.focusHighlight() else Modifier),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text)
    }
}

@Composable
private fun UpdateSectionHeading(title: String, icon: ImageVector) {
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
}

@Composable
private fun UpdateMetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text = value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun UpdateNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
