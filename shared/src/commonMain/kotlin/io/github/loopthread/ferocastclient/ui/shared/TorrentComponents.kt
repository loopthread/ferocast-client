package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.loopthread.ferocastclient.data.model.FileInfo
import io.github.loopthread.ferocastclient.data.model.TorrentInfo
import io.github.loopthread.ferocastclient.data.model.TorrentStats
import io.github.loopthread.ferocastclient.platform.openUrl
import io.github.loopthread.ferocastclient.util.formatBytes
import io.github.loopthread.ferocastclient.util.isVideoFile
import io.github.loopthread.ferocastclient.util.percent
import io.github.loopthread.ferocastclient.util.videoFileName
import io.github.loopthread.ferocastclient.viewmodel.TorrentMutationOperation
import io.github.loopthread.ferocastclient.viewmodel.TorrentMutationUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal enum class TorrentStatus(val label: String) {
    Queued("Queued"),
    Downloading("Downloading"),
    Checking("Checking"),
    Seeding("Seeding"),
    Finished("Finished"),
    Paused("Paused"),
    Error("Error"),
}

internal fun torrentStatusIcon(status: TorrentStatus): ImageVector = when (status) {
    TorrentStatus.Queued -> AppIcons.History
    TorrentStatus.Downloading -> AppIcons.Download
    TorrentStatus.Checking -> AppIcons.Refresh
    TorrentStatus.Seeding -> AppIcons.Upload
    TorrentStatus.Finished -> AppIcons.Check
    TorrentStatus.Paused -> AppIcons.Pause
    TorrentStatus.Error -> AppIcons.Error
}

internal fun classifyTorrent(torrent: TorrentInfo): TorrentStatus =
    classifyTorrentState(torrent.state, torrent.finished, torrent.downloaded)

internal fun classifyTorrentStats(stats: TorrentStats): TorrentStatus {
    if (!stats.error.isNullOrBlank()) return TorrentStatus.Error
    return classifyTorrentState(stats.state, stats.finished, stats.downloaded)
}

private fun classifyTorrentState(state: String, finished: Boolean, downloaded: Long): TorrentStatus {
    val normalized = state.lowercase().filter(Char::isLetterOrDigit)
    return when {
        normalized.contains("error") || normalized.contains("failed") || normalized.contains("failure") ->
            TorrentStatus.Error
        normalized.contains("paused") || normalized.contains("stopped") -> TorrentStatus.Paused
        normalized.contains("checking") || normalized.contains("verifying") || normalized.contains("allocating") ->
            TorrentStatus.Checking
        normalized.contains("seeding") || normalized.contains("uploading") -> TorrentStatus.Seeding
        finished && normalized.contains("stalled") -> TorrentStatus.Seeding
        normalized.contains("downloading") || normalized.contains("metadata") -> TorrentStatus.Downloading
        normalized.contains("finished") || normalized.contains("complete") -> TorrentStatus.Finished
        normalized.contains("queued") || normalized.contains("waiting") -> TorrentStatus.Queued
        finished -> TorrentStatus.Finished
        downloaded > 0 -> TorrentStatus.Downloading
        else -> TorrentStatus.Queued
    }
}

internal fun torrentStateLabel(torrent: TorrentInfo): String = classifyTorrent(torrent).label

internal fun torrentStatsStateLabel(stats: TorrentStats): String = classifyTorrentStats(stats).label

internal fun torrentCountsSummary(total: Int, counts: Map<TorrentStatus, Int>): String = buildString {
    append(if (total == 1) "1 torrent" else "$total torrents")
    val active = listOf(
        TorrentStatus.Queued,
        TorrentStatus.Downloading,
        TorrentStatus.Checking,
        TorrentStatus.Seeding,
        TorrentStatus.Finished,
        TorrentStatus.Paused,
        TorrentStatus.Error,
    ).mapNotNull { status ->
        counts[status]?.takeIf { it > 0 }?.let { count -> "$count ${status.label.lowercase()}" }
    }
    if (active.isNotEmpty()) append(" · ").append(active.joinToString(" · "))
}

