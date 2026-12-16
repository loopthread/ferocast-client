package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.model.FileInfo
import io.github.loopthread.ferocastclient.data.model.MediaDetails
import io.github.loopthread.ferocastclient.data.model.MediaItem
import io.github.loopthread.ferocastclient.data.model.TorrentInfo
import io.github.loopthread.ferocastclient.data.model.TorrentStats
import io.github.loopthread.ferocastclient.data.model.TorznabResult
import io.github.loopthread.ferocastclient.ui.LocalRailFocused
import io.github.loopthread.ferocastclient.util.formatBytes
import io.github.loopthread.ferocastclient.util.isVideoFile
import io.github.loopthread.ferocastclient.util.percent
import io.github.loopthread.ferocastclient.util.videoFileName
import io.github.loopthread.ferocastclient.viewmodel.MediaDetailUiState
import io.github.loopthread.ferocastclient.viewmodel.MediaDetailViewModel
import io.github.loopthread.ferocastclient.viewmodel.MediaMembership
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Keeps the reading column comfortable on ultrawide windows without shrinking the hero. */
private val DetailContentMaxWidth = 1120.dp

@Composable
fun MediaDetailScreen(
    viewModel: MediaDetailViewModel,
    container: AppContainer,
    onBack: () -> Unit,
    onPlay: (String, String, Int) -> Unit,
    config: PlatformUiConfig = LocalPlatformUiConfig.current,
    onOpenTorrentDetail: (String) -> Unit = {},
) {
    val state by viewModel.state.collectAsState()
    val details = state.details
    val libraryItem = state.libraryItem
    val libraryKey = libraryItem?.id
    val imageLoader = rememberAppImageLoader()
    val railFocused = LocalRailFocused.current

    val backFocus = remember { FocusRequester() }
    val removeFocus = remember { FocusRequester() }
    val primaryActionFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    val membershipRetryFocus = remember { FocusRequester() }
    val cancelRemoveFocus = remember { FocusRequester() }
    val editTagsFocus = remember { FocusRequester() }
    val tagFieldFocus = remember { FocusRequester() }
    var initialFocusDone by remember { mutableStateOf(false) }
    var screenHasFocus by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var restoreRemoveFocus by remember { mutableStateOf(false) }
    var focusRemoveAfterAdd by remember { mutableStateOf(false) }
    val editingTags = remember(libraryKey) { mutableStateOf(false) }
    val restoreTagsFocus = remember(libraryKey) { mutableStateOf(false) }

    val playable = remember(libraryItem?.linkedTorrents) {
        firstPlayable(libraryItem?.linkedTorrents.orEmpty())
    }
    val externalOpen = rememberExternalOpenState(
        opener = ::openExternalUrl,
        streamUrlMinter = { hash, fileId -> container.api.mintStreamUrl(hash, fileId) },
    )

    // Stats polling follows composition, not library refreshes, so leaving this screen stops it
    // and a poll can never reset the tag/search/link editors.
    DisposableEffect(viewModel) {
        viewModel.setScreenVisible(true)
        onDispose { viewModel.setScreenVisible(false) }
    }

    LaunchedEffect(state.removed) {
        if (state.removed) {
            confirmRemove = false
            onBack()
        }
    }

    LaunchedEffect(screenHasFocus, railFocused.value, confirmRemove, config.isTv) {
        if (config.isTv && !initialFocusDone && !screenHasFocus && !confirmRemove) {
            // Back lives outside the lazy content. Focusing it gives this screen a stable entry
            // point without asking the list to scroll its hero artwork out of view. The rail
            // check is intentionally absent here: on entry focus may have fallen back to the
            // rail when the opening poster left composition, and the detail should still win.
            initialFocusDone = backFocus.requestFocusWhenReady()
        }
    }

    LaunchedEffect(details, state.membership, state.membershipError, screenHasFocus, railFocused.value) {
        if (
            config.isTv &&
            details != null &&
            state.membership == MediaMembership.UNKNOWN &&
            state.membershipError != null &&
            !screenHasFocus &&
            !railFocused.value
        ) {
            membershipRetryFocus.requestFocusWhenReady()
        }
    }

    LaunchedEffect(details, state.isLoading, screenHasFocus, railFocused.value) {
        if (
            config.isTv &&
            details == null &&
            !state.isLoading &&
            !screenHasFocus &&
            !railFocused.value
        ) {
            retryFocus.requestFocusWhenReady()
        }
    }

    LaunchedEffect(state.inLibrary, state.adding, railFocused.value, confirmRemove) {
        if (
            config.isTv &&
            focusRemoveAfterAdd &&
            state.inLibrary &&
            !state.adding &&
            !confirmRemove &&
            !railFocused.value
        ) {
            focusRemoveAfterAdd = false
            removeFocus.requestFocusWhenReady()
        }
    }

    LaunchedEffect(confirmRemove) {
        if (config.isTv && confirmRemove) {
            cancelRemoveFocus.requestFocusWhenReady()
        }
    }

    LaunchedEffect(confirmRemove, railFocused.value) {
        if (config.isTv && !confirmRemove && restoreRemoveFocus && !railFocused.value) {
            restoreRemoveFocus = false
            removeFocus.requestFocusWhenReady()
        }
    }

    LaunchedEffect(editingTags.value, railFocused.value) {
        if (!config.isTv || railFocused.value) return@LaunchedEffect
        when {
            editingTags.value -> tagFieldFocus.requestFocusWhenReady()
            restoreTagsFocus.value -> {
                restoreTagsFocus.value = false
                editTagsFocus.requestFocusWhenReady()
            }
        }
    }

    LaunchedEffect(editingTags.value, state.tagSaved) {
        if (editingTags.value && state.tagSaved) {
            // Keep the success feedback in the editor briefly before restoring focus to Edit tags.
            delay(650)
            restoreTagsFocus.value = config.isTv
            editingTags.value = false
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // The shared shell supplies a top bar on narrow phone/desktop windows.
        // Rail layouts do not, so keep a visible Back target there and on TV.
        val showHeader = config.isTv || maxWidth >= 600.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged { screenHasFocus = it.hasFocus },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (showHeader) {
                SharedScreenHeader(
                    title = "Details",
                    onBack = onBack,
                    backFocusRequester = backFocus,
                    modifier = Modifier
                        .widthIn(max = DetailContentMaxWidth)
                        .padding(horizontal = if (config.isTv) 40.dp else 16.dp),
                )
            }

            if (details == null) {
                DetailLoading(
                    state = state,
                    retryFocus = retryFocus,
                    onRetry = viewModel::load,
                    modifier = Modifier.weight(1f),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(
                        top = if (showHeader) 8.dp else 16.dp,
                        bottom = if (config.isTv) 24.dp else 16.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(if (config.isTv) 20.dp else 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Compose the details as one item. Separate lazy items below the viewport
                    // are not in the focus tree, which prevents D-pad navigation from reaching
                    // the tags, search fields, and linked-torrent controls. Requesting focus still
                    // uses the normal minimal bring-into-view behavior.
                    item(key = "details") {
                        Column(
                            modifier = Modifier
                                .widthIn(max = DetailContentMaxWidth)
                                .fillMaxWidth()
                                .padding(horizontal = if (config.isTv) 40.dp else 16.dp),
                            verticalArrangement = Arrangement.spacedBy(if (config.isTv) 20.dp else 16.dp),
                        ) {
                            DetailHero(
                                details = details,
                                config = config,
                                primaryActionFocus = primaryActionFocus,
                            )
                            if (state.isLoading || state.isCheckingMembership) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            state.loadError?.let { message ->
                                DetailError(
                                    message = message,
                                    onRetry = viewModel::load,
                                    enabled = !state.isMutating,
                                )
                            }
                            state.membershipError?.let { message ->
                                DetailError(
                                    message = message,
                                    onRetry = viewModel::retryMembership,
                                    enabled = !state.isMutating,
                                    retryFocus = membershipRetryFocus,
                                )
                            }
                            if (state.msg.isNotBlank()) {
                                InfoBanner(message = state.msg)
                            }
                            if (externalOpen.isMinting || externalOpen.message != null) {
                                Box(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                                    ExternalOpenFeedback(externalOpen)
                                }
                            }
                            DetailActionBar(
                                state = state,
                                details = details,
                                playable = playable,
                                config = config,
                                removeFocus = removeFocus,
                                primaryActionFocus = primaryActionFocus,
                                onPlay = onPlay,
                                onAdd = {
                                    focusRemoveAfterAdd = config.isTv
                                    viewModel.addToLibrary()
                                },
                                onRemove = { confirmRemove = true },
                                onExternalStream = { hash, fileId -> externalOpen.onStreamRequest(hash, fileId) },
                                onExternalUrl = { externalOpen.onRequest(it) },
                                streamUrl = container.api::streamUrl,
                            )
                            state.addError?.let { message ->
                                DetailError(
                                    message = message,
                                    onRetry = viewModel::addToLibrary,
                                    enabled = state.canAdd,
                                )
                            }
                            // Tags are a keyboard/text-editing workflow; omit them on TV where
                            // they add a distant focus stop that users cannot meaningfully edit.
                            if (!config.isTv && state.inLibrary && libraryItem != null) {
                                DetailTagsSection(
                                    item = libraryItem,
                                    state = state,
                                    editing = editingTags,
                                    config = config,
                                    editFocus = editTagsFocus,
                                    fieldFocus = tagFieldFocus,
                                    onTagInputChange = viewModel::onTagInputChange,
                                    onEdit = {
                                        viewModel.beginTagEdit()
                                        editingTags.value = true
                                    },
                                    onSave = viewModel::saveTags,
                                    onCancel = {
                                        viewModel.cancelTagEdit()
                                        restoreTagsFocus.value = config.isTv
                                        editingTags.value = false
                                    },
                                )
                            }
                            if (details.overview.isNotBlank()) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                DetailOverview(details.overview, config)
                            }
                            if (state.inLibrary && libraryItem != null) {
                                state.linkError?.let { message ->
                                    DetailError(
                                        message = message,
                                        onRetry = viewModel::retryLink,
                                        enabled = state.canRetryLink,
                                    )
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                SectionTitle("Linked torrents", AppIcons.Torrents)
                                if (libraryItem.linkedTorrents.isEmpty()) {
                                    EmptyState(
                                        title = "No linked torrents",
                                        message = if (config.isTv) {
                                            "Search for a release below to find a torrent."
                                        } else {
                                            "Paste a magnet link, torrent URL, or hash below, or search for a release."
                                        },
                                        icon = AppIcons.Torrents,
                                    )
                                }
                                libraryItem.linkedTorrents.forEach { torrent ->
                                    val hash = torrent.hash
                                    TorrentCard(
                                        torrent = torrent,
                                        stats = state.torrentStats[hash],
                                        expanded = hash in state.expanded,
                                        statsLoading = hash in state.statsLoading,
                                        statsError = state.statsErrors[hash],
                                        statsStale = hash in state.staleTorrents,
                                        canUnlink = !state.isMutating && !state.linkNeedsRefresh,
                                        isUnlinking = hash in state.pendingUnlinks,
                                        canRetryStats = !state.isMutating && hash in state.statsErrors,
                                        config = config,
                                        onToggle = { viewModel.toggleTorrent(hash) },
                                        onUnlink = { viewModel.unlink(hash) },
                                        onRetryStats = { viewModel.retryTorrentStats(hash) },
                                        onOpenDetails = { onOpenTorrentDetail(hash) },
                                        onPlay = onPlay,
                                        onExternal = { hash, fileId -> externalOpen.onStreamRequest(hash, fileId) },
                                        streamUrl = container.api::streamUrl,
                                    )
                                }
                                // TV has no practical way to paste a magnet link; searches and
                                // linked-torrent management cover the remote-driven flow.
                                if (!config.isTv) {
                                    LinkTorrentCard(viewModel = viewModel, state = state, config = config)
                                }
                                TorrentSearchCard(viewModel = viewModel, state = state, config = config)
                                if (state.searchResults.isNotEmpty()) {
                                    SectionTitle("Search results", AppIcons.Search)
                                }
                                state.searchResults.forEach { result ->
                                    TorznabResultRow(
                                        result = result,
                                        config = config,
                                        isLinking = state.isLinking,
                                        canLink = state.canLink,
                                        onLink = { viewModel.linkResult(result.link) },
                                    )
                                }
                            } else {
                                state.linkError?.let { message ->
                                    DetailError(
                                        message = message,
                                        onRetry = viewModel::retryLink,
                                        enabled = state.canRetryLink,
                                    )
                                }
                            }
                            if (details.cast.isNotEmpty()) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                DetailCast(details = details, imageLoader = imageLoader, config = config)
                            }
                        }
                    }
                }
            }
        }
    }

    ExternalLinkDialog(externalOpen)

    if (confirmRemove) {
        val dismissRemove = {
            confirmRemove = false
            restoreRemoveFocus = config.isTv
        }
        AlertDialog(
            onDismissRequest = dismissRemove,
            title = { Text("Remove from library?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "“${details?.title.orEmpty()}” will be removed from your library. " +
                            "The torrents stay on your server.",
                    )
                    state.removeError?.let { message ->
                        DetailError(
                            message = message,
                            onRetry = viewModel::removeFromLibrary,
                            enabled = state.canRemove,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::removeFromLibrary,
                    enabled = state.canRemove,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.tvFocus(config),
                ) {
                    DetailActionContent(AppIcons.LinkOff, if (state.isRemoving) "Removing…" else "Remove")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = dismissRemove,
                    modifier = Modifier
                        .focusRequester(cancelRemoveFocus)
                        .tvFocus(config),
                ) {
                    DetailActionContent(AppIcons.Close, "Cancel")
                }
            },
        )
    }
}

@Composable
private fun DetailLoading(
    state: MediaDetailUiState,
    retryFocus: FocusRequester,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.isLoading) {
        LoadingState(modifier = modifier, label = "Loading details…")
    } else {
        val message = state.loadError?.let { "Could not load details: $it" }
            ?: "Could not load details. An unexpected error occurred."
        Box(modifier = modifier.padding(24.dp), contentAlignment = Alignment.Center) {
            ErrorState(
                message = message,
                onRetry = onRetry,
                retryFocusRequester = retryFocus,
                modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@Composable
private fun DetailHero(
    details: MediaDetails,
    config: PlatformUiConfig,
    primaryActionFocus: FocusRequester,
) {
    val heroShape = MaterialTheme.shapes.extraLarge
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(
                min = when {
                    config.isTv -> 320.dp
                    config.isDesktop -> 260.dp
                    else -> 220.dp
                },
            )
            .then(
                // A remote has no pointer to scroll with, so the hero is a focus stop
                // of its own: pressing Up from the actions scrolls the artwork back
                // into view, and Down returns to the primary action.
                if (config.isTv) {
                    Modifier
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                                primaryActionFocus.requestFocus()
                            } else {
                                false
                            }
                        }
                        .focusProperties { down = primaryActionFocus }
                        .focusHighlight(shape = heroShape)
                        .focusable()
                        .semantics { contentDescription = "Artwork for ${details.title}" }
                } else {
                    Modifier
                },
            )
            .clip(heroShape),
        propagateMinConstraints = true,
    ) {
        // Below this width the poster has to shrink, but keeping it beside the copy
        // reads better than stacking a stranded poster under the title.
        val compact = !config.isTv && maxWidth < 480.dp
        val contentPadding = if (compact) 16.dp else 20.dp
        val posterWidth = when {
            compact -> 96.dp
            config.isTv -> 150.dp
            else -> 132.dp
        }
        // The artwork is decoration: match the parent, never drive the hero's height.
        // A fillMaxSize image here used to make the hero grow to the LazyColumn's viewport.
        Box(Modifier.matchParentSize()) {
            MediaArtwork(
                imageUrl = details.backdrop,
                mediaType = details.mediaType,
                iconSize = 72.dp,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.15f), Color.Black.copy(alpha = 0.88f)),
                    ),
                ),
            )
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = contentPadding, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(if (config.isTv) 20.dp else 14.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Card(
                elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                shape = MaterialTheme.shapes.medium,
            ) {
                MediaArtwork(
                    imageUrl = details.poster,
                    mediaType = details.mediaType,
                    iconSize = 36.dp,
                    modifier = Modifier.width(posterWidth).height(posterWidth * 1.5f),
                )
            }
            DetailHeroCopy(
                details = details,
                config = config,
                compact = compact,
                modifier = Modifier.weight(1f).padding(bottom = 4.dp),
            )
        }
    }
}

