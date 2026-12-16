package io.github.loopthread.ferocastclient.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.model.LinkTorrentRequest
import io.github.loopthread.ferocastclient.data.model.MediaItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class MediaLibrarySort(val label: String) {
    TITLE_ASC("Title A–Z"),
    TITLE_DESC("Title Z–A"),
    YEAR_DESC("Newest first"),
    RATING_DESC("Highest rated"),
}

data class MediaLibraryUiState(
    val isLoading: Boolean = false,
    val error: String? = null,
    val items: List<MediaItem> = emptyList(),
    val search: String = "",
    val resultSearch: String = "",
    val sort: MediaLibrarySort = MediaLibrarySort.TITLE_ASC,
    val linkingId: String? = null,
    val linkError: String? = null,
    val linkErrorId: String? = null,
    val linkSuccessId: String? = null,
    val deletingId: String? = null,
    val deleteError: String? = null,
    val deleteErrorId: String? = null,
    val deleteSuccessId: String? = null,
) {
    val isMutating: Boolean get() = linkingId != null || deletingId != null
}

class MediaLibraryViewModel(private val container: AppContainer) : ViewModel() {
    /** Last TV-focused poster, for restoring focus when returning from its detail. */
    var lastFocusedItemId: String? = null

    private val _state = MutableStateFlow(MediaLibraryUiState())
    val state: StateFlow<MediaLibraryUiState> = _state.asStateFlow()
    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var activeQuery = ""

    init { load() }

    fun load() {
        val query = _state.value.search.trim()
        if (loadJob?.isActive == true && query == activeQuery) return
        searchJob?.cancel()
        activeQuery = query
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.value = _state.value.copy(isLoading = true, error = null, resultSearch = query)
            try {
                val list = container.api.listMedia(search = query.ifBlank { null })
                _state.value = _state.value.copy(isLoading = false, items = sortItems(list, _state.value.sort))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(isLoading = false, error = e.message ?: "Could not load your library")
            }
        }
    }

    fun refresh() {
        loadJob?.cancel()
        load()
    }

    fun onSearchChange(v: String) {
        _state.value = _state.value.copy(search = v)
        searchJob?.cancel()
        val query = v.trim()
        searchJob = viewModelScope.launch {
            if (query.isNotEmpty()) delay(300)
            load()
        }
    }

    /** IME Search consumes the pending debounce instead of launching a second request pipeline. */
    fun searchNow() {
        searchJob?.cancel()
        loadJob?.cancel()
        load()
    }

    fun onSortChange(sort: MediaLibrarySort) {
        if (_state.value.sort == sort) return
        _state.value = _state.value.copy(sort = sort, items = sortItems(_state.value.items, sort))
    }

    fun linkTorrent(id: String, link: String) {
        val normalized = link.trim()
        if (normalized.isBlank() || _state.value.isMutating) return
        _state.value = _state.value.copy(
            linkingId = id,
            linkError = null,
            linkErrorId = null,
            linkSuccessId = null,
            deletingId = null,
        )
        viewModelScope.launch {
            try {
                container.api.linkTorrent(id, LinkTorrentRequest(link = normalized))
                _state.value = _state.value.copy(linkingId = null, linkSuccessId = id)
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    linkingId = null,
                    linkErrorId = id,
                    linkError = e.message ?: "Could not link this torrent",
                )
            }
        }
    }

    fun delete(id: String) {
        if (_state.value.isMutating) return
        _state.value = _state.value.copy(
            deletingId = id,
            deleteError = null,
            deleteErrorId = null,
            deleteSuccessId = null,
            linkingId = null,
        )
        viewModelScope.launch {
            try {
                container.api.deleteMedia(id)
                _state.value = _state.value.copy(
                    deletingId = null,
                    deleteSuccessId = id,
                    items = _state.value.items.filterNot { it.id == id },
                )
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    deletingId = null,
                    deleteErrorId = id,
                    deleteError = e.message ?: "Could not remove this title",
                )
            }
        }
    }

    private fun sortItems(items: List<MediaItem>, sort: MediaLibrarySort): List<MediaItem> = when (sort) {
        MediaLibrarySort.TITLE_ASC -> items.sortedBy { it.title.lowercase() }
        MediaLibrarySort.TITLE_DESC -> items.sortedByDescending { it.title.lowercase() }
        MediaLibrarySort.YEAR_DESC -> items.sortedByDescending { it.year.toIntOrNull() ?: 0 }
        MediaLibrarySort.RATING_DESC -> items.sortedByDescending { it.rating }
    }
}
