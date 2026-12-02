package io.github.loopthread.ferocastclient.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.api.FerocastApi
import io.github.loopthread.ferocastclient.data.model.AddTorrentRequest
import io.github.loopthread.ferocastclient.data.model.FileInfo
import io.github.loopthread.ferocastclient.data.model.TorrentInfo
import io.github.loopthread.ferocastclient.data.model.UpdateTorrentRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class TorrentMutationOperation {
    AddLink,
    Upload,
    Update,
    Delete,
}

data class TorrentMutationUiState(
    val pendingOperation: TorrentMutationOperation? = null,
    val errorOperation: TorrentMutationOperation? = null,
    val error: String? = null,
    val canRetry: Boolean = false,
) {
    val isPending: Boolean get() = pendingOperation != null
}

data class TorrentMetadataInput(
    val title: String = "",
    val category: String = "",
    val poster: String = "",
    val data: String = "",
)

data class TorrentUploadRequest(
    val fileName: String,
    val fileBytes: ByteArray,
    val metadata: TorrentMetadataInput = TorrentMetadataInput(),
)

data class TorrentFilesUiState(
    val isLoading: Boolean = false,
    val loaded: Boolean = false,
    val files: List<FileInfo> = emptyList(),
    val error: String? = null,
)

data class TorrentsUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val torrents: List<TorrentInfo> = emptyList(),
    val filesByHash: Map<String, TorrentFilesUiState> = emptyMap(),
    val mutation: TorrentMutationUiState = TorrentMutationUiState(),
)

/** Serializes mutations and retains one failed operation for an explicit retry. */
internal class TorrentMutationRunner(
    private val scope: CoroutineScope,
    private val onState: (TorrentMutationUiState) -> Unit,
) {
    private var job: Job? = null
    private var retryAction: (() -> Unit)? = null

    fun run(operation: TorrentMutationOperation, block: suspend () -> Unit) {
        if (job?.isActive == true) return
        retryAction = null
        onState(TorrentMutationUiState(pendingOperation = operation))
        job = scope.launch {
            try {
                block()
                onState(TorrentMutationUiState())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                retryAction = { run(operation, block) }
                onState(
                    TorrentMutationUiState(
                        errorOperation = operation,
                        error = e.message ?: "The torrent operation failed",
                        canRetry = true,
                    ),
                )
            }
        }
    }

    fun fail(operation: TorrentMutationOperation, message: String) {
        if (job?.isActive == true) return
        retryAction = null
        onState(TorrentMutationUiState(errorOperation = operation, error = message))
    }

    fun retry() {
        retryAction?.invoke()
    }
}

class TorrentsViewModel(private val container: AppContainer) : ViewModel() {
    private val api: FerocastApi get() = container.api
    private val _state = MutableStateFlow(TorrentsUiState())
    val state: StateFlow<TorrentsUiState> = _state.asStateFlow()
    private var loadJob: Job? = null
    private val fileJobs = mutableMapOf<String, Job>()
    private val mutationRunner = TorrentMutationRunner(viewModelScope) { mutation ->
        _state.update { it.copy(mutation = mutation) }
    }

