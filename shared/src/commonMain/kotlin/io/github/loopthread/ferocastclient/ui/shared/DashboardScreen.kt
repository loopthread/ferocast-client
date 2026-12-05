package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

    LaunchedEffect(viewModel) { viewModel.load() }
    LaunchedEffect(firstItemId, railFocused.value) {
        if (
            config.isTv &&
            !initialFocusDone &&
            firstItemId != null &&
            !screenHasFocus &&
            !railFocused.value
        ) {
            initialFocusDone = true
            firstPosterFocus.requestFocusWhenReady()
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
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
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
                                    focusRequester = if (rowIndex == 0) firstPosterFocus else null,
                                    focusItemId = firstItemId,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