@Composable
internal fun TorrentProgress(
    torrent: TorrentInfo,
    modifier: Modifier = Modifier,
) {
    val progress = percent(torrent.downloaded, torrent.size)
    val status = classifyTorrent(torrent)
    val contentColor = if (status == TorrentStatus.Error) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = torrentStatusIcon(status),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = contentColor,
            )
            Text(
                text = "${status.label}  ·  $progress%",
                style = MaterialTheme.typography.bodySmall,
                color = contentColor,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${formatBytes(torrent.downloaded)} / ${formatBytes(torrent.size)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (torrent.size > 0) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth(),
                color = if (status == TorrentStatus.Error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TorrentFileCard(
    file: FileInfo,
    onPlay: (Int) -> Unit,
    onExternal: () -> Unit,
    modifier: Modifier = Modifier,
    playFocusRequester: FocusRequester? = null,
    playBringIntoViewRequester: BringIntoViewRequester? = null,
) {
    val playable = isVideoFile(file.path)
    val config = LocalPlatformUiConfig.current
    val canPlayInApp = playable && config.supportsInAppPlayback && config.supportsVideoFormat(file.path)
    Card(
        modifier = modifier
            .then(
                if (playBringIntoViewRequester != null) {
                    Modifier.bringIntoViewRequester(playBringIntoViewRequester)
                } else {
                    Modifier
                },
            )
            .fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = videoFileName(file.path),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${percent(file.downloaded, file.length)}%  ·  ${formatBytes(file.length)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!playable) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = AppIcons.Warning,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "Not playable",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (file.length > 0) {
                LinearProgressIndicator(
                    progress = { percent(file.downloaded, file.length) / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (playable) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (canPlayInApp) {
                        Button(
                            onClick = { onPlay(file.id) },
                            modifier = Modifier
                                .then(if (playFocusRequester != null) Modifier.focusRequester(playFocusRequester) else Modifier)
                                .then(if (config.isTv) Modifier.focusHighlight() else Modifier),
                        ) {
                            Icon(AppIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Play")
                        }
                    }
                    OutlinedButton(
                        onClick = onExternal,
                        modifier = Modifier
                            .then(
                                if (!canPlayInApp && playFocusRequester != null) {
                                    Modifier.focusRequester(playFocusRequester)
                                } else {
                                    Modifier
                                },
                            )
                            .then(if (config.isTv) Modifier.focusHighlight() else Modifier),
                    ) {
                        Icon(AppIcons.OpenExternal, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open externally")
                    }
                }
            }
        }
    }
}

data class TorrentFileSelection(
    val fileName: String,
    val fileBytes: ByteArray,
)

/** UI/platform alias for the ViewModel-owned metadata draft. */
typealias TorrentMetadataInput = io.github.loopthread.ferocastclient.viewmodel.TorrentMetadataInput

/** Platform file picker. Null means the current platform has no shared picker integration. */
typealias TorrentUploadFilePicker = suspend (TorrentMetadataInput) -> TorrentFileSelection?

@Composable
internal fun AddTorrentDialog(
    uploadAvailable: Boolean,
    isPickingUpload: Boolean,
    uploadError: String?,
    onAdd: (String, TorrentMetadataInput) -> Unit,
    onUpload: (TorrentMetadataInput) -> Unit,
    onDismiss: () -> Unit,
) {
    val config = LocalPlatformUiConfig.current
    val focusManager = LocalFocusManager.current
    val linkFocus = remember { FocusRequester() }
    val linkEditing = remember { mutableStateOf(false) }
    var link by remember { mutableStateOf("") }
    var metadata by remember { mutableStateOf(TorrentMetadataInput()) }
    LaunchedEffect(Unit) {
        if (config.isTv) linkFocus.requestFocusWhenReady()
    }

    AlertDialog(
        onDismissRequest = { if (!isPickingUpload) onDismiss() },
        title = { Text("Add torrent") },
        text = {
            Column(
                modifier = Modifier.imePadding().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = link,
                    onValueChange = { link = it },
                    label = { Text("Magnet link or torrent URL") },
                    leadingIcon = { Icon(AppIcons.Link, contentDescription = null) },
                    singleLine = true,
                    readOnly = config.isTv && !linkEditing.value,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (config.isTv) Modifier.focusRequester(linkFocus) else Modifier)
                        .then(
                            if (config.isTv) {
                                Modifier.editOnCenter(linkEditing).moveFocusOnVerticalKeys(focusManager)
                            } else {
                                Modifier
                            },
                        ),
                )
                TorrentMetadataTextFields(
                    metadata = metadata,
                    onMetadataChange = { metadata = it },
                    enabled = !isPickingUpload,
                )
                OutlinedButton(
                    onClick = { onUpload(metadata) },
                    enabled = uploadAvailable && !isPickingUpload,
                    modifier = if (config.isTv) Modifier.focusHighlight() else Modifier,
                ) {
                    Icon(AppIcons.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Upload .torrent")
                }
                if (!uploadAvailable) {
                    Text(
                        ".torrent upload is not available on this platform. Use a magnet link or torrent URL.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (isPickingUpload) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        Text("Waiting for file picker…")
                    }
                }
                uploadError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onAdd(link, metadata) },
                enabled = link.isNotBlank() && !isPickingUpload,
                modifier = if (config.isTv) Modifier.focusHighlight() else Modifier,
            ) {
                Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isPickingUpload,
                modifier = if (config.isTv) Modifier.focusHighlight() else Modifier,
            ) { Text("Cancel") }
        },
    )
}

@Composable
internal fun TorrentMetadataDialog(
    torrentTitle: String,
    initialMetadata: TorrentMetadataInput,
    onSave: (TorrentMetadataInput) -> Unit,
    onDismiss: () -> Unit,
) {
    val config = LocalPlatformUiConfig.current
    val titleFocus = remember { FocusRequester() }
    var metadata by remember(initialMetadata) { mutableStateOf(initialMetadata) }
    LaunchedEffect(Unit) {
        if (config.isTv) titleFocus.requestFocusWhenReady()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit torrent metadata") },
        text = {
            Column(
                modifier = Modifier.imePadding().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(torrentTitle, style = MaterialTheme.typography.bodyMedium)
                TorrentMetadataTextFields(
                    metadata = metadata,
                    onMetadataChange = { metadata = it },
                    enabled = true,
                    firstFieldFocus = titleFocus,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(metadata) },
                modifier = if (config.isTv) Modifier.focusHighlight() else Modifier,
            ) {
                Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = if (config.isTv) Modifier.focusHighlight() else Modifier,
            ) { Text("Cancel") }
        },
    )
}

@Composable
internal fun DeleteTorrentDialog(
    torrentTitle: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val config = LocalPlatformUiConfig.current
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (config.isTv) cancelFocus.requestFocusWhenReady()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete torrent?") },
        text = {
            Text(
                "Remove ${torrentTitle.ifBlank { "this torrent" }} from Ferocast? This cannot be undone.",
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = if (config.isTv) Modifier.focusHighlight() else Modifier,
            ) {
                Icon(AppIcons.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .then(if (config.isTv) Modifier.focusRequester(cancelFocus) else Modifier)
                    .then(if (config.isTv) Modifier.focusHighlight() else Modifier),
            ) { Text("Cancel") }
        },
    )
}

@Composable
internal fun TorrentMutationFeedback(
    state: TorrentMutationUiState,
    onRetry: () -> Unit,
    retryFocusRequester: FocusRequester? = null,
) {
    state.pendingOperation?.let { operation ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LinearProgressIndicator(modifier = Modifier.width(32.dp))
            Text(
                when (operation) {
                    TorrentMutationOperation.AddLink -> "Adding torrent…"
                    TorrentMutationOperation.Upload -> "Uploading .torrent…"
                    TorrentMutationOperation.Update -> "Updating torrent…"
                    TorrentMutationOperation.Delete -> "Deleting torrent…"
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    state.error?.let { message ->
        val operation = state.errorOperation
        val prefix = when (operation) {
            TorrentMutationOperation.AddLink -> "Could not add torrent"
            TorrentMutationOperation.Upload -> "Could not upload .torrent"
            TorrentMutationOperation.Update -> "Could not update torrent"
            TorrentMutationOperation.Delete -> "Could not delete torrent"
            null -> "Torrent operation failed"
        }
        ErrorState(
            message = "$prefix: $message",
            onRetry = onRetry.takeIf { state.canRetry },
            retryFocusRequester = retryFocusRequester,
        )
    }
}

@Composable
private fun TorrentMetadataTextFields(
    metadata: TorrentMetadataInput,
    onMetadataChange: (TorrentMetadataInput) -> Unit,
    enabled: Boolean,
    firstFieldFocus: FocusRequester? = null,
) {
    val config = LocalPlatformUiConfig.current
    val focusManager = LocalFocusManager.current
    val titleEditing = remember { mutableStateOf(false) }
    val categoryEditing = remember { mutableStateOf(false) }
    val posterEditing = remember { mutableStateOf(false) }
    val dataEditing = remember { mutableStateOf(false) }

    fun modifier(editing: MutableState<Boolean>, focus: FocusRequester? = null): Modifier = Modifier
        .fillMaxWidth()
        .then(
            if (config.isTv) {
                Modifier.editOnCenter(editing).moveFocusOnVerticalKeys(focusManager)
            } else {
                Modifier
            },
        )
        .then(if (config.isTv && focus != null) Modifier.focusRequester(focus) else Modifier)

    OutlinedTextField(
        value = metadata.title,
        onValueChange = { onMetadataChange(metadata.copy(title = it)) },
        label = { Text("Title (optional)") },
        singleLine = true,
        enabled = enabled,
        readOnly = config.isTv && !titleEditing.value,
        modifier = modifier(titleEditing, firstFieldFocus),
    )
    OutlinedTextField(
        value = metadata.category,
        onValueChange = { onMetadataChange(metadata.copy(category = it)) },
        label = { Text("Category (optional)") },
        singleLine = true,
        enabled = enabled,
        readOnly = config.isTv && !categoryEditing.value,
        modifier = modifier(categoryEditing),
    )
    OutlinedTextField(
        value = metadata.poster,
        onValueChange = { onMetadataChange(metadata.copy(poster = it)) },
        label = { Text("Poster URL (optional)") },
        singleLine = true,
        enabled = enabled,
        readOnly = config.isTv && !posterEditing.value,
        modifier = modifier(posterEditing),
    )
    OutlinedTextField(
        value = metadata.data,
        onValueChange = { onMetadataChange(metadata.copy(data = it)) },
        label = { Text("Data (optional)") },
        singleLine = true,
        enabled = enabled,
        readOnly = config.isTv && !dataEditing.value,
        modifier = modifier(dataEditing),
    )
}

sealed interface ExternalOpenResult {
    data object Opened : ExternalOpenResult
    data class Failed(val message: String) : ExternalOpenResult
}

typealias ExternalUrlOpener = (String) -> ExternalOpenResult
typealias ExternalStreamUrlMinter = suspend (String, Int) -> String

private fun externalOpenFailure(): ExternalOpenResult = ExternalOpenResult.Failed(
    "Could not open the external player. Copy the link and open it manually.",
)

internal fun externalOpenResult(open: () -> Unit): ExternalOpenResult = booleanExternalOpenResult {
    open()
    true
}

internal fun booleanExternalOpenResult(open: () -> Boolean): ExternalOpenResult = try {
    if (open()) ExternalOpenResult.Opened else externalOpenFailure()
} catch (_: Exception) {
    // Do not include the URL or exception text: media URLs can contain the bearer token.
    externalOpenFailure()
}

internal fun openExternalUrl(url: String): ExternalOpenResult = booleanExternalOpenResult { openUrl(url) }

internal fun String.hasTokenQueryParameter(): Boolean =
    substringAfter('?', "").substringBefore('#').split('&').any { parameter ->
        parameter.substringBefore('=').equals("token", ignoreCase = true)
    }

internal fun String.withoutQueryParameters(): String {
    val queryStart = indexOf('?')
    if (queryStart < 0) return this
    val fragmentStart = indexOf('#', queryStart)
    return if (fragmentStart < 0) substring(0, queryStart) else substring(0, queryStart) + substring(fragmentStart)
}

internal data class ExternalLinkRequest(
    val url: String,
    val safeUrl: String,
    val tokenIsShortLived: Boolean = false,
)

internal class ExternalOpenState(
    val request: ExternalLinkRequest?,
    val message: String?,
    val messageIsError: Boolean,
    val onRequest: (String) -> Unit,
    val onDismiss: () -> Unit,
    val onConfirm: () -> Unit,
    val onCopy: () -> Unit,
    val isMinting: Boolean = false,
    val onStreamRequest: (String, Int) -> Unit = { _, _ -> },
)

@Suppress("DEPRECATION")
@Composable
internal fun rememberExternalOpenState(
    opener: ExternalUrlOpener,
    streamUrlMinter: ExternalStreamUrlMinter? = null,
): ExternalOpenState {
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val currentOpener by rememberUpdatedState(opener)
    val currentMinter by rememberUpdatedState(streamUrlMinter)
    var request by remember { mutableStateOf<ExternalLinkRequest?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageIsError by remember { mutableStateOf(false) }
    var isMinting by remember { mutableStateOf(false) }

    fun show(result: ExternalOpenResult) {
        messageIsError = result is ExternalOpenResult.Failed
        message = when (result) {
            ExternalOpenResult.Opened -> null
            is ExternalOpenResult.Failed -> result.message
        }
    }

    fun open(url: String): ExternalOpenResult = try {
        currentOpener(url)
    } catch (_: Exception) {
        externalOpenFailure()
    }

    fun onRequest(url: String) {
        message = null
        if (url.hasTokenQueryParameter()) {
            request = ExternalLinkRequest(url, url.withoutQueryParameters())
        } else {
            show(open(url))
        }
    }

    fun onStreamRequest(hash: String, fileId: Int) {
        if (isMinting) return
        val minter = currentMinter
        if (minter == null) {
            show(ExternalOpenResult.Failed("Short-lived external stream links are not available on this platform."))
            return
        }
        message = null
        isMinting = true
        scope.launch {
            try {
                val ticket = minter(hash, fileId)
                request = ExternalLinkRequest(
                    url = ticket,
                    safeUrl = ticket.withoutQueryParameters(),
                    tokenIsShortLived = true,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                show(ExternalOpenResult.Failed("Could not create a short-lived stream link. Check the connection and retry."))
            } finally {
                isMinting = false
            }
        }
    }

    fun onConfirm() {
        val target = request ?: return
        val result = open(target.url)
        show(result)
        if (result == ExternalOpenResult.Opened) request = null
    }

    fun onCopy() {
        val target = request ?: return
        try {
            clipboard.setText(AnnotatedString(if (target.tokenIsShortLived) target.url else target.safeUrl))
            request = null
            messageIsError = false
            message = if (target.tokenIsShortLived) "Short-lived stream link copied." else "Link copied without the sign-in token."
        } catch (_: Exception) {
            messageIsError = true
            message = "Could not copy the link. Select the address shown and copy it manually."
        }
    }

    return ExternalOpenState(
        request = request,
        message = message,
        messageIsError = messageIsError,
        onRequest = ::onRequest,
        onDismiss = { request = null },
        onConfirm = ::onConfirm,
        onCopy = ::onCopy,
        isMinting = isMinting,
        onStreamRequest = ::onStreamRequest,
    )
}

@Composable
internal fun ExternalOpenFeedback(state: ExternalOpenState) {
    if (state.isMinting) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp))
            Text("Creating short-lived stream link…", style = MaterialTheme.typography.bodyMedium)
        }
    }
    state.message?.let { message ->
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = if (state.messageIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun ExternalLinkDialog(state: ExternalOpenState) {
    val target = state.request ?: return
    val config = LocalPlatformUiConfig.current
    val copyFocus = remember { FocusRequester() }
    LaunchedEffect(target.safeUrl) {
        if (config.isTv) copyFocus.requestFocusWhenReady()
    }
    AlertDialog(
        onDismissRequest = state.onDismiss,
        title = { Text("Open external player?") },
        text = {
            Column(
                modifier = Modifier.imePadding().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (target.tokenIsShortLived) {
                    Text(
                        "This is a short-lived, stream-scoped link. It does not grant access to your " +
                            "Ferocast account, but the external player can use it until it expires.",
                    )
                } else {
                    Text(
                        "This link includes your Ferocast sign-in token. The external player will receive " +
                            "that token and may be able to access your account. Only continue if you trust the player.",
                    )
                }
                OutlinedButton(
                    onClick = state.onCopy,
                    modifier = Modifier
                        .focusRequester(copyFocus)
                        .then(if (config.isTv) Modifier.focusHighlight() else Modifier),
                ) { Text(if (target.tokenIsShortLived) "Copy stream link" else "Copy link without token") }
                Text(
                    if (target.tokenIsShortLived) {
                        "The copied link expires automatically and is limited to this stream."
                    } else {
                        "The copied link may require the player to sign in separately."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SelectionContainer {
                    Text(
                        text = target.safeUrl,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (state.messageIsError) {
                    state.message?.let { message ->
                        Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = state.onConfirm,
                modifier = if (config.isTv) Modifier.focusHighlight() else Modifier,
            ) { Text(if (target.tokenIsShortLived) "Open player" else "Open anyway") }
        },
        dismissButton = {
            TextButton(
                onClick = state.onDismiss,
                modifier = if (config.isTv) Modifier.focusHighlight() else Modifier,
            ) { Text("Cancel") }
        },
    )
}
