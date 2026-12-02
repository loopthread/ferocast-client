package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.model.FileInfo
import io.github.loopthread.ferocastclient.data.model.TorrentInfo
import io.github.loopthread.ferocastclient.data.model.TorrentStats
import io.github.loopthread.ferocastclient.ui.LocalRailFocused
import io.github.loopthread.ferocastclient.util.formatBytes
import io.github.loopthread.ferocastclient.util.formatSpeed
import io.github.loopthread.ferocastclient.util.isVideoFile
import io.github.loopthread.ferocastclient.util.percent
import io.github.loopthread.ferocastclient.viewmodel.TorrentDetailUiState
import io.github.loopthread.ferocastclient.viewmodel.TorrentDetailViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TorrentDetailScreen(
    viewModel: TorrentDetailViewModel,
    container: AppContainer,
    onBack: () -> Unit,
    onPlay: (String, String, Int) -> Unit,
    config: PlatformUiConfig = LocalPlatformUiConfig.current,
    showHeader: Boolean = config.isTv,
    onExternalOpen: ExternalUrlOpener = ::openExternalUrl,
    streamUrlMinter: ExternalStreamUrlMinter? = null,
) {
    val state by viewModel.state.collectAsState()
    val railFocused = LocalRailFocused.current
    val externalOpen = rememberExternalOpenState(
        opener = onExternalOpen,
        streamUrlMinter = streamUrlMinter ?: { hash, fileId -> container.api.mintStreamUrl(hash, fileId) },
    )
    val scope = rememberCoroutineScope()
    val firstPlayFocus = remember { FocusRequester() }
    val firstPlayBringIntoView = remember { BringIntoViewRequester() }
    val refreshFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    val filesRetryFocus = remember { FocusRequester() }
    val mutationRetryFocus = remember { FocusRequester() }
    var initialFocusDone by remember(viewModel) { mutableStateOf(false) }
    var screenHasFocus by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val firstVideo = state.files.firstOrNull { isVideoFile(it.path) }
    val firstVideoKey = firstVideo?.id?.let { "file-$it" }
    val detailItemKeys = remember(state.torrent, state.files, state.filesLoading) {
        torrentDetailItemKeys(state)
    }
    val firstPlayableItemIndex = firstVideoKey?.let { detailItemKeys.indexOf(it) } ?: -1

    LaunchedEffect(state.deleted) {
        if (state.deleted) onBack()
    }

    // Polling belongs to the visible screen so navigating away cancels it.
    LaunchedEffect(viewModel) {
        while (true) {
            viewModel.refreshStats()
            delay(8_000)
        }
    }

    LaunchedEffect(
        firstVideo?.id,
        firstPlayableItemIndex,
        state.isLoading,
        state.filesLoading,
        state.error,
        state.filesError,
        railFocused.value,
        listState,
    ) {
        if (
            config.isTv &&
            !initialFocusDone &&
            !state.isLoading &&
            !state.filesLoading &&
            !screenHasFocus &&
            !railFocused.value
        ) {
            if (state.error != null && state.torrent == null) {
                retryFocus.requestFocusWhenReady()
                return@LaunchedEffect
            }
            if (firstVideo != null && firstPlayableItemIndex >= 0) {
                // Use the real lazy-list item and visible layout, never a heading-dependent offset.
                val visiblyComposed = listState.layoutInfo.visibleItemsInfo.any { it.key == firstVideoKey }
                if (!visiblyComposed) listState.scrollToItem(firstPlayableItemIndex)
                firstPlayBringIntoView.bringIntoView()
                if (!firstPlayFocus.requestFocusWhenReady()) refreshFocus.requestFocusWhenReady()
            } else if (state.filesError != null) {
                filesRetryFocus.requestFocusWhenReady()
            } else {
                refreshFocus.requestFocusWhenReady()
            }
            initialFocusDone = true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .onFocusChanged { screenHasFocus = it.hasFocus }
            .padding(
                horizontal = if (config.isTv) 40.dp else 16.dp,
                vertical = if (config.isTv) 24.dp else 16.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showHeader) {
            SharedScreenHeader(
                title = state.torrent?.title?.takeIf { it.isNotBlank() } ?: "Torrent",
                onBack = onBack,
                actions = {
                    OutlinedButton(
                        onClick = viewModel::load,
                        enabled = !state.isLoading && !state.mutation.isPending,
                        modifier = Modifier.focusRequester(refreshFocus).focusHighlight(),
                    ) {
                        DetailActionContent(AppIcons.Refresh, "Refresh")
                    }
                },
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                OutlinedButton(
                    onClick = viewModel::load,
                    enabled = !state.isLoading && !state.mutation.isPending,
                    modifier = Modifier.focusRequester(refreshFocus),
                ) {
                    DetailActionContent(AppIcons.Refresh, "Refresh")
                }
            }
        }

        state.error?.let { message ->
            ErrorState(
                message = message,
                onRetry = viewModel::load,
                retryFocusRequester = retryFocus,
                modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            )
        }
        Box(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            TorrentMutationFeedback(
                state = state.mutation,
                onRetry = viewModel::retryMutation,
                retryFocusRequester = mutationRetryFocus,
            )
        }
        Box(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            ExternalOpenFeedback(externalOpen)
        }
        if (state.isLoading && state.torrent != null) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (state.isLoading && state.torrent == null) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                LoadingState(label = "Loading torrent…")
            }
            return@Column
        }

        val torrent = state.torrent ?: return@Column
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "summary") {
                TorrentSummaryCard(
                    torrent = torrent,
                    stats = state.stats,
                    statsError = state.statsError,
                    statsIsStale = state.statsIsStale,
                    statsLoading = state.statsLoading,
                    onRetryStats = { scope.launch { viewModel.refreshStats() } },
                    onEdit = { showEditDialog = true },
                    onDelete = { showDeleteDialog = true },
                    mutationPending = state.mutation.isPending,
                    config = config,
                )
            }
            item(key = "files-heading") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        AppIcons.Folder,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        "Files",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    Text(
                        countLabel(state.files.count { isVideoFile(it.path) }, "playable file"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.files.isEmpty()) {
                if (state.filesLoading) {
                    item(key = "loading-files") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            LinearProgressIndicator(modifier = Modifier.width(32.dp))
                            Text("Loading files…")
                        }
                    }
                } else {
                    item(key = "empty-files") {
                        val filesError = state.filesError
                        if (filesError != null) {
                            ErrorState(
                                message = filesError,
                                onRetry = viewModel::loadFiles,
                                retryFocusRequester = filesRetryFocus,
                                modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                            )
                        } else {
                            EmptyState(
                                title = "No files",
                                message = "This torrent has not exposed any files yet.",
                                icon = AppIcons.Folder,
                            )
                        }
                    }
                }
            } else {
                items(state.files, key = { "file-${it.id}" }) { file ->
                    TorrentFileCard(
                        file = file,
                        onPlay = { fileId ->
                            onPlay(
                                container.api.streamUrl(viewModel.hash, fileId),
                                viewModel.hash,
                                fileId,
                            )
                        },
                        onExternal = {
                            externalOpen.onStreamRequest(viewModel.hash, file.id)
                        },
                        playFocusRequester = if (file.id == firstVideo?.id) firstPlayFocus else null,
                        playBringIntoViewRequester = if (file.id == firstVideo?.id) firstPlayBringIntoView else null,
                    )
                }
            }
        }
    }
    if (showEditDialog) {
        state.torrent?.let { torrent ->
            TorrentMetadataDialog(
                torrentTitle = torrent.title.ifBlank { torrent.hash },
                initialMetadata = TorrentMetadataInput(
                    title = torrent.title,
                    category = torrent.category,
                    poster = torrent.poster,
                    data = torrent.data,
                ),
                onSave = { metadata ->
                    viewModel.updateTorrent(metadata)
                    showEditDialog = false
                },
                onDismiss = { showEditDialog = false },
            )
        }
    }
    if (showDeleteDialog) {
        state.torrent?.let { torrent ->
            DeleteTorrentDialog(
                torrentTitle = torrent.title.ifBlank { torrent.hash },
                onConfirm = {
                    viewModel.deleteTorrent()
                    showDeleteDialog = false
                },
                onDismiss = { showDeleteDialog = false },
            )
        }
    }
    ExternalLinkDialog(externalOpen)
}