@Composable
private fun DetailHeroCopy(
    details: MediaDetails,
    config: PlatformUiConfig,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(if (config.isTv) 10.dp else 6.dp),
    ) {
        Text(
            text = details.title,
            style = if (config.isTv) {
                MaterialTheme.typography.headlineMedium
            } else {
                MaterialTheme.typography.headlineSmall
            },
            color = Color.White,
            maxLines = if (compact) 5 else 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() },
        )
        val facts = listOf(
            mediaTypeLabel(details.mediaType),
            details.year,
            details.runtime.takeIf { it > 0 }?.let { runtimeText(it) }.orEmpty(),
        ).filter { it.isNotBlank() }
        if (facts.isNotEmpty() || details.rating > 0) {
            val factsStyle = if (config.isTv) {
                MaterialTheme.typography.bodyLarge
            } else {
                MaterialTheme.typography.bodySmall
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (details.rating > 0) {
                    Icon(
                        imageVector = AppIcons.Star,
                        contentDescription = null,
                        modifier = Modifier.size(if (config.isTv) 16.dp else 14.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = ratingText(details.rating),
                        style = factsStyle,
                        color = Color.White,
                    )
                    if (facts.isNotEmpty()) {
                        Text(
                            text = "•",
                            style = factsStyle,
                            color = Color.White.copy(alpha = 0.55f),
                        )
                    }
                }
                if (facts.isNotEmpty()) {
                    Text(
                        text = facts.joinToString("  •  "),
                        style = factsStyle,
                        color = Color.White.copy(alpha = 0.9f),
                    )
                }
            }
        }
        if (details.genres.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                details.genres.forEach { genre ->
                    DetailTag(
                        text = genre,
                        containerColor = Color.White.copy(alpha = 0.16f),
                        contentColor = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailOverview(text: String, config: PlatformUiConfig) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var overflowing by remember { mutableStateOf(false) }
    val collapsedLines = if (config.isTv) 4 else 5
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Overview", AppIcons.Info)
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = if (expanded) Int.MAX_VALUE else collapsedLines,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { layout ->
                // Only offer the toggle when the text is actually clipped, so a short
                // synopsis never shows a pointless "Read more".
                if (!expanded) overflowing = layout.hasVisualOverflow
            },
            // Keep prose at a readable measure on wide windows.
            modifier = Modifier.widthIn(max = 760.dp),
        )
        if (overflowing || expanded) {
            TextButton(
                onClick = { expanded = !expanded },
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                modifier = Modifier.tvFocus(config),
            ) {
                Text(if (expanded) "Show less" else "Read more")
            }
        }
    }
}

@Composable
private fun DetailActionBar(
    state: MediaDetailUiState,
    details: MediaDetails,
    playable: Pair<String, FileInfo>?,
    config: PlatformUiConfig,
    removeFocus: FocusRequester,
    primaryActionFocus: FocusRequester,
    onPlay: (String, String, Int) -> Unit,
    onAdd: () -> Unit,
    onRemove: () -> Unit,
    onExternalStream: (String, Int) -> Unit,
    onExternalUrl: (String) -> Unit,
    streamUrl: (String, Int) -> String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(if (config.isTv) 12.dp else 10.dp)) {
        // The primary action (watch, or add when not in the library) is the only filled
        // control, so it reads instantly even when a trailer is also available.
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (config.isTv) 16.dp else 8.dp),
            verticalArrangement = Arrangement.spacedBy(if (config.isTv) 12.dp else 8.dp),
        ) {
            if (playable != null) {
                val (hash, file) = playable
                if (config.supportsInAppPlayback && config.supportsVideoFormat(file.path)) {
                    Button(
                        onClick = { onPlay(streamUrl(hash, file.id), hash, file.id) },
                        modifier = Modifier.tvFocus(config, primaryActionFocus),
                    ) {
                        DetailActionContent(AppIcons.Play, "Play")
                    }
                } else {
                    // Opening the system player is the primary action when in-app
                    // playback is unavailable, so present it as one.
                    Button(
                        onClick = { onExternalStream(hash, file.id) },
                        modifier = Modifier.tvFocus(config, primaryActionFocus),
                    ) {
                        DetailActionContent(AppIcons.OpenExternal, "Open externally")
                    }
                }
            }
            if (!state.inLibrary) {
                Button(
                    onClick = onAdd,
                    enabled = state.canAdd,
                    modifier = Modifier
                        .then(
                            if (config.isTv && playable == null) {
                                Modifier.focusRequester(primaryActionFocus)
                            } else {
                                Modifier
                            },
                        )
                        .tvFocus(config),
                ) {
                    DetailActionContent(AppIcons.Add, if (state.adding) "Adding…" else "Add to library")
                }
            }
            if (details.trailerKey.isNotBlank()) {
                OutlinedButton(
                    onClick = { onExternalUrl("https://www.youtube.com/watch?v=${details.trailerKey}") },
                    modifier = Modifier
                        .then(
                            if (config.isTv && playable == null && state.inLibrary) {
                                Modifier.focusRequester(primaryActionFocus)
                            } else {
                                Modifier
                            },
                        )
                        .tvFocus(config),
                ) {
                    DetailActionContent(AppIcons.OpenExternal, "Open trailer")
                }
            }
        }
        // Library state is secondary; give it its own line so the destructive action
        // is not sitting next to the primary watch button.
        if (state.inLibrary) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DetailTag("In library")
                TextButton(
                    onClick = onRemove,
                    enabled = state.canRemove,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .then(
                            if (config.isTv && playable == null && details.trailerKey.isBlank()) {
                                Modifier.focusRequester(primaryActionFocus)
                            } else {
                                Modifier
                            },
                        )
                        .tvFocus(config, removeFocus),
                ) {
                    DetailActionContent(AppIcons.LinkOff, "Remove from library")
                }
            }
        }
        if (state.inLibrary && playable == null) {
            DetailInlineMessage(
                icon = AppIcons.Movie,
                text = "No playable files yet — link a torrent or search for a release below.",
            )
        }
    }
}

