package io.github.loopthread.ferocastclient.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.model.MediaItem
import io.github.loopthread.ferocastclient.data.model.MediaSearchResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DashboardRow(
    val title: String,
    val items: List<MediaSearchResult> = emptyList(),
)

data class DashboardUiState(
    val isLoading: Boolean = false,
    val error: String? = null,
    val rows: List<DashboardRow> = emptyList(),
)

class DashboardViewModel(private val container: AppContainer) : ViewModel() {
    /** Last TV-focused row poster, for restoring focus when returning from its detail. */
    var lastFocusedPosterId: Long? = null
    var lastFocusedRowTitle: String? = null

    private val _state = MutableStateFlow(DashboardUiState())
    val state: StateFlow<DashboardUiState> = _state.asStateFlow()
    private var loadJob: Job? = null

    fun load() {
        // Initial focus and explicit Refresh can race; never start the same dashboard load twice.
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val api = container.api
                val deferred = listOf(
                    async { DashboardRow("Trending", api.tmdbTrending("movie")) },
                    async { DashboardRow("Popular", api.tmdbPopular("movie")) },
                    async { DashboardRow("Top Rated", api.tmdbTopRated("movie")) },
                    async { DashboardRow("Now Playing", api.tmdbNowPlaying()) },
                    async { DashboardRow("Upcoming", api.tmdbUpcoming()) },
                    async { DashboardRow("Airing Today", api.tmdbAiringToday()) },
                    async { DashboardRow("Continue Watching", api.continueWatching().map { it.toDashboardResult() }) },
                )
                val loadedRows = deferred.awaitAll()
                val continueWatching = loadedRows.last()
                val rows = if (continueWatching.items.isEmpty()) {
                    loadedRows.dropLast(1)
                } else {
                    listOf(continueWatching) + loadedRows.dropLast(1)
                }.filter { it.items.isNotEmpty() }
                _state.update { it.copy(isLoading = false, rows = rows) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false, error = dashboardErrorMessage(e)) }
            }
        }
    }
}

internal fun dashboardErrorMessage(error: Exception): String =
    error.message?.takeIf { it.isNotBlank() }
        ?: "Could not load your dashboard. Check your connection and try again."

internal fun MediaItem.toDashboardResult(): MediaSearchResult = MediaSearchResult(
    id = tmdbId,
    title = title.ifBlank { id },
    overview = overview,
    poster = poster,
    backdrop = backdrop,
    year = year,
    rating = rating,
    mediaType = mediaType,
)
