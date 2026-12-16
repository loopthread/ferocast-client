package io.github.loopthread.ferocastclient.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.model.MediaSearchResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class TmdbSearchUiState(
    val query: String = "",
    val mediaType: String = "movie",
    val isLoading: Boolean = false,
    val error: String? = null,
    val results: List<MediaSearchResult> = emptyList(),
    val searched: Boolean = false,
    val resultQuery: String = "",
    val resultMediaType: String = "movie",
) {
    val canSearch: Boolean get() = query.isNotBlank() && !isLoading
    val canTrending: Boolean get() = !isLoading
}

class TmdbSearchViewModel(private val container: AppContainer) : ViewModel() {
    /** Last TV-focused result ("mediaType-id"), for restoring focus after its detail. */
    var lastFocusedResultKey: String? = null

    private val _state = MutableStateFlow(TmdbSearchUiState())
    val state: StateFlow<TmdbSearchUiState> = _state.asStateFlow()
    private var requestJob: Job? = null
    private var requestKey: String? = null

    fun onQueryChange(v: String) {
        requestJob?.cancel()
        requestKey = null
        _state.value = _state.value.copy(
            query = v,
            results = emptyList(),
            error = null,
            searched = false,
            isLoading = false,
            resultQuery = "",
        )
    }

    fun onMediaTypeChange(v: String) {
        if (_state.value.mediaType == v) return
        requestJob?.cancel()
        requestKey = null
        _state.value = _state.value.copy(
            mediaType = v,
            results = emptyList(),
            error = null,
            searched = false,
            isLoading = false,
            resultQuery = "",
        )
    }

    fun clear() {
        requestJob?.cancel()
        requestKey = null
        _state.value = TmdbSearchUiState(mediaType = _state.value.mediaType)
    }

    fun search() {
        val s = _state.value
        val query = s.query.trim()
        if (query.isBlank() || s.isLoading) return
        val key = "search:$query:${s.mediaType}"
        if (requestJob?.isActive == true && requestKey == key) return
        requestJob?.cancel()
        requestKey = key
        requestJob = viewModelScope.launch {
            _state.value = _state.value.copy(
                query = query,
                isLoading = true,
                error = null,
                searched = true,
                results = emptyList(),
                resultQuery = query,
                resultMediaType = s.mediaType,
            )
            try {
                val res = container.api.tmdbSearch(query, s.mediaType)
                _state.value = _state.value.copy(isLoading = false, results = res)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    isLoading = false,
                    error = e.message ?: "Could not search TMDB",
                )
            }
        }
    }

    fun trending() {
        val s = _state.value
        if (s.isLoading) return
        val key = "trending:${s.mediaType}"
        if (requestJob?.isActive == true && requestKey == key) return
        requestJob?.cancel()
        requestKey = key
        requestJob = viewModelScope.launch {
            _state.value = _state.value.copy(
                isLoading = true,
                error = null,
                searched = true,
                results = emptyList(),
                resultQuery = "",
                resultMediaType = s.mediaType,
            )
            try {
                val res = container.api.tmdbTrending(s.mediaType)
                _state.value = _state.value.copy(isLoading = false, results = res)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    isLoading = false,
                    error = e.message ?: "Could not load trending titles",
                )
            }
        }
    }
}