@Composable
private fun DetailTagsSection(
    item: MediaItem,
    state: MediaDetailUiState,
    editing: MutableState<Boolean>,
    config: PlatformUiConfig,
    editFocus: FocusRequester,
    fieldFocus: FocusRequester,
    onTagInputChange: (String) -> Unit,
    onEdit: () -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val savedTags = parseTags(item.tags)
    val fieldEnabled = !state.isMutating && !state.tagSaved
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SectionTitle("Tags", AppIcons.Edit)
            if (!editing.value) {
                TextButton(
                    onClick = onEdit,
                    enabled = state.canSaveTags,
                    modifier = Modifier.tvFocus(config, editFocus),
                ) {
                    DetailActionContent(AppIcons.Edit, "Edit tags")
                }
            }
        }
        if (editing.value) {
            OutlinedTextField(
                value = state.tagInput,
                onValueChange = onTagInputChange,
                label = { Text("Tags (comma separated)") },
                singleLine = true,
                enabled = fieldEnabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (config.isTv) {
                            Modifier
                                .focusRequester(fieldFocus)
                                .editOnCenter(editing)
                                .moveFocusOnVerticalKeys(focusManager)
                        } else {
                            Modifier
                        },
                    ),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onSave,
                    enabled = state.canSaveTags && !state.tagSaved,
                    modifier = Modifier.weight(1f).tvFocus(config),
                ) {
                    DetailActionContent(AppIcons.Check, if (state.isSavingTags) "Saving…" else "Save tags")
                }
                TextButton(
                    onClick = onCancel,
                    enabled = !state.isSavingTags && !state.tagSaved,
                    modifier = Modifier.weight(1f).tvFocus(config),
                ) {
                    DetailActionContent(AppIcons.Close, "Cancel")
                }
            }
            if (state.isSavingTags) {
                MutedText("Saving tags…")
            }
            if (state.tagSaved) {
                Row(
                    modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        AppIcons.Check,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text("Tags saved", color = MaterialTheme.colorScheme.primary)
                }
            }
            state.tagError?.let { message ->
                DetailError(
                    message = message,
                    onRetry = onSave,
                    enabled = state.canSaveTags,
                )
            }
        } else if (savedTags.isEmpty()) {
            DetailInlineMessage(
                icon = AppIcons.Edit,
                text = "No tags yet. Add tags to group titles in your library.",
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                savedTags.forEach { tag -> DetailTag(tag) }
            }
        }
    }
}

