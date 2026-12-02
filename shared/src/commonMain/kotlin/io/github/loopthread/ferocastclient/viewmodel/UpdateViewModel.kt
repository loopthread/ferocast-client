package io.github.loopthread.ferocastclient.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.loopthread.ferocastclient.data.updater.ReleaseApi
import io.github.loopthread.ferocastclient.data.updater.ReleaseVersion
import io.github.loopthread.ferocastclient.data.updater.UpdateCheckResult
import io.github.loopthread.ferocastclient.data.updater.UpdateChecker
import io.github.loopthread.ferocastclient.data.updater.UpdateInfo
import io.github.loopthread.ferocastclient.data.updater.currentAppVersion
import io.github.loopthread.ferocastclient.data.updater.installUpdate
import io.github.loopthread.ferocastclient.data.updater.parseReleaseVersion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class Available(val update: UpdateInfo) : UpdateUiState
    data object UpToDate : UpdateUiState
    data object Downloading : UpdateUiState
    data object Installing : UpdateUiState
    data class Error(val message: String) : UpdateUiState
}

class UpdateViewModel(
    private val repository: String,
    private val assetMatcher: ((String) -> Boolean)? = null,
    private val checker: UpdateChecker = UpdateChecker(ReleaseApi(), repository = repository),
) : ViewModel() {
    private val _state = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    private var launchChecked = false

    /** Quiet first check at app start; ignores subsequent calls in the same session. */
    fun checkOnLaunch() {
        if (launchChecked) return
        launchChecked = true
        check()
    }

    fun check() {
        val current = _state.value
        if (current is UpdateUiState.Checking || current is UpdateUiState.Downloading) return
        viewModelScope.launch {
            _state.value = UpdateUiState.Checking
            val result = checker.check(parseReleaseVersion(currentAppVersion()) ?: ReleaseVersion.MIN)
            _state.value = when (result) {
                is UpdateCheckResult.Available -> UpdateUiState.Available(result.update)
                UpdateCheckResult.UpToDate -> UpdateUiState.UpToDate
                is UpdateCheckResult.Failed -> UpdateUiState.Error(result.message)
            }
        }
    }

    fun install() {
        val update = (_state.value as? UpdateUiState.Available)?.update ?: return
        viewModelScope.launch {
            _state.value = UpdateUiState.Downloading
            try {
                installUpdate(update, assetMatcher)
                _state.value = UpdateUiState.Installing
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = UpdateUiState.Error(e.message ?: "Could not download the update")
            }
        }
    }

    /** Clears a shown available update so the launch prompt doesn't linger. */
    fun dismiss() {
        if (_state.value is UpdateUiState.Available) _state.value = UpdateUiState.Idle
    }

    fun clearError() {
        if (_state.value is UpdateUiState.Error) _state.value = UpdateUiState.Idle
    }
}
