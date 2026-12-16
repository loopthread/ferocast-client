package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.loopthread.ferocastclient.data.model.MediaItem
import io.github.loopthread.ferocastclient.data.model.MediaSearchResult
import io.github.loopthread.ferocastclient.ui.LocalRailFocused
import io.github.loopthread.ferocastclient.viewmodel.MediaLibrarySort
import io.github.loopthread.ferocastclient.viewmodel.MediaLibraryViewModel
import kotlinx.coroutines.launch

@Composable
fun MediaLibraryScreen(
    viewModel: MediaLibraryViewModel,
    onOpenTmdbSearch: () -> Unit,
    onOpenDetail: (MediaItem) -> Unit,
    config: PlatformUiConfig = LocalPlatformUiConfig.current,
    showHeader: Boolean = config.isTv,
) {
    val state by viewModel.state.collectAsState()
    val railFocused = LocalRailFocused.current
    val focusManager = LocalFocusManager.current
    val posterGridState = rememberLazyGridState()
    val focusScope = rememberCoroutineScope()
    val searchEditing = remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    val firstPosterFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    var initialFocusDone by remember { mutableStateOf(false) }
    var screenHasFocus by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    val firstItemId = state.items.firstOrNull()?.id
    // Held by the viewmodel so it survives disposal; returning from a detail restores
    // focus to the poster that opened it.
    val restoreIndex = viewModel.lastFocusedItemId?.let { id -> state.items.indexOfFirst { it.id == id } } ?: -1
    val restoreItemId = restoreIndex.takeIf { it >= 0 }?.let { state.items[it].id } ?: firstItemId

    // railFocused is read below but deliberately not a key: when the rail inherits
    // fallback focus after a detail pops, keying on it would relaunch this effect
    // and cancel the in-flight focus request.
    LaunchedEffect(firstItemId) {
        if (
            config.isTv &&
            !initialFocusDone &&
            firstItemId != null &&
            !screenHasFocus &&
            // The rail can inherit fallback focus when a detail pops; a restore target
            // still wins so Back returns focus to the poster that opened the detail.
            (!railFocused.value || restoreIndex >= 0)
        ) {
            initialFocusDone = true
            if (restoreIndex > 0) posterGridState.scrollToItem(restoreIndex)
            firstPosterFocus.requestFocusWhenReady()
        }
    }
    LaunchedEffect(state.items.isEmpty(), state.isLoading, state.error, railFocused.value) {
        if (
            config.isTv &&
            !initialFocusDone &&
            state.items.isEmpty() &&
            !state.isLoading &&
            !screenHasFocus &&
            !railFocused.value
        ) {
            initialFocusDone = true
            if (state.error != null) {
                retryFocus.requestFocusWhenReady()
            } else {
                searchFocus.requestFocusWhenReady()
            }
        }
    }

    // Keep TV's search/sort chrome compact so the fixed-height poster row fits a 540dp viewport.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .onFocusChanged { screenHasFocus = it.hasFocus }
            .padding(
                horizontal = if (config.isTv) 40.dp else 16.dp,
                vertical = if (config.isTv) 12.dp else 16.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(if (config.isTv) 8.dp else 12.dp),
    ) {
        if (showHeader) {
            SharedScreenHeader(
                title = "Media Library",
                actions = {
                    // TV has a dedicated Search rail destination. Other rail layouts
                    // (wide desktop/tablet) still need a visible way into TMDB search.
                    if (!config.isTv) {
                        HeaderIconAction(
                            icon = AppIcons.Search,
                            contentDescription = "Search media",
                            onClick = onOpenTmdbSearch,
                        )
                    }
                    HeaderIconAction(
                        icon = AppIcons.Refresh,
                        contentDescription = "Refresh",
                        onClick = viewModel::refresh,
                        enabled = !state.isLoading,
                    )
                },
            )
        }

        val searchField: @Composable (Modifier) -> Unit = { fieldModifier ->
            OutlinedTextField(
                value = state.search,
                onValueChange = viewModel::onSearchChange,
                label = {
                    Text(
                        if (config.isTv && !searchEditing.value) {
                            "Search library · Select to edit"
                        } else {
                            "Search library"
                        },
                    )
                },
                placeholder = { Text("Title, tag or keyword") },
                leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
                trailingIcon = if (state.search.isNotBlank()) {
                    {
                        IconButton(
                            onClick = { viewModel.onSearchChange("") },
                            modifier = if (config.isTv) {
                                Modifier
                                    .onCenterActivate { viewModel.onSearchChange("") }
                                    .focusHighlight(shape = CircleShape, scaleFactor = 1f)
                            } else {
                                Modifier
                            },
                        ) {
                            Icon(AppIcons.Close, contentDescription = "Clear search")
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                readOnly = config.isTv && !searchEditing.value,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { viewModel.searchNow() }),
                modifier = fieldModifier
                    .focusRequester(searchFocus)
                    .then(
                        if (config.isTv) {
                            Modifier
                                .editOnCenter(searchEditing)
                                .moveFocusOnVerticalKeys(focusManager)
                        } else {
                            Modifier
                        },
                    ),
            )
        }

        val sortMenu: @Composable () -> Unit = {
            Box {
                OutlinedButton(
                    onClick = { showSortMenu = true },
                    enabled = !state.isMutating,
                ) {
                    Icon(AppIcons.Sort, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Sort: ${state.sort.label}")
                }
                DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                    MediaLibrarySort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label) },
                            onClick = {
                                viewModel.onSortChange(option)
                                showSortMenu = false
                            },
                        )
                    }
                }
            }
        }

        if (config.isTv) {
            searchField(Modifier.fillMaxWidth())
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                MediaLibrarySort.entries.forEachIndexed { index, option ->
                    val shape = SegmentedButtonDefaults.itemShape(index, MediaLibrarySort.entries.size)
                    SegmentedButton(
                        selected = state.sort == option,
                        onClick = { viewModel.onSortChange(option) },
                        shape = shape,
                        enabled = !state.isMutating,
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .focusHighlight(shape = shape),
                    ) {
                        Text(option.label)
                    }
                }
            }
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (maxWidth >= 720.dp) {
                    // Search and sort belong on one line once there is room; phone keeps
                    // them stacked so neither control gets squeezed.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        searchField(Modifier.weight(1f))
                        sortMenu()
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        searchField(Modifier.fillMaxWidth())
                        sortMenu()
                    }
                }
            }
        }

        if (state.isLoading && state.items.isNotEmpty()) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        if (state.error != null && state.items.isNotEmpty()) {
            ErrorState(
                message = state.error.orEmpty(),
                onRetry = viewModel::refresh,
                retryFocusRequester = retryFocus,
            )
        }

        when {
            state.isLoading && state.items.isEmpty() -> {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    LoadingState(label = "Loading your library…")
                }
            }

            state.items.isEmpty() && state.error != null -> {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    ErrorState(
                        message = state.error.orEmpty(),
                        onRetry = viewModel::refresh,
                        retryFocusRequester = retryFocus,
                        modifier = Modifier.widthIn(max = 560.dp),
                    )
                }
            }

            state.items.isEmpty() -> {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val filtering = state.resultSearch.isNotBlank()
                    EmptyState(
                        title = if (!filtering) "Your library is empty" else "No matches",
                        message = if (!filtering) {
                            "Use Search to add movies and shows to your library."
                        } else {
                            "Nothing in your library matches “${state.resultSearch}”."
                        },
                        icon = if (!filtering) AppIcons.Movie else AppIcons.Search,
                        action = {
                            if (filtering) {
                                OutlinedButton(onClick = { viewModel.onSearchChange("") }) {
                                    Icon(AppIcons.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Clear search")
                                }
                            } else {
                                Button(onClick = onOpenTmdbSearch) {
                                    Icon(AppIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Search TMDB")
                                }
                            }
                        },
                    )
                }
            }

            config.isTv -> {
                LazyVerticalGrid(
                    state = posterGridState,
                    columns = GridCells.Adaptive(minSize = 140.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    ) {
                    itemsIndexed(state.items, key = { _, item -> item.id }) { index, item ->
                        MediaPosterCard(
                            item = item.toSearchResult(),
                            onClick = { onOpenDetail(item) },
                            onFocus = {
                                viewModel.lastFocusedItemId = item.id
                                focusScope.launch {
                                    posterGridState.scrollFocusedItemIntoView(index)
                                }
                            },
                            fillWidth = true,
                            modifier = if (item.id == restoreItemId) {
                                Modifier.focusRequester(firstPosterFocus)
                            } else {
                                Modifier
                            },
                        )
                    }
                }
            }

            else -> {
                // Wide windows get two columns of rows instead of a single sparse strip.
                // On a phone the 400dp minimum still yields a single column.
                BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    // Equal card heights only matter when cards sit side by side.
                    val uniformHeight = maxWidth >= 800.dp
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 400.dp),
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(state.items, key = { it.id }) { item ->
                            MediaLibraryRow(
                                item = item,
                                onOpen = { onOpenDetail(item) },
                                modifier = if (uniformHeight) Modifier.heightIn(min = 156.dp) else Modifier,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaLibraryRow(
    item: MediaItem,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) { role = Role.Button }
                    .clickable(onClick = onOpen),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                MediaArtwork(
                    imageUrl = item.poster,
                    mediaType = item.mediaType,
                    iconSize = 32.dp,
                    modifier = Modifier
                        .width(72.dp)
                        .height(108.dp)
                        .clip(MaterialTheme.shapes.small),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        item.title.ifBlank { item.id },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (item.mediaType.isNotBlank()) {
                            Text(
                                text = if (item.mediaType.equals("tv", ignoreCase = true)) "TV" else "Movie",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (item.year.isNotBlank()) {
                            Text(
                                text = "· ${item.year}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (item.rating > 0) {
                            Icon(
                                imageVector = AppIcons.Star,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = item.rating.toString(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (item.overview.isNotBlank()) {
                        Text(
                            item.overview,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (item.linkedTorrents.isNotEmpty()) {
                        val count = item.linkedTorrents.size
                        Text(
                            if (count == 1) "1 linked torrent" else "$count linked torrents",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

private fun MediaItem.toSearchResult() = MediaSearchResult(
    id = tmdbId,
    title = title.ifBlank { id },
    overview = overview,
    poster = poster,
    backdrop = backdrop,
    year = year,
    rating = rating,
    mediaType = mediaType,
)