@Composable
private fun DetailCast(
    details: MediaDetails,
    imageLoader: ImageLoader,
    config: PlatformUiConfig,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Cast", AppIcons.Person)
        LazyRow(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(listState) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull() ?: continue
                            val delta = change.scrollDelta.y
                            if (delta != 0f) {
                                scope.launch { listState.scroll { scrollBy(delta * 48f) } }
                                change.consume()
                            }
                        }
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(if (config.isTv) 16.dp else 10.dp),
            contentPadding = PaddingValues(vertical = 4.dp),
        ) {
            itemsIndexed(
                items = details.cast,
                key = { index, member -> "cast-$index-${member.name}-${member.character}" },
            ) { _, member ->
                val photoSize = if (config.isTv) 96.dp else 72.dp
                val shape = if (config.isTv) CircleShape else MaterialTheme.shapes.medium
                Column(
                    modifier = Modifier.width(if (config.isTv) 120.dp else 104.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(photoSize)
                            .clip(shape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = AppIcons.Person,
                            contentDescription = null,
                            modifier = Modifier.size(36.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (member.profile.isNotBlank()) {
                            AsyncImage(
                                model = member.profile,
                                imageLoader = imageLoader,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Text(
                        text = member.name,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = member.character,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun TorrentCard(
    torrent: TorrentInfo,
    stats: TorrentStats?,
    expanded: Boolean,
    statsLoading: Boolean,
    statsError: String?,
    statsStale: Boolean,
    canUnlink: Boolean,
    isUnlinking: Boolean,
    canRetryStats: Boolean,
    config: PlatformUiConfig,
    onToggle: () -> Unit,
    onUnlink: () -> Unit,
    onRetryStats: () -> Unit,
    onOpenDetails: () -> Unit,
    onPlay: (String, String, Int) -> Unit,
    onExternal: (String, Int) -> Unit,
    streamUrl: (String, Int) -> String,
) {
    val displayed = remember(torrent, stats) {
        if (stats == null) {
            torrent
        } else {
            torrent.copy(
                size = stats.total.takeIf { it > 0 } ?: torrent.size,
                downloaded = stats.downloaded,
                finished = stats.finished,
                peers = stats.peers,
                seeds = stats.seeds,
                state = stats.state.ifBlank { torrent.state },
            )
        }
    }
    val videos = remember(displayed.files) { displayed.files.filter { isVideoFile(it.path) } }
    val hiddenFiles = displayed.files.size - videos.size
    val expandedFilesBringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(expanded, videos) {
        if (expanded && videos.isNotEmpty()) {
            expandedFilesBringIntoView.bringIntoView()
        }
    }
    val progress = percent(displayed.downloaded, displayed.size)
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(if (config.isTv) 16.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (config.isTv) 12.dp else 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = displayed.title.ifBlank { displayed.hash },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    MutedText(
                        text = "${torrentStatus(displayed)}  •  " +
                            "${formatBytes(displayed.downloaded)} / ${formatBytes(displayed.size)}  •  " +
                            countLabel(videos.size, "playable file"),
                    )
                }
                Text("$progress%", style = MaterialTheme.typography.labelLarge)
            }
            if (displayed.size > 0) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (statsLoading) {
                DetailInlineMessage(AppIcons.Refresh, "Refreshing stats…")
            }
            statsError?.let { message ->
                DetailError(
                    message = message,
                    onRetry = onRetryStats,
                    enabled = canRetryStats,
                )
            }
            if (statsStale) {
                DetailInlineMessage(
                    icon = AppIcons.History,
                    text = if (stats != null) {
                        "Stats are out of date; showing the last available values."
                    } else {
                        "Stats are unavailable; torrent details may be out of date."
                    },
                )
            }
            stats?.error?.takeIf { it.isNotBlank() }?.let { message ->
                ErrorState(
                    message = "Torrent error: $message",
                    modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(onClick = onToggle, modifier = Modifier.tvFocus(config)) {
                    DetailActionContent(AppIcons.Folder, if (expanded) "Hide files" else "Show files")
                }
                TextButton(onClick = onOpenDetails, modifier = Modifier.tvFocus(config)) {
                    DetailActionContent(AppIcons.Info, "Details")
                }
                TextButton(
                    onClick = onUnlink,
                    enabled = canUnlink,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.tvFocus(config),
                ) {
                    DetailActionContent(AppIcons.LinkOff, if (isUnlinking) "Unlinking…" else "Unlink")
                }
            }
            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (videos.isEmpty()) {
                    DetailInlineMessage(AppIcons.Movie, "No video files in this torrent.")
                } else {
                    videos.forEachIndexed { index, file ->
                        LinkedVideoFile(
                            file = file,
                            hash = displayed.hash,
                            config = config,
                            onPlay = onPlay,
                            onExternal = onExternal,
                            streamUrl = streamUrl,
                            bringIntoViewRequester = if (index == 0) expandedFilesBringIntoView else null,
                        )
                    }
                }
                if (hiddenFiles > 0) {
                    MutedText("${countLabel(hiddenFiles, "non-video file")} hidden.")
                }
            }
        }
    }
}

@Composable
private fun LinkedVideoFile(
    file: FileInfo,
    hash: String,
    config: PlatformUiConfig,
    onPlay: (String, String, Int) -> Unit,
    onExternal: (String, Int) -> Unit,
    streamUrl: (String, Int) -> String,
    bringIntoViewRequester: BringIntoViewRequester? = null,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        val compact = !config.isTv && maxWidth < 360.dp
        if (compact) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LinkedVideoFileInfo(file)
                LinkedVideoFileActions(
                    file = file,
                    hash = hash,
                    config = config,
                    onPlay = onPlay,
                    onExternal = onExternal,
                    streamUrl = streamUrl,
                    bringIntoViewRequester = bringIntoViewRequester,
                )
            }
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(if (config.isTv) 12.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LinkedVideoFileInfo(file, modifier = Modifier.weight(1f))
                LinkedVideoFileActions(
                    file = file,
                    hash = hash,
                    config = config,
                    onPlay = onPlay,
                    onExternal = onExternal,
                    streamUrl = streamUrl,
                    bringIntoViewRequester = bringIntoViewRequester,
                )
            }
        }
    }
}

@Composable
private fun LinkedVideoFileInfo(file: FileInfo, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            AppIcons.Movie,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = videoFileName(file.path),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            MutedText(
                text = "${percent(file.downloaded, file.length)}%  •  ${formatBytes(file.length)}",
            )
        }
    }
}

@Composable
private fun LinkedVideoFileActions(
    file: FileInfo,
    hash: String,
    config: PlatformUiConfig,
    onPlay: (String, String, Int) -> Unit,
    onExternal: (String, Int) -> Unit,
    streamUrl: (String, Int) -> String,
    bringIntoViewRequester: BringIntoViewRequester? = null,
) {
    Column(
        modifier = Modifier.then(
            bringIntoViewRequester?.let { Modifier.bringIntoViewRequester(it) } ?: Modifier,
        ),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (config.supportsInAppPlayback && config.supportsVideoFormat(file.path)) {
                TextButton(
                    onClick = { onPlay(streamUrl(hash, file.id), hash, file.id) },
                    modifier = Modifier.tvFocus(config),
                ) {
                    DetailActionContent(AppIcons.Play, "Play")
                }
            }
            TextButton(
                onClick = { onExternal(hash, file.id) },
                modifier = Modifier.tvFocus(config),
            ) {
                DetailActionContent(AppIcons.OpenExternal, "Open externally")
            }
        }
        if (bringIntoViewRequester != null) {
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun LinkTorrentCard(
    viewModel: MediaDetailViewModel,
    state: MediaDetailUiState,
    config: PlatformUiConfig,
) {
    val focusManager = LocalFocusManager.current
    val editing = rememberSaveable { mutableStateOf(false) }
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(if (config.isTv) 16.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionTitle("Link a torrent", AppIcons.Link)
            OutlinedTextField(
                value = state.linkInput,
                onValueChange = viewModel::onLinkInputChange,
                label = { Text("Magnet link, URL, or hash") },
                supportingText = { Text("Paste a magnet link, .torrent URL, or torrent hash.") },
                leadingIcon = { Icon(AppIcons.Link, contentDescription = null) },
                singleLine = true,
                enabled = !state.isMutating,
                readOnly = config.isTv && !editing.value,
                modifier = Modifier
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
            Button(
                onClick = viewModel::linkTorrent,
                enabled = state.canLinkInput,
                modifier = Modifier.fillMaxWidth().tvFocus(config),
            ) {
                DetailActionContent(AppIcons.Link, if (state.isLinking) "Linking…" else "Link torrent")
            }
        }
    }
}

@Composable
private fun TorrentSearchCard(
    viewModel: MediaDetailViewModel,
    state: MediaDetailUiState,
    config: PlatformUiConfig,
) {
    val focusManager = LocalFocusManager.current
    val editing = rememberSaveable { mutableStateOf(false) }
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(if (config.isTv) 16.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionTitle("Search torrents", AppIcons.Search)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::onSearchQueryChange,
                    label = { Text("Release name") },
                    singleLine = true,
                    readOnly = config.isTv && !editing.value,
                    supportingText = tvEditSupportingText(editing.value),
                    modifier = Modifier
                        .weight(1f)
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
                Button(
                    onClick = viewModel::runSearch,
                    enabled = state.canSearch,
                    modifier = Modifier.tvFocus(config),
                ) {
                    DetailActionContent(AppIcons.Search, if (state.searching) "Searching…" else "Search")
                }
            }
            state.searchError?.let { message ->
                DetailError(
                    message = message,
                    onRetry = viewModel::runSearch,
                    enabled = state.canSearch,
                )
            }
            if (state.searched && state.searchResults.isEmpty() && state.searchError == null && !state.searching) {
                EmptyState(
                    title = "No releases found",
                    message = "Try another release name, or link a torrent using a magnet link, URL, or hash.",
                    icon = AppIcons.Search,
                )
            }
        }
    }
}

@Composable
private fun TorznabResultRow(
    result: TorznabResult,
    config: PlatformUiConfig,
    isLinking: Boolean,
    canLink: Boolean,
    onLink: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(if (config.isTv) 16.dp else 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = result.title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val metadata = listOfNotNull(
                    result.indexer,
                    result.size?.let { formatBytes(it) },
                    result.seeders?.let { countLabel(it, "seed") },
                    result.peers?.let { countLabel(it, "peer") },
                ).filter { it.isNotBlank() }.joinToString("  •  ")
                if (metadata.isNotBlank()) {
                    MutedText(metadata)
                }
            }
            Button(
                onClick = onLink,
                enabled = canLink,
                modifier = Modifier.tvFocus(config),
            ) {
                DetailActionContent(AppIcons.Link, if (isLinking) "Linking…" else "Link")
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String, icon: ImageVector? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
    }
}

@Composable
private fun DetailActionContent(icon: ImageVector, text: String) {
    Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(6.dp))
    Text(text)
}

