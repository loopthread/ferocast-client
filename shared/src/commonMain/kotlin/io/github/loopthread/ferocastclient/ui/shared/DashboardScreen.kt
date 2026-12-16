package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.loopthread.ferocastclient.data.model.MediaSearchResult
import io.github.loopthread.ferocastclient.ui.LocalRailFocused
import io.github.loopthread.ferocastclient.viewmodel.DashboardViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * TV Home viewport: one full MediaRow (28dp title + 8dp gap + 308dp poster row:
 * 300dp card + 8dp row padding) plus the 20dp item gap and the next row's 36dp
 * heading block (28dp title + 8dp gap). The next heading peeks as the scroll cue
 * while its posters stay below the fold, instead of slicing mid-card.
 */
private val TvHomeViewportHeight = 400.dp

@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onOpenDetail: (MediaSearchResult) -> Unit,
    config: PlatformUiConfig = LocalPlatformUiConfig.current,
    showHeader: Boolean = config.isTv,
    onOpenTmdbSearch: () -> Unit = {},
) {
    val state by viewModel.state.collectAsState()
    val railFocused = LocalRailFocused.current
    val firstPosterFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    var initialFocusDone by remember { mutableStateOf(false) }
    var screenHasFocus by remember { mutableStateOf(false) }
    val firstItemId = state.rows.firstOrNull()?.items?.firstOrNull()?.id
    val listState = rememberLazyListState()
    var focusedRowItemIndex by remember { mutableIntStateOf(0) }
    // Held by the viewmodel so it survives disposal; returning from a detail restores
    // focus to the poster that opened it.
    val lastFocusedPosterId = viewModel.lastFocusedPosterId
    val lastFocusedRowTitle = viewModel.lastFocusedRowTitle
    val restoreRowIndex = state.rows.indexOfFirst { row ->
        row.title == lastFocusedRowTitle && row.items.any { it.id == lastFocusedPosterId }
    }.takeIf { it >= 0 } ?: 0
    val restorePosterId = lastFocusedPosterId?.takeIf { id ->
        state.rows.getOrNull(restoreRowIndex)?.items?.any { it.id == id } == true
    }
    val focusScope = rememberCoroutineScope()

    // Snap the list to the focused row's top after recomposition. Doing this from the
    // focus callback loses the race against focus bring-into-view, which minimal-scrolls
    // and leaves a sliver of the previous row at the top edge.
    LaunchedEffect(focusedRowItemIndex, state.rows) {
        if (config.isTv && state.rows.isNotEmpty()) {
            val totalItems = (if (state.isLoading) 1 else 0) +
                (if (state.error != null) 1 else 0) +
                state.rows.sumOf { if (it.items.isEmpty()) 2 else 1 }
            if (totalItems > 0) {
                listState.animateScrollToItem(focusedRowItemIndex.coerceIn(0, totalItems - 1))
            }
        }
    }

    LaunchedEffect(viewModel) { viewModel.load() }
    // railFocused is read below but deliberately not a key: when the rail inherits
    // fallback focus after a detail pops, keying on it would relaunch this effect
    // and cancel the in-flight focus request. The request itself runs in the
    // composition scope for the same reason: entry reload flips isLoading, and an
    // effect-key relaunch would cancel it before focus lands. Waiting for loading
    // to settle keeps restore indices stable (no transient loading item).
    LaunchedEffect(firstItemId) {
        if (
            config.isTv &&
            !initialFocusDone &&
            firstItemId != null &&
            !screenHasFocus &&
            // The rail can inherit fallback focus when a detail pops; a restore target
            // still wins so Back returns focus to the poster that opened the detail.
            (!railFocused.value || restorePosterId != null)
        ) {
            initialFocusDone = true
            focusScope.launch {
                while (viewModel.state.value.isLoading) delay(50)
                var settledIndex = -1
                if (restorePosterId != null) {
                    // Recompute against settled state: indices captured at effect time
                    // may include the transient loading item.
                    val settled = viewModel.state.value
                    val settledRowIndex = settled.rows.indexOfFirst { row ->
                        row.title == lastFocusedRowTitle && row.items.any { it.id == restorePosterId }
                    }
                    if (settledRowIndex >= 0) {
                        settledIndex = (if (settled.error != null) 1 else 0) +
                            settled.rows.take(settledRowIndex).sumOf { if (it.items.isEmpty()) 2 else 1 }
                        focusedRowItemIndex = settledIndex
                        listState.scrollToItem(settledIndex)
                    }
                }
                firstPosterFocus.requestFocusWhenReady()
                if (settledIndex >= 0) {
                    // Focus bring-into-view minimal-scrolls after the request and can
                    // leave a sliver of the previous row; re-snap to the row top.
                    withFrameNanos { }
                    listState.scrollToItem(settledIndex)
                }
            }
        }
    }
    LaunchedEffect(state.rows.isEmpty(), state.isLoading, state.error, railFocused.value) {
        if (
            config.isTv &&
            !initialFocusDone &&
            state.rows.isEmpty() &&
            !state.isLoading &&
            state.error != null &&
            !screenHasFocus &&
            !railFocused.value
        ) {
            retryFocus.requestFocusWhenReady()
        }
    }

    val header: @Composable () -> Unit = {
        SharedScreenHeader(
            title = "Home",
            actions = {
                // TV reaches Search through the rail; wide pointer layouts need their own
                // entry point here, otherwise Search is only reachable from the Media screen.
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
                    onClick = viewModel::load,
                    enabled = !state.isLoading,
                )
            },
        )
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
        if (showHeader) header()

        when {
            state.isLoading && state.rows.isEmpty() -> {
                LoadingState(modifier = Modifier.weight(1f), label = "Loading your library…")
            }

            state.rows.isEmpty() && state.error != null -> {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    ErrorState(
                        message = state.error.orEmpty(),
                        onRetry = viewModel::load,
                        retryFocusRequester = retryFocus,
                        modifier = Modifier.widthIn(max = 560.dp),
                    )
                }
            }

            state.rows.isEmpty() -> {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        title = "No content yet",
                        message = "Search TMDB to add media to your library.",
                        icon = AppIcons.Movie,
                        action = {
                            Button(onClick = onOpenTmdbSearch) {
                                Icon(AppIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Search TMDB")
                            }
                        },
                    )
                }
            }

            else -> {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (config.isTv) {
                                    Modifier.height(TvHomeViewportHeight)
                                } else {
                                    Modifier.fillMaxSize()
                                },
                            ),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(if (config.isTv) 20.dp else 16.dp),
                    ) {
                        if (state.isLoading && state.rows.isNotEmpty()) {
                            item(key = "loading") {
                                Text(
                                    "Refreshing…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        state.error?.let { message ->
                            item(key = "error") {
                                ErrorState(message = message, onRetry = viewModel::load)
                            }
                        }
                        val firstRowItemIndex =
                            (if (state.isLoading && state.rows.isNotEmpty()) 1 else 0) +
                                (if (state.error != null) 1 else 0)
                        state.rows.forEachIndexed { rowIndex, row ->
                            if (row.items.isEmpty()) {
                                item(key = "heading-${row.title}") {
                                    Text(
                                        text = row.title,
                                        style = MaterialTheme.typography.titleLarge,
                                        modifier = Modifier.semantics { heading() },
                                    )
                                }
                                item(key = "empty-${row.title}") {
                                    Text(
                                        "Nothing here yet.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            } else {
                                item(key = "row-${row.title}") {
                                    MediaRow(
                                        title = row.title,
                                        items = row.items,
                                        onOpenDetail = onOpenDetail,
                                        focusRequester = if (rowIndex == restoreRowIndex) firstPosterFocus else null,
                                        focusItemId = if (rowIndex == restoreRowIndex) {
                                            restorePosterId ?: firstItemId
                                        } else {
                                            null
                                        },
                                        onRowFocus = {
                                            focusedRowItemIndex = firstRowItemIndex + rowIndex
                                        },
                                        onPosterFocus = { item ->
                                            viewModel.lastFocusedPosterId = item.id
                                            viewModel.lastFocusedRowTitle = row.title
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