    fun load() {
        // Periodic refresh must not cancel a slow request or race a metadata mutation.
        if (loadJob?.isActive == true || _state.value.mutation.isPending) return
        loadJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val list = api.listTorrents()
                _state.update { it.copy(isLoading = false, torrents = list) }
            } catch (e: CancellationException) {
                _state.update { it.copy(isLoading = false) }
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(isLoading = false, error = e.message ?: "Could not load torrents")
                }
            }
        }
    }

    fun addTorrent(link: String, metadata: TorrentMetadataInput = TorrentMetadataInput()) {
        val trimmedLink = link.trim()
        if (trimmedLink.isEmpty()) {
            mutationRunner.fail(TorrentMutationOperation.AddLink, "Enter a magnet link or torrent URL")
            return
        }
        mutationRunner.run(TorrentMutationOperation.AddLink) {
            stopListLoad()
            val added = api.addTorrent(
                AddTorrentRequest(
                    link = trimmedLink,
                    title = metadata.title.toOptional(),
                    category = metadata.category.toOptional(),
                    poster = metadata.poster.toOptional(),
                    data = metadata.data.toOptional(),
                ),
            )
            upsertTorrent(added)
        }
    }

    fun uploadTorrent(request: TorrentUploadRequest) {
        val fileName = request.fileName.trim()
        if (!fileName.endsWith(".torrent", ignoreCase = true)) {
            mutationRunner.fail(TorrentMutationOperation.Upload, "Choose a .torrent file")
            return
        }
        if (request.fileBytes.isEmpty()) {
            mutationRunner.fail(TorrentMutationOperation.Upload, "The selected .torrent file is empty")
            return
        }
        mutationRunner.run(TorrentMutationOperation.Upload) {
            stopListLoad()
            val uploaded = api.uploadTorrent(
                fileName = fileName,
                fileBytes = request.fileBytes,
                title = request.metadata.title.toOptional(),
                category = request.metadata.category.toOptional(),
                poster = request.metadata.poster.toOptional(),
                data = request.metadata.data.toOptional(),
            )
            upsertTorrent(uploaded)
        }
    }

    fun updateTorrent(hash: String, metadata: TorrentMetadataInput) {
        if (hash.isBlank()) {
            mutationRunner.fail(TorrentMutationOperation.Update, "No torrent was selected")
            return
        }
        mutationRunner.run(TorrentMutationOperation.Update) {
            stopListLoad()
            val updated = api.updateTorrent(hash, metadata.toUpdateRequest())
            upsertTorrent(updated)
        }
    }

    fun deleteTorrent(hash: String) {
        if (hash.isBlank()) {
            mutationRunner.fail(TorrentMutationOperation.Delete, "No torrent was selected")
            return
        }
        mutationRunner.run(TorrentMutationOperation.Delete) {
            stopListLoad()
            api.deleteTorrent(hash)
            fileJobs.remove(hash)?.cancel()
            _state.update { state ->
                state.copy(
                    torrents = state.torrents.filterNot { it.hash == hash },
                    filesByHash = state.filesByHash - hash,
                )
            }
        }
    }

    fun retryMutation() = mutationRunner.retry()

    /** Loads the file list only when a list response did not include one. */
    fun loadFiles(hash: String) {
        if (hash.isBlank() || fileJobs[hash]?.isActive == true) return
        fileJobs[hash] = viewModelScope.launch {
            updateFiles(hash) { it.copy(isLoading = true, error = null) }
            try {
                val files = api.torrentFiles(hash)
                updateFiles(hash) {
                    it.copy(isLoading = false, loaded = true, files = files, error = null)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateFiles(hash) {
                    it.copy(
                        isLoading = false,
                        error = e.message ?: "Could not load torrent files",
                    )
                }
            } finally {
                fileJobs.remove(hash)
            }
        }
    }

    private fun stopListLoad() {
        loadJob?.cancel()
        _state.update { it.copy(isLoading = false) }
    }

    private fun upsertTorrent(torrent: TorrentInfo) {
        _state.update { state ->
            val existing = state.torrents.firstOrNull { it.hash == torrent.hash }
            val merged = if (torrent.files.isEmpty() && existing != null) {
                torrent.copy(files = existing.files)
            } else {
                torrent
            }
            val torrents = if (existing != null) {
                state.torrents.map { if (it.hash == torrent.hash) merged else it }
            } else {
                listOf(merged) + state.torrents
            }
            state.copy(torrents = torrents)
        }
    }

    private fun updateFiles(hash: String, transform: (TorrentFilesUiState) -> TorrentFilesUiState) {
        _state.update { state ->
            val current = state.filesByHash[hash] ?: TorrentFilesUiState()
            state.copy(filesByHash = state.filesByHash + (hash to transform(current)))
        }
    }
}

internal fun TorrentMetadataInput.toUpdateRequest(): UpdateTorrentRequest = UpdateTorrentRequest(
    title = title.toOptional(),
    category = category.toOptional(),
    poster = poster.toOptional(),
    data = data.toOptional(),
)

private fun String.toOptional(): String? = trim().takeIf { it.isNotEmpty() }
