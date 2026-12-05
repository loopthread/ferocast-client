package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.loopthread.ferocastclient.data.model.TorrentInfo
import io.github.loopthread.ferocastclient.ui.LocalRailFocused
import io.github.loopthread.ferocastclient.viewmodel.TorrentsViewModel
import kotlinx.coroutines.delay

@Composable
fun TorrentsScreen(
    viewModel: TorrentsViewModel,
    onOpenDetail: (String) -> Unit,
    config: PlatformUiConfig = LocalPlatformUiConfig.current,
    showHeader: Boolean = config.isTv,
    onBrowseMedia: () -> Unit = {},
) {
    val state by viewModel.state.collectAsState()
    val railFocused = LocalRailFocused.current
    val firstTorrentFocus = remember { FocusRequester() }
    val refreshFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    val mutationRetryFocus = remember { FocusRequester() }
    var initialFocusDone by remember { mutableStateOf(false) }
    var screenHasFocus by remember { mutableStateOf(false) }
    var editingTorrent by remember { mutableStateOf<TorrentInfo?>(null) }
    var deletingTorrent by remember { mutableStateOf<TorrentInfo?>(null) }
    val firstHash = state.torrents.firstOrNull()?.hash
    val statusCounts = remember(state.torrents) {
        state.torrents.groupingBy(::classifyTorrent).eachCount()
    }
    val summary = remember(state.torrents) {
        torrentCountsSummary(state.torrents.size, statusCounts)
    }

    LaunchedEffect(viewModel) {
        viewModel.load()
        // Files download on demand, so keep progress live while this screen is visible.
        while (true) {
            delay(8_000)
            viewModel.load()
        }
    }
    LaunchedEffect(firstHash, railFocused.value) {
        if (
            config.isTv &&
            !initialFocusDone &&
            firstHash != null &&
            !screenHasFocus &&
            !railFocused.value
        ) {
            initialFocusDone = true
            firstTorrentFocus.requestFocusWhenReady()
        }
    }
    LaunchedEffect(state.torrents.isEmpty(), state.isLoading, state.error, railFocused.value) {
        if (
            config.isTv &&
            !initialFocusDone &&
            state.torrents.isEmpty() &&
            !state.isLoading &&
            !screenHasFocus &&
            !railFocused.value
        ) {
            initialFocusDone = true
            if (state.error != null) {
                retryFocus.requestFocusWhenReady()
            } else {
                refreshFocus.requestFocusWhenReady()
            }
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
                title = "Torrents",
                actions = {
                    HeaderIconAction(
                        icon = AppIcons.Refresh,
                        contentDescription = "Refresh",
                        onClick = viewModel::load,
                        enabled = !state.isLoading && !state.mutation.isPending,
                        modifier = Modifier.focusRequester(refreshFocus),
                    )
                },
            )
        }
        if (state.torrents.isNotEmpty()) {
            // The list already communicates counts; empty and loading states have their own copy.
            Text(
                summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (state.isLoading && state.torrents.isNotEmpty()) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        if (state.error != null && state.torrents.isNotEmpty()) {
            ErrorState(
                message = state.error.orEmpty(),
                onRetry = viewModel::load,
                retryFocusRequester = retryFocus,
            )
        }
        TorrentMutationFeedback(
            state = state.mutation,
            onRetry = viewModel::retryMutation,
            retryFocusRequester = mutationRetryFocus,
        )

        when {
            state.isLoading && state.torrents.isEmpty() -> {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    LoadingState(label = "Loading torrents…")
                }
            }

            state.torrents.isEmpty() && state.error != null -> {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    ErrorState(
                        message = state.error.orEmpty(),
                        onRetry = viewModel::load,
                        retryFocusRequester = retryFocus,
                        modifier = Modifier.widthIn(max = 560.dp),
                    )
                }
            }

            state.torrents.isEmpty() -> {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        title = "No torrents yet",
                        message = "Link a torrent from a media title to start streaming.",
                        icon = AppIcons.Torrents,
                        action = {
                            Button(onClick = onBrowseMedia) {
                                Icon(AppIcons.Movie, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Browse media")
                            }
                        },
                    )
                }
            }

            config.isTv -> {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(state.torrents, key = { it.hash }) { torrent ->
                        TorrentListCard(
                            torrent = torrent,
                            onOpen = { onOpenDetail(torrent.hash) },
                            onDelete = { deletingTorrent = torrent },
                            mutationPending = state.mutation.isPending,
                            focusRequester = if (torrent.hash == firstHash) firstTorrentFocus else null,
                        )
                    }
                }
            }

            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 420.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(state.torrents, key = { it.hash }) { torrent ->
                        TorrentListCard(
                            torrent = torrent,
                            onOpen = { onOpenDetail(torrent.hash) },
                            onDelete = { deletingTorrent = torrent },
                            mutationPending = state.mutation.isPending,
                        )
                    }
                }
            }
        }
    }

    editingTorrent?.let { torrent ->
        TorrentMetadataDialog(
            torrentTitle = torrent.title.ifBlank { torrent.hash },
            initialMetadata = TorrentMetadataInput(
                title = torrent.title,
                category = torrent.category,
                poster = torrent.poster,
                data = torrent.data,
            ),
            onSave = { metadata ->
                viewModel.updateTorrent(torrent.hash, metadata)
                editingTorrent = null
            },
            onDismiss = { editingTorrent = null },
        )
    }
    deletingTorrent?.let { torrent ->
        DeleteTorrentDialog(
            torrentTitle = torrent.title.ifBlank { torrent.hash },
            onConfirm = {
                viewModel.deleteTorrent(torrent.hash)
                deletingTorrent = null
            },
            onDismiss = { deletingTorrent = null },
        )
    }
}

@Composable
private fun TorrentListCard(
    torrent: TorrentInfo,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    mutationPending: Boolean,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
) {
    val config = LocalPlatformUiConfig.current
    val status = classifyTorrent(torrent)
    val interactionSource = remember { MutableInteractionSource() }
    Card(
        modifier = modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .then(
                        if (config.isTv) {
                            Modifier.focusHighlight(shape = MaterialTheme.shapes.medium)
                        } else {
                            Modifier
                        },
                    )
                    .semantics(mergeDescendants = true) { role = Role.Button }
                    .clickable(
                        interactionSource = interactionSource,
                        indication = if (config.isTv) null else LocalIndication.current,
                        onClick = onOpen,
                    ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                MediaArtwork(
                    imageUrl = torrent.poster,
                    iconSize = 32.dp,
                    modifier = Modifier
                        .width(64.dp)
                        .height(96.dp)
                        .clip(MaterialTheme.shapes.small),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        torrent.title.ifBlank { torrent.hash },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TorrentProgress(torrent)
                    if (status == TorrentStatus.Error) {
                        Text(
                            torrent.state.ifBlank { "Torrent reported an error." },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Text(
                        "${torrent.peers} peers  ·  ${torrent.seeds} seeds",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onOpen,
                    modifier = if (config.isTv) Modifier.focusHighlight() else Modifier,
                ) {
                    Icon(AppIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Details")
                }
                TextButton(
                    onClick = onDelete,
                    enabled = !mutationPending,
                    modifier = if (config.isTv) Modifier.focusHighlight() else Modifier,
                ) {
                    Icon(AppIcons.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
