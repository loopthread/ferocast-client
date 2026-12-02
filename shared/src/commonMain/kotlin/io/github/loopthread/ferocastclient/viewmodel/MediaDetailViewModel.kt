package io.github.loopthread.ferocastclient.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.loopthread.ferocastclient.data.api.ApiException
import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.model.CreateMediaRequest
import io.github.loopthread.ferocastclient.data.model.LinkTorrentRequest
import io.github.loopthread.ferocastclient.data.model.MediaDetails
import io.github.loopthread.ferocastclient.data.model.MediaItem
import io.github.loopthread.ferocastclient.data.model.TorrentStats
import io.github.loopthread.ferocastclient.data.model.TorznabResult
import io.github.loopthread.ferocastclient.data.model.UpdateMediaRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class MediaMembership {
    UNKNOWN,
    IN_LIBRARY,
    NOT_IN_LIBRARY,
}

data class MediaDetailUiState(
    val isLoading: Boolean = false,
    val loadError: String? = null,
    val details: MediaDetails? = null,
    val membership: MediaMembership = MediaMembership.UNKNOWN,
    val isCheckingMembership: Boolean = false,
    val membershipError: String? = null,
    val libraryItem: MediaItem? = null,
    val adding: Boolean = false,
    val addError: String? = null,
    val isLinking: Boolean = false,
    val linkError: String? = null,
    val linkNeedsRefresh: Boolean = false,
    val linkInput: String = "",
    val pendingUnlinks: Set<String> = emptySet(),
    val unlinkErrors: Map<String, String> = emptyMap(),
    val isRemoving: Boolean = false,
    val removeError: String? = null,
    val removed: Boolean = false,
    val isSavingTags: Boolean = false,
    val tagError: String? = null,
    val tagSaved: Boolean = false,
    val msg: String = "",
    val tagInput: String = "",
    val searchQuery: String = "",
    val searchResults: List<TorznabResult> = emptyList(),
    val searching: Boolean = false,
    val searched: Boolean = false,
    val searchError: String? = null,
    val expanded: Set<String> = emptySet(),
    val tmdbId: Long = 0,
    val tmdbType: String = "movie",
    val torrentStats: Map<String, TorrentStats> = emptyMap(),
    val statsLoading: Set<String> = emptySet(),
    val statsErrors: Map<String, String> = emptyMap(),
    val staleTorrents: Set<String> = emptySet(),
    internal val mutationVersion: Long = 0,
) {
    val inLibrary: Boolean get() = membership == MediaMembership.IN_LIBRARY
    val isMutating: Boolean
        get() = adding || isLinking || pendingUnlinks.isNotEmpty() || isRemoving || isSavingTags
    val canAdd: Boolean
        get() = !isLoading && !isCheckingMembership && !isMutating && !linkNeedsRefresh &&
            membership == MediaMembership.NOT_IN_LIBRARY && details != null
    val canLink: Boolean
        get() = !isLoading && !isCheckingMembership && !isMutating && !linkNeedsRefresh &&
            membership != MediaMembership.UNKNOWN && details != null
    val canLinkInput: Boolean
        get() = canLink && inLibrary && libraryItem != null && linkInput.isNotBlank()
    val canRemove: Boolean
        get() = !isLoading && !isMutating && !linkNeedsRefresh && inLibrary && libraryItem != null
    val canSaveTags: Boolean
        get() = !isMutating && !linkNeedsRefresh && inLibrary && libraryItem != null
    val canRetryLink: Boolean
        get() = !isMutating && linkError != null && membership != MediaMembership.UNKNOWN &&
            (linkNeedsRefresh || libraryItem != null || !inLibrary)
    val canSearch: Boolean
        get() = !searching && normalizeWhitespace(searchQuery).isNotEmpty()
}

private data class PendingLink(val link: String, val clearInput: Boolean)