@Composable
private fun DetailInlineMessage(icon: ImageVector, text: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun MutedText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun DetailTag(
    text: String,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Surface(shape = MaterialTheme.shapes.small, color = containerColor, contentColor = contentColor) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun DetailError(
    message: String,
    onRetry: () -> Unit,
    enabled: Boolean,
    retryFocus: FocusRequester? = null,
) {
    ErrorState(
        message = message,
        onRetry = onRetry.takeIf { enabled },
        retryFocusRequester = retryFocus,
        modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun InfoBanner(message: String) {
    Surface(
        modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AppIcons.Info, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(message, modifier = Modifier.weight(1f))
        }
    }
}

private fun Modifier.tvFocus(config: PlatformUiConfig, requester: FocusRequester? = null): Modifier {
    if (!config.isTv) return this
    val focused = if (requester != null) focusRequester(requester) else this
    return focused.focusHighlight()
}

private fun firstPlayable(torrents: List<TorrentInfo>): Pair<String, FileInfo>? {
    for (torrent in torrents) {
        val file = torrent.files.firstOrNull { isVideoFile(it.path) } ?: continue
        return torrent.hash to file
    }
    return null
}

private fun runtimeText(runtimeMinutes: Long): String {
    val hours = runtimeMinutes / 60
    val minutes = runtimeMinutes % 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}

private fun torrentStatus(torrent: TorrentInfo): String = when {
    torrent.finished -> "Complete"
    torrent.downloaded > 0 -> "Partly cached"
    else -> "Not downloaded"
}

private fun countLabel(count: Number, singular: String, plural: String = "${singular}s"): String =
    "$count ${if (count.toLong() == 1L) singular else plural}"

private fun parseTags(raw: String): List<String> =
    raw.split(",").map { it.trim() }.filter { it.isNotBlank() }

private fun mediaTypeLabel(raw: String): String = when (raw.lowercase()) {
    "movie" -> "Movie"
    "tv" -> "TV"
    else -> raw.replaceFirstChar { it.uppercase() }
}

private fun ratingText(rating: Double): String =
    if (rating > 0) "${(rating * 10).toInt() / 10.0}" else ""