private fun torrentDetailItemKeys(state: TorrentDetailUiState): List<String> = buildList {
    if (state.torrent != null) add("summary")
    add("files-heading")
    state.files.forEach { add("file-${it.id}") }
    if (state.files.isEmpty()) add(if (state.filesLoading) "loading-files" else "empty-files")
}

@Composable
private fun TorrentSummaryCard(
    torrent: TorrentInfo,
    stats: TorrentStats?,
    statsError: String?,
    statsIsStale: Boolean,
    statsLoading: Boolean,
    onRetryStats: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    mutationPending: Boolean,
    config: PlatformUiConfig,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        ),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val compact = !config.isTv && maxWidth < 400.dp
            if (compact) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TorrentSummaryPoster(torrent, width = 88.dp, modifier = Modifier.align(Alignment.Start))
                    TorrentSummaryDetails(
                        torrent = torrent,
                        stats = stats,
                        statsError = statsError,
                        statsIsStale = statsIsStale,
                        statsLoading = statsLoading,
                        onRetryStats = onRetryStats,
                        onEdit = onEdit,
                        onDelete = onDelete,
                        mutationPending = mutationPending,
                        config = config,
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    TorrentSummaryPoster(torrent, width = 96.dp)
                    TorrentSummaryDetails(
                        torrent = torrent,
                        stats = stats,
                        statsError = statsError,
                        statsIsStale = statsIsStale,
                        statsLoading = statsLoading,
                        onRetryStats = onRetryStats,
                        onEdit = onEdit,
                        onDelete = onDelete,
                        mutationPending = mutationPending,
                        config = config,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun TorrentSummaryPoster(
    torrent: TorrentInfo,
    width: Dp,
    modifier: Modifier = Modifier,
) {
    MediaArtwork(
        imageUrl = torrent.poster,
        mediaType = "movie",
        iconSize = 36.dp,
        modifier = modifier
            .width(width)
            .height(width * 1.5f)
            .clip(MaterialTheme.shapes.medium),
    )
}

@Composable
private fun TorrentSummaryDetails(
    torrent: TorrentInfo,
    stats: TorrentStats?,
    statsError: String?,
    statsIsStale: Boolean,
    statsLoading: Boolean,
    onRetryStats: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    mutationPending: Boolean,
    config: PlatformUiConfig,
    modifier: Modifier = Modifier,
) {
    val downloaded = stats?.downloaded ?: torrent.downloaded
    val total = stats?.total?.takeIf { it > 0 } ?: torrent.size
    val progress = percent(downloaded, total)
    val stateLabel = stats?.let(::torrentStatsStateLabel) ?: torrentStateLabel(torrent)
    val peers = stats?.peers ?: torrent.peers
    val seeds = stats?.seeds ?: torrent.seeds
    val downloadSpeed = stats?.downloadSpeedMbps ?: torrent.downloadSpeedMbps
    val uploadSpeed = stats?.uploadSpeedMbps ?: torrent.uploadSpeedMbps

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            torrent.title.ifBlank { torrent.hash },
            style = MaterialTheme.typography.titleLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "$stateLabel  ·  $progress%  ·  ${formatBytes(downloaded)} / ${formatBytes(total)}",
            style = MaterialTheme.typography.bodySmall,
            color = if (stateLabel == TorrentStatus.Error.label) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        if (total > 0) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SummaryMetric("Peers", peers.toString())
            SummaryMetric("Seeds", seeds.toString())
            SummaryMetric("Download", formatSpeed(downloadSpeed))
            SummaryMetric("Upload", formatSpeed(uploadSpeed))
        }
        if (statsLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        statsError?.let { message ->
            val prefix = if (statsIsStale) "Stats are stale — showing last known values" else "Torrent stats error"
            ErrorState(
                message = "$prefix: $message",
                onRetry = onRetryStats.takeIf { !statsLoading },
                modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = onEdit,
                enabled = !mutationPending,
                modifier = if (config.isTv) Modifier.focusHighlight() else Modifier,
            ) {
                DetailActionContent(AppIcons.Edit, "Edit metadata")
            }
            TextButton(
                onClick = onDelete,
                enabled = !mutationPending,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = if (config.isTv) Modifier.focusHighlight() else Modifier,
            ) {
                DetailActionContent(AppIcons.Delete, "Delete")
            }
        }
        Text(
            "Hash: ${torrent.hash}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        torrent.owner?.takeIf { it.isNotBlank() }?.let { owner ->
            Text(
                "Added by $owner",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SummaryMetric(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun DetailActionContent(icon: ImageVector, text: String) {
    Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(6.dp))
    Text(text)
}

private fun countLabel(count: Int, singular: String, plural: String = "${singular}s"): String =
    "$count ${if (count == 1) singular else plural}"