class MediaDetailViewModel(
    private val container: AppContainer,
    libraryId: String?,
    tmdbId: Long,
    tmdbType: String,
) : ViewModel() {
    private var currentLibraryId: String? = libraryId
    private val _state = MutableStateFlow(
        MediaDetailUiState(tmdbId = tmdbId, tmdbType = tmdbType.ifBlank { "movie" }, isLoading = true),
    )
    val state: StateFlow<MediaDetailUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var membershipJob: Job? = null
    private var searchJob: Job? = null
    private var statsJob: Job? = null
    private var statsRequestJob: Job? = null
    private var requestGeneration = 0L
    private var searchGeneration = 0L
    private var statsGeneration = 0L
    private var screenVisible = false
    private var pendingLink: PendingLink? = null

    init { load() }

    fun load() {
        if (_state.value.isMutating) return
        val generation = ++requestGeneration
        loadJob?.cancel()
        membershipJob?.cancel()
        _state.update {
            it.copy(
                isLoading = true,
                isCheckingMembership = false,
                loadError = null,
                membershipError = null,
                membership = MediaMembership.UNKNOWN,
            )
        }
        loadJob = viewModelScope.launch {
            try {
                val initial = _state.value
                var type = initial.tmdbType.ifBlank { "movie" }
                var id = initial.tmdbId
                var item: MediaItem? = null
                currentLibraryId?.let { libraryId ->
                    item = container.api.getMedia(libraryId)
                    type = item.mediaType.ifBlank { type }
                    id = item.tmdbId
                }
                val details = container.api.tmdbDetails(id, type)
                if (generation != requestGeneration) return@launch
                _state.update {
                    it.copy(
                        details = details,
                        tmdbId = id,
                        tmdbType = type,
                        searchQuery = if (it.details == null) details.title else it.searchQuery,
                    )
                }
                if (item == null) {
                    checkMembership(details, generation)
                } else {
                    currentLibraryId = item.id
                    _state.update {
                        it.copy(
                            isLoading = false,
                            isCheckingMembership = false,
                            details = details,
                            libraryItem = item,
                            membership = MediaMembership.IN_LIBRARY,
                            membershipError = null,
                            tagInput = if (it.libraryItem?.id == item.id && it.details != null) {
                                it.tagInput
                            } else {
                                item.tags
                            },
                            tmdbId = id,
                            tmdbType = type,
                        )
                    }
                    refreshLinkedTorrentStats()
                }
            } catch (e: CancellationException) {
                if (generation == requestGeneration) {
                    _state.update {
                        it.copy(
                            isLoading = false,
                            isCheckingMembership = false,
                            membership = MediaMembership.UNKNOWN,
                            loadError = if (it.details == null) {
                                "Details load was cancelled. Try again."
                            } else {
                                it.loadError
                            },
                            membershipError = if (it.details != null && it.membershipError == null) {
                                "Library check was cancelled. Try again."
                            } else {
                                it.membershipError
                            },
                        )
                    }
                }
                throw e
            } catch (e: Exception) {
                if (generation == requestGeneration) {
                    _state.update {
                        it.copy(
                            isLoading = false,
                            isCheckingMembership = false,
                            membership = MediaMembership.UNKNOWN,
                            loadError = errorMessage(e, "Could not load details"),
                        )
                    }
                }
            }
        }
    }

    fun retryMembership() {
        val details = _state.value.details ?: return
        if (_state.value.isMutating || _state.value.isCheckingMembership) return
        val generation = ++requestGeneration
        loadJob?.cancel()
        membershipJob?.cancel()
        _state.update {
            it.copy(
                isCheckingMembership = true,
                membershipError = null,
                membership = MediaMembership.UNKNOWN,
            )
        }
        membershipJob = viewModelScope.launch {
            checkMembership(details, generation)
        }
    }

    private suspend fun checkMembership(details: MediaDetails, generation: Long) {
        _state.update {
            it.copy(
                isCheckingMembership = true,
                membershipError = null,
                membership = MediaMembership.UNKNOWN,
            )
        }
        val libraryId = currentLibraryId
        val existing = try {
            if (libraryId != null) {
                container.api.getMedia(libraryId)
            } else {
                container.api.mediaByTmdb(_state.value.tmdbId.toString(), _state.value.tmdbType)
            }
        } catch (e: CancellationException) {
            if (generation == requestGeneration) {
                _state.update {
                    it.copy(
                        isCheckingMembership = false,
                        membership = MediaMembership.UNKNOWN,
                        membershipError = "Library check was cancelled. Try again.",
                    )
                }
            }
            throw e
        } catch (e: ApiException) {
            if (libraryId == null && e.status == 404) {
                null
            } else {
                if (generation == requestGeneration) {
                    _state.update {
                        it.copy(
                            isLoading = false,
                            isCheckingMembership = false,
                            membership = MediaMembership.UNKNOWN,
                            membershipError = errorMessage(e, "Could not check your library"),
                        )
                    }
                }
                return
            }
        } catch (e: Exception) {
            if (generation == requestGeneration) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        isCheckingMembership = false,
                        membership = MediaMembership.UNKNOWN,
                        membershipError = errorMessage(e, "Could not check your library"),
                    )
                }
            }
            return
        }
        if (generation != requestGeneration) return
        if (existing != null) currentLibraryId = existing.id
        _state.update {
            it.copy(
                isLoading = false,
                isCheckingMembership = false,
                details = details,
                libraryItem = existing,
                membership = if (existing == null) {
                    MediaMembership.NOT_IN_LIBRARY
                } else {
                    MediaMembership.IN_LIBRARY
                },
                membershipError = null,
                tagInput = if (existing != null && it.libraryItem?.id == existing.id) {
                    it.tagInput
                } else {
                    existing?.tags.orEmpty()
                },
            )
        }
        refreshLinkedTorrentStats()
    }

    fun onLinkInputChange(v: String) {
        _state.update {
            it.copy(
                linkInput = v,
                linkError = if (it.linkNeedsRefresh) it.linkError else null,
                msg = "",
            )
        }
    }

    fun onTagInputChange(v: String) {
        if (_state.value.isSavingTags) return
        _state.update { it.copy(tagInput = v, tagError = null, tagSaved = false, msg = "") }
    }

    fun beginTagEdit() {
        val item = _state.value.libraryItem ?: return
        if (!_state.value.canSaveTags) return
        _state.update { it.copy(tagInput = item.tags, tagError = null, tagSaved = false, msg = "") }
    }

    fun cancelTagEdit() {
        val item = _state.value.libraryItem ?: return
        if (_state.value.isSavingTags || _state.value.tagSaved) return
        _state.update { it.copy(tagInput = item.tags, tagError = null, tagSaved = false) }
    }

    fun onSearchQueryChange(v: String) {
        searchJob?.cancel()
        searchGeneration++
        _state.update {
            it.copy(
                searchQuery = v,
                searchResults = emptyList(),
                searching = false,
                searched = false,
                searchError = null,
            )
        }
    }

    fun toggleTorrent(hash: String) {
        _state.update {
            val expanded = it.expanded.toMutableSet()
            if (!expanded.add(hash)) expanded.remove(hash)
            it.copy(expanded = expanded)
        }
    }

    fun addToLibrary() {
        val details = _state.value.details ?: return
        if (_state.value.membership != MediaMembership.NOT_IN_LIBRARY) return
        if (!claimMutation { it.copy(adding = true, addError = null, msg = "") }) return
        viewModelScope.launch {
            try {
                val created = container.api.createMedia(
                    CreateMediaRequest(
                        tmdbId = details.id,
                        mediaType = _state.value.tmdbType.ifBlank { details.mediaType },
                        title = details.title,
                        overview = details.overview,
                        poster = details.poster,
                        backdrop = details.backdrop,
                        year = details.year,
                        rating = details.rating,
                    ),
                )
                currentLibraryId = created.id
                pendingLink = null
                _state.update {
                    it.copy(
                        adding = false,
                        addError = null,
                        linkError = null,
                        linkNeedsRefresh = false,
                        libraryItem = created,
                        membership = MediaMembership.IN_LIBRARY,
                        tagInput = created.tags,
                        tagSaved = false,
                        msg = "Added to library",
                    )
                }
                refreshLinkedTorrentStats()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(addError = errorMessage(e, "Could not add this title to your library"))
                }
            } finally {
                _state.update { it.copy(adding = false) }
            }
        }
    }

    fun runSearch() {
        val query = normalizeWhitespace(_state.value.searchQuery)
        if (query.isBlank() || _state.value.searching) return
        searchJob?.cancel()
        val generation = ++searchGeneration
        _state.update {
            it.copy(
                searchQuery = query,
                searching = true,
                searched = true,
                searchError = null,
                searchResults = emptyList(),
            )
        }
        searchJob = viewModelScope.launch {
            try {
                val results = container.api.torznabSearch(query)
                if (!isActive || generation != searchGeneration) return@launch
                _state.update { it.copy(searching = false, searchResults = results.sortedByHealth()) }
            } catch (e: CancellationException) {
                if (generation == searchGeneration) {
                    _state.update {
                        it.copy(searching = false, searchError = "Search was cancelled. Try again.")
                    }
                }
                throw e
            } catch (e: Exception) {
                if (generation == searchGeneration) {
                    _state.update {
                        it.copy(
                            searching = false,
                            searchResults = emptyList(),
                            searchError = errorMessage(e, "Could not search torrents"),
                        )
                    }
                }
            }
        }
    }

    fun linkResult(resultLink: String) {
        startLink(resultLink, clearInput = false)
    }

    fun linkTorrent() {
        startLink(_state.value.linkInput, clearInput = true)
    }

    private fun startLink(link: String, clearInput: Boolean) {
        val normalized = link.trim()
        val current = _state.value
        if (normalized.isBlank() || current.membership == MediaMembership.UNKNOWN || current.linkNeedsRefresh) return
        if (clearInput && (!current.inLibrary || current.libraryItem == null)) return
        val request = PendingLink(normalized, clearInput)
        if (!claimMutation {
            it.copy(isLinking = true, linkError = null, linkNeedsRefresh = false, msg = "")
        }) return
        pendingLink = request
        viewModelScope.launch { performLink(request, alreadyLinked = false) }
    }

    fun retryLink() {
        val request = pendingLink ?: return
        if (_state.value.linkNeedsRefresh) {
            if (_state.value.libraryItem == null) return
            if (!claimMutation(allowLinkRefresh = true) {
                it.copy(isLinking = true, linkError = null, linkNeedsRefresh = false, msg = "")
            }) return
            viewModelScope.launch { performLink(request, alreadyLinked = true) }
        } else {
            startLink(request.link, request.clearInput)
        }
    }

    private suspend fun performLink(request: PendingLink, alreadyLinked: Boolean) {
        var linkCompleted = alreadyLinked
        try {
            var item = _state.value.libraryItem
            if (!alreadyLinked && item == null) {
                val details = _state.value.details ?: error("Details are unavailable")
                item = container.api.createMedia(
                    CreateMediaRequest(
                        tmdbId = details.id,
                        mediaType = _state.value.tmdbType.ifBlank { details.mediaType },
                        title = details.title,
                        overview = details.overview,
                        poster = details.poster,
                        backdrop = details.backdrop,
                        year = details.year,
                        rating = details.rating,
                    ),
                )
                currentLibraryId = item.id
                _state.update {
                    it.copy(
                        libraryItem = item,
                        membership = MediaMembership.IN_LIBRARY,
                        tagInput = item.tags,
                        tagSaved = false,
                        addError = null,
                    )
                }
            }
            if (!alreadyLinked) {
                container.api.linkTorrent(
                    item?.id ?: error("Library item is unavailable"),
                    LinkTorrentRequest(link = request.link),
                )
                linkCompleted = true
            }
            val refreshed = container.api.getMedia(item?.id ?: error("Library item is unavailable"))
            pendingLink = null
            _state.update {
                it.copy(
                    isLinking = false,
                    linkError = null,
                    linkNeedsRefresh = false,
                    libraryItem = refreshed,
                    linkInput = if (request.clearInput) "" else it.linkInput,
                    msg = "Linked",
                )
            }
            refreshLinkedTorrentStats()
        } catch (e: CancellationException) {
            _state.update {
                if (linkCompleted) {
                    it.copy(
                        linkNeedsRefresh = true,
                        linkError = "Torrent linked, but its files could not be refreshed. Try again.",
                    )
                } else {
                    it.copy(linkError = "Link was cancelled. Try again.")
                }
            }
            throw e
        } catch (e: Exception) {
            _state.update {
                if (linkCompleted) {
                    it.copy(
                        linkNeedsRefresh = true,
                        linkError = errorMessage(e, "Torrent linked, but its files could not be refreshed"),
                    )
                } else {
                    it.copy(linkError = errorMessage(e, "Could not link this torrent"))
                }
            }
        } finally {
            _state.update { it.copy(isLinking = false) }
        }
    }

    fun unlink(hash: String) {
        val item = _state.value.libraryItem ?: return
        if (hash.isBlank() || item.linkedTorrents.none { it.hash == hash }) return
        if (!claimMutation {
            it.copy(
                pendingUnlinks = it.pendingUnlinks + hash,
                unlinkErrors = it.unlinkErrors - hash,
                statsLoading = emptySet(),
                msg = "",
            )
        }) return
        viewModelScope.launch {
            try {
                container.api.unlinkTorrent(item.id, hash)
                _state.update {
                    it.copy(
                        pendingUnlinks = it.pendingUnlinks - hash,
                        libraryItem = it.libraryItem?.let { item ->
                            item.copy(linkedTorrents = item.linkedTorrents.filterNot { torrent -> torrent.hash == hash })
                        },
                        expanded = it.expanded - hash,
                        unlinkErrors = it.unlinkErrors - hash,
                        torrentStats = it.torrentStats - hash,
                        statsErrors = it.statsErrors - hash,
                        staleTorrents = it.staleTorrents - hash,
                        msg = "Torrent unlinked",
                    )
                }
                refreshLinkedTorrentStats()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(unlinkErrors = it.unlinkErrors + (hash to errorMessage(e, "Could not unlink this torrent")))
                }
            } finally {
                _state.update { it.copy(pendingUnlinks = it.pendingUnlinks - hash) }
            }
        }
    }

    fun removeFromLibrary() {
        val item = _state.value.libraryItem ?: return
        if (!_state.value.inLibrary) return
        if (!claimMutation {
            it.copy(isRemoving = true, removeError = null, statsLoading = emptySet(), msg = "")
        }) return
        viewModelScope.launch {
            try {
                container.api.deleteMedia(item.id)
                currentLibraryId = null
                pendingLink = null
                _state.update {
                    it.copy(
                        isRemoving = false,
                        removed = true,
                        libraryItem = null,
                        membership = MediaMembership.NOT_IN_LIBRARY,
                        pendingUnlinks = emptySet(),
                        unlinkErrors = emptyMap(),
                        torrentStats = emptyMap(),
                        statsErrors = emptyMap(),
                        staleTorrents = emptySet(),
                        expanded = emptySet(),
                        tagSaved = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(removeError = errorMessage(e, "Could not remove this title."))
                }
            } finally {
                _state.update { it.copy(isRemoving = false) }
            }
        }
    }

    fun saveTags() {
        val item = _state.value.libraryItem ?: return
        if (!_state.value.inLibrary || _state.value.tagSaved) return
        val tags = _state.value.tagInput
        if (!claimMutation {
            it.copy(isSavingTags = true, tagError = null, tagSaved = false, statsLoading = emptySet(), msg = "")
        }) return
        viewModelScope.launch {
            try {
                val updated = container.api.updateMedia(item.id, UpdateMediaRequest(tags = tags))
                _state.update {
                    it.copy(
                        isSavingTags = false,
                        tagError = null,
                        tagSaved = true,
                        libraryItem = updated,
                        tagInput = updated.tags,
                        msg = "Tags saved",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        tagSaved = false,
                        tagError = errorMessage(e, "Could not save tags"),
                    )
                }
            } finally {
                _state.update { it.copy(isSavingTags = false) }
            }
        }
    }

    fun setScreenVisible(visible: Boolean) {
        if (screenVisible == visible) return
        screenVisible = visible
        statsJob?.cancel()
        statsJob = null
        if (visible) {
            statsJob = viewModelScope.launch {
                while (isActive) {
                    refreshLinkedTorrentStats()
                    statsRequestJob?.join()
                    delay(STATS_POLL_INTERVAL_MILLIS)
                }
            }
        } else {
            statsGeneration++
            statsRequestJob?.cancel()
            statsRequestJob = null
            _state.update { it.copy(statsLoading = emptySet()) }
        }
    }

    fun refreshLinkedTorrentStats() {
        if (!screenVisible) return
        val item = _state.value.libraryItem ?: return
        requestStats(item.linkedTorrents.map { it.hash })
    }

    fun retryTorrentStats(hash: String) {
        val item = _state.value.libraryItem ?: return
        if (item.linkedTorrents.none { it.hash == hash }) return
        requestStats(listOf(hash))
    }

    private fun requestStats(hashes: List<String>) {
        val current = _state.value
        if (!current.inLibrary || current.isMutating || current.isLoading || hashes.isEmpty()) return
        val linkedHashes = current.libraryItem?.linkedTorrents?.map { it.hash }.orEmpty()
        val requested = hashes.distinct().filter { it in linkedHashes }
        if (requested.isEmpty()) return
        val mutationVersion = current.mutationVersion
        val generation = ++statsGeneration
        statsRequestJob?.cancel()
        _state.update {
            it.copy(
                statsLoading = it.statsLoading + requested,
                statsErrors = it.statsErrors - requested.toSet(),
            )
        }
        statsRequestJob = viewModelScope.launch {
            for (hash in requested) {
                if (!isActive || generation != statsGeneration) return@launch
                try {
                    val stats = container.api.torrentStats(hash)
                    val latest = _state.value
                    if (
                        !isActive || generation != statsGeneration ||
                        latest.mutationVersion != mutationVersion ||
                        latest.libraryItem?.linkedTorrents?.any { it.hash == hash } != true
                    ) continue
                    _state.update {
                        it.copy(
                            torrentStats = it.torrentStats + (hash to stats),
                            statsLoading = it.statsLoading - hash,
                            statsErrors = it.statsErrors - hash,
                            staleTorrents = it.staleTorrents - hash,
                        )
                    }
                } catch (e: CancellationException) {
                    if (generation == statsGeneration) {
                        _state.update { it.copy(statsLoading = it.statsLoading - requested.toSet()) }
                    }
                    throw e
                } catch (e: Exception) {
                    if (generation == statsGeneration && _state.value.mutationVersion == mutationVersion) {
                        _state.update {
                            it.copy(
                                statsLoading = it.statsLoading - hash,
                                statsErrors = it.statsErrors + (
                                    hash to errorMessage(e, "Could not refresh torrent stats")
                                ),
                                staleTorrents = it.staleTorrents + hash,
                            )
                        }
                    }
                }
            }
        }
    }

    private fun claimMutation(
        allowLinkRefresh: Boolean = false,
        pending: (MediaDetailUiState) -> MediaDetailUiState,
    ): Boolean {
        while (true) {
            val current = _state.value
            if (
                current.isMutating || current.isLoading || current.isCheckingMembership ||
                current.membership == MediaMembership.UNKNOWN ||
                current.linkNeedsRefresh && !allowLinkRefresh
            ) return false
            val next = pending(current).copy(mutationVersion = current.mutationVersion + 1)
            if (_state.compareAndSet(current, next)) {
                statsRequestJob?.cancel()
                return true
            }
        }
    }

    override fun onCleared() {
        setScreenVisible(false)
        super.onCleared()
    }

    private companion object {
        const val STATS_POLL_INTERVAL_MILLIS = 8_000L
    }
}

private fun normalizeWhitespace(value: String): String =
    value.trim().replace(Regex("\\s+"), " ")

/**
 * Orders Torznab results by swarm health instead of indexer grouping, so strong swarms surface
 * first regardless of which indexer reported them. Unknown counts sort last; ties keep the
 * server's ordering.
 */
internal fun List<TorznabResult>.sortedByHealth(): List<TorznabResult> =
    sortedWith(
        compareByDescending<TorznabResult> { it.seeders ?: -1L }
            .thenByDescending { it.peers ?: -1L }
            .thenByDescending { it.size ?: -1L },
    )

private fun errorMessage(error: Exception, fallback: String): String =
    error.message?.takeIf { it.isNotBlank() } ?: fallback
