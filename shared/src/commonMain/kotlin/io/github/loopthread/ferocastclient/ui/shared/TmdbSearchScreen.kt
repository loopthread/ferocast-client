package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import io.github.loopthread.ferocastclient.data.model.MediaSearchResult
import io.github.loopthread.ferocastclient.ui.LocalRailFocused
import io.github.loopthread.ferocastclient.viewmodel.TmdbSearchViewModel
import kotlinx.coroutines.launch

@Composable
fun TmdbSearchScreen(
    viewModel: TmdbSearchViewModel,
    onBack: () -> Unit,
    onOpenDetail: (MediaSearchResult, String) -> Unit,
    config: PlatformUiConfig = LocalPlatformUiConfig.current,
    showHeader: Boolean = config.isTv,
) {
    val state by viewModel.state.collectAsState()
    val railFocused = LocalRailFocused.current
    val focusManager = LocalFocusManager.current
    val posterGridState = rememberLazyGridState()
    val focusScope = rememberCoroutineScope()
    val searchEditing = remember { mutableStateOf(false) }
    val firstResultFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    var initialFocusDone by remember { mutableStateOf(false) }
    var screenHasFocus by remember { mutableStateOf(false) }
    val firstResult = state.results.firstOrNull()
    val firstResultKey = firstResult?.let { "${it.mediaType}-${it.id}" }
    // Held by the viewmodel so it survives disposal; returning from a detail restores
    // focus to the poster that opened it.
    val lastFocusedResultKey = viewModel.lastFocusedResultKey
    val restoreIndex = lastFocusedResultKey?.let { key ->
        state.results.indexOfFirst { "${it.mediaType}-${it.id}" == key }
    } ?: -1
    val restoreResultKey = restoreIndex.takeIf { it >= 0 }
        ?.let { "${state.results[it].mediaType}-${state.results[it].id}" }
        ?: firstResultKey

    // Fill the empty screen with suggestions instead of a dead end. Search stays one tap away.
    LaunchedEffect(viewModel) {
        val initial = viewModel.state.value
        if (!initial.searched && initial.query.isBlank() && initial.results.isEmpty()) {
            viewModel.trending()
        }
    }

    // railFocused is read below but deliberately not a key: when the rail inherits
    // fallback focus after a detail pops, keying on it would relaunch this effect
    // and cancel the in-flight focus request.
    LaunchedEffect(firstResultKey) {
        if (
            config.isTv &&
            !initialFocusDone &&
            firstResultKey != null &&
            !screenHasFocus &&
            // The rail can inherit fallback focus when a detail pops; a restore target
            // still wins so Back returns focus to the poster that opened the detail.
            (!railFocused.value || restoreIndex >= 0)
        ) {
            initialFocusDone = true
            if (restoreIndex > 0) posterGridState.scrollToItem(restoreIndex)
            firstResultFocus.requestFocusWhenReady()
        }
    }
    LaunchedEffect(state.results.isEmpty(), state.isLoading, state.error, railFocused.value) {
        if (
            config.isTv &&
            !initialFocusDone &&
            state.results.isEmpty() &&
            !state.isLoading &&
            !screenHasFocus &&
            !railFocused.value
        ) {
            if (state.error != null) {
                retryFocus.requestFocusWhenReady()
            } else {
                initialFocusDone = true
            }
        }
    }

    fun retry() {
        if (state.query.isBlank()) viewModel.trending() else viewModel.search()
    }

    fun changeType(type: String) {
        if (state.mediaType != type) {
            viewModel.onMediaTypeChange(type)
            if (state.query.isNotBlank()) viewModel.search()
        }
    }

    // TV shares the same 540dp viewport as Media Library; keep filters compact above poster cards.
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
            SharedScreenHeader(title = "TMDB Search", onBack = onBack)
        }

        val searchField: @Composable (Modifier) -> Unit = { fieldModifier ->
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::onQueryChange,
                label = {
                    Text(
                        if (config.isTv && !searchEditing.value) {
                            "Search TMDB · Select to edit"
                        } else {
                            "Search TMDB"
                        },
                    )
                },
                placeholder = { Text("Movie or show title") },
                leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
                trailingIcon = if (state.query.isNotBlank()) {
                    {
                        IconButton(
                            onClick = viewModel::clear,
                            modifier = if (config.isTv) {
                                Modifier
                                    .onCenterActivate(viewModel::clear)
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
                keyboardActions = KeyboardActions(onSearch = { viewModel.search() }),
                modifier = fieldModifier.then(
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

        searchField(Modifier.fillMaxWidth())

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = state.mediaType == "movie",
                onClick = { changeType("movie") },
                label = { Text("Movies") },
                leadingIcon = if (state.mediaType == "movie") {
                    { Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                } else {
                    null
                },
                modifier = if (config.isTv) {
                    Modifier.focusHighlight(shape = MaterialTheme.shapes.small)
                } else {
                    Modifier
                },
            )
            FilterChip(
                selected = state.mediaType == "tv",
                onClick = { changeType("tv") },
                label = { Text("TV shows") },
                leadingIcon = if (state.mediaType == "tv") {
                    { Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                } else {
                    null
                },
                modifier = if (config.isTv) {
                    Modifier.focusHighlight(shape = MaterialTheme.shapes.small)
                } else {
                    Modifier
                },
            )
            if (state.results.isNotEmpty() || state.isLoading) {
                Text(
                    if (state.isLoading) "Searching…" else "${state.results.size} results",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (state.isLoading && state.results.isNotEmpty()) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        if (state.error != null && state.results.isNotEmpty()) {
            ErrorState(
                message = state.error.orEmpty(),
                onRetry = ::retry,
                retryFocusRequester = retryFocus,
            )
        }

        when {
            state.isLoading && state.results.isEmpty() -> {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    LoadingState(label = "Searching TMDB…")
                }
            }

            state.results.isEmpty() && state.error != null -> {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    ErrorState(
                        message = state.error.orEmpty(),
                        onRetry = ::retry,
                        retryFocusRequester = retryFocus,
                        modifier = Modifier.widthIn(max = 560.dp),
                    )
                }
            }

            state.results.isEmpty() -> {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        title = if (state.searched) "No results" else "Find something to watch",
                        message = if (state.searched) {
                            if (state.resultQuery.isBlank()) "No trending titles were returned." else "Nothing matched “${state.resultQuery}”."
                        } else {
                            "Search for a movie or TV show."
                        },
                        icon = AppIcons.Search,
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
                    itemsIndexed(
                        state.results,
                        key = { _, result -> "${result.mediaType}-${result.id}" },
                    ) { index, result ->
                        val isRestoreTarget = restoreResultKey != null &&
                            "${result.mediaType}-${result.id}" == restoreResultKey
                        MediaPosterCard(
                            item = result,
                            onClick = { onOpenDetail(result, state.mediaType.ifBlank { result.mediaType }) },
                            onFocus = {
                                viewModel.lastFocusedResultKey = "${result.mediaType}-${result.id}"
                                focusScope.launch {
                                    posterGridState.scrollFocusedItemIntoView(index)
                                }
                            },
                            fillWidth = true,
                            modifier = if (isRestoreTarget) {
                                Modifier.focusRequester(firstResultFocus)
                            } else {
                                Modifier
                            },
                        )
                    }
                }
            }

            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 400.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(state.results, key = { "${it.mediaType}-${it.id}" }) { result ->
                        SearchResultRow(
                            result = result,
                            onClick = {
                                onOpenDetail(result, state.mediaType.ifBlank { result.mediaType }.ifBlank { "movie" })
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(
    result: MediaSearchResult,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 148.dp)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .clickable(onClick = onClick),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MediaArtwork(
                imageUrl = result.poster,
                mediaType = result.mediaType,
                iconSize = 32.dp,
                modifier = Modifier
                    .width(80.dp)
                    .height(120.dp)
                    .clip(MaterialTheme.shapes.small),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = result.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (result.year.isNotBlank()) {
                        Text(
                            text = result.year,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (result.rating > 0) {
                        if (result.year.isNotBlank()) {
                            Text(
                                text = "·",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = AppIcons.Star,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = result.rating.toString(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (result.overview.isNotBlank()) {
                    Text(
                        text = result.overview,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                imageVector = AppIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .size(24.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
