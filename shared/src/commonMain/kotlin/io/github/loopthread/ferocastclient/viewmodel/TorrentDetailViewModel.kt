package io.github.loopthread.ferocastclient.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.model.FileInfo
import io.github.loopthread.ferocastclient.data.model.TorrentInfo
import io.github.loopthread.ferocastclient.data.model.TorrentStats
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

data class TorrentDetailUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val torrent: TorrentInfo? = null,
    val files: List<FileInfo> = emptyList(),
    val filesLoading: Boolean = false,
    val filesError: String? = null,
    val stats: TorrentStats? = null,
    val statsLoading: Boolean = false,
    val statsError: String? = null,
    val statsIsStale: Boolean = false,
    val mutation: TorrentMutationUiState = TorrentMutationUiState(),
    val deleted: Boolean = false,
)

class TorrentDetailViewModel(
    private val container: AppContainer,
    val hash: String,
) : ViewModel() {
    private val _state = MutableStateFlow(TorrentDetailUiState())
    val state: StateFlow<TorrentDetailUiState> = _state.asStateFlow()
    private var loadJob: Job? = null
    private var filesJob: Job? = null
    private val statsMutex = Mutex()
    private val mutationRunner = TorrentMutationRunner(viewModelScope) { mutation ->
        _state.update { it.copy(mutation = mutation) }
    }

    init {
        load()
    }

    suspend fun refreshStats() {
        // A manual retry and the visibility poll must not issue overlapping stats requests.
        if (!statsMutex.tryLock()) return
        try {
            _state.update { it.copy(statsLoading = true) }
            val stats = container.api.torrentStats(hash)
            _state.update {
                it.copy(
                    stats = stats,
                    statsLoading = false,
                    statsError = stats.error?.takeIf { message -> message.isNotBlank() },
                    statsIsStale = false,
                )
            }
        } catch (e: CancellationException) {
            _state.update { it.copy(statsLoading = false) }
            throw e
        } catch (e: Exception) {
            // Keep the last known values, but make the stale/error state visible and retryable.
            _state.update {
                it.copy(
                    statsLoading = false,
                    statsError = e.message ?: "Could not refresh torrent stats",
                    statsIsStale = it.stats != null,
                )
            }
        } finally {
            statsMutex.unlock()
        }
    }

    fun updateTorrent(metadata: TorrentMetadataInput) {
        if (hash.isBlank()) {
            mutationRunner.fail(TorrentMutationOperation.Update, "No torrent was selected")
            return
        }
        mutationRunner.run(TorrentMutationOperation.Update) {
            val updated = container.api.updateTorrent(hash, metadata.toUpdateRequest())
            _state.update { it.copy(torrent = updated, error = null) }
        }
    }

    fun deleteTorrent() {
        if (hash.isBlank()) {
            mutationRunner.fail(TorrentMutationOperation.Delete, "No torrent was selected")
            return
        }
        loadJob?.cancel()
        filesJob?.cancel()
        _state.update { it.copy(isLoading = false, filesLoading = false) }
        mutationRunner.run(TorrentMutationOperation.Delete) {
            container.api.deleteTorrent(hash)
            _state.update {
                it.copy(
                    torrent = null,
                    files = emptyList(),
                    filesError = null,
                    error = null,
                    deleted = true,
                )
            }
        }
    }

    fun retryMutation() = mutationRunner.retry()

    fun load() {
        if (_state.value.mutation.isPending) return
        loadJob?.cancel()
        filesJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null, filesError = null, deleted = false) }
            try {
                val torrent = container.api.getTorrent(hash)
                _state.update { it.copy(torrent = torrent, error = null) }
                _state.update { it.copy(filesLoading = true) }
                try {
                    val files = container.api.torrentFiles(hash)
                    _state.update { it.copy(files = files, filesError = null) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _state.update {
                        it.copy(filesError = e.message ?: "Could not load torrent files")
                    }
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(isLoading = false, filesLoading = false) }
                throw e
            } catch (e: Exception) {
                // In particular, do not leave a Files section behind after initial metadata fails.
                _state.update {
                    it.copy(error = e.message ?: "Could not load this torrent", filesError = null)
                }
            } finally {
                _state.update { it.copy(isLoading = false, filesLoading = false) }
            }
        }
    }

    fun loadFiles() {
        if (filesJob?.isActive == true || loadJob?.isActive == true) return
        filesJob = viewModelScope.launch {
            _state.update { it.copy(filesLoading = true, filesError = null) }
            try {
                val files = container.api.torrentFiles(hash)
                _state.update { it.copy(files = files, filesError = null) }
            } catch (e: CancellationException) {
                _state.update { it.copy(filesLoading = false) }
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(filesError = e.message ?: "Could not load torrent files")
                }
            } finally {
                _state.update { it.copy(filesLoading = false) }
            }
        }
    }
}
