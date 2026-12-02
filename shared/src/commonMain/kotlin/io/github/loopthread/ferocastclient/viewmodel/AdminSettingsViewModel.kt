package io.github.loopthread.ferocastclient.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.model.AppSettings
import io.github.loopthread.ferocastclient.data.model.CacheSettings
import io.github.loopthread.ferocastclient.data.model.HttpsSettings
import io.github.loopthread.ferocastclient.data.model.ProxySettings
import io.github.loopthread.ferocastclient.data.model.TMDBConfig
import io.github.loopthread.ferocastclient.data.model.TorznabConfig
import io.github.loopthread.ferocastclient.data.model.UserRequest
import io.github.loopthread.ferocastclient.data.model.UserView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AdminTorznabDraft(
    val id: Long,
    val config: TorznabConfig = TorznabConfig(),
)

data class AdminAppSettingsDraft(
    val allowSignup: Boolean = false,
    val proxyMode: String = "peers",
    val proxyUrl: String = "",
    val httpsEnabled: Boolean = false,
    val httpsPort: String = "8091",
    val httpsCertPath: String = "",
    val httpsKeyPath: String = "",
    val httpsRedirectHttp: Boolean = false,
    val httpsKeepMediaHttp: Boolean = false,
    val cacheUseDisk: Boolean = true,
    val cacheSizeMb: String = "0",
    val torznab: List<AdminTorznabDraft> = emptyList(),
)

data class AdminTmdbDraft(
    val apiKey: String = "",
    val apiUrl: String = "",
    val imageUrl: String = "",
    val cacheHours: String = "168",
)

data class AdminTorznabTestState(
    val pending: Boolean = false,
    val succeeded: Boolean = false,
    val error: String? = null,
)

data class AdminUserDeleteError(
    val username: String,
    val message: String,
)

data class AdminSettingsUiState(
    val currentUsername: String = "",
    val settingsLoading: Boolean = true,
    val settingsLoaded: Boolean = false,
    val settingsError: String? = null,
    val settingsDraft: AdminAppSettingsDraft = AdminAppSettingsDraft(),
    val settingsDirty: Boolean = false,
    val settingsSaving: Boolean = false,
    val settingsSaveError: String? = null,
    val settingsFeedback: String? = null,
    val torznabTests: Map<Long, AdminTorznabTestState> = emptyMap(),
    val tmdbLoading: Boolean = true,
    val tmdbLoaded: Boolean = false,
    val tmdbError: String? = null,
    val tmdbDraft: AdminTmdbDraft = AdminTmdbDraft(),
    val tmdbDirty: Boolean = false,
    val tmdbSaving: Boolean = false,
    val tmdbSaveError: String? = null,
    val tmdbSaveFeedback: String? = null,
    val tmdbClearingCache: Boolean = false,
    val tmdbCacheError: String? = null,
    val tmdbCacheFeedback: String? = null,
    val usersLoading: Boolean = true,
    val usersLoaded: Boolean = false,
    val usersError: String? = null,
    val users: List<UserView> = emptyList(),
    val newUsername: String = "",
    val newPassword: String = "",
    val addUserPending: Boolean = false,
    val addUserError: String? = null,
    val addUserFeedback: String? = null,
    val deleteUserPending: String? = null,
    val deleteUserError: AdminUserDeleteError? = null,
    val deleteUserFeedback: String? = null,
) {
    val usernameTaken: Boolean
        get() = newUsername.trim().let { username ->
            username.isNotEmpty() && users.any { it.username.equals(username, ignoreCase = true) }
        }

    val userMutationPending: Boolean
        get() = addUserPending || deleteUserPending != null

    val canAddUser: Boolean
        get() = usersLoaded && !usersLoading && !userMutationPending &&
            newUsername.isNotBlank() && newPassword.isNotEmpty() && !usernameTaken

    fun canDeleteUser(username: String): Boolean =
        usersLoaded && !usersLoading && !userMutationPending &&
            users.any { it.username.equals(username, ignoreCase = true) } &&
            !username.equals(currentUsername, ignoreCase = true)

    val canSaveSettings: Boolean
        get() = settingsLoaded && !settingsLoading && !settingsSaving &&
            !tmdbSaving && !tmdbClearingCache &&
            torznabTests.values.none { it.pending }

    val tmdbOperationPending: Boolean
        get() = tmdbSaving || tmdbClearingCache

    val canSaveTmdb: Boolean
        get() = tmdbLoaded && !tmdbLoading && !tmdbOperationPending && !settingsSaving

    val canClearTmdbCache: Boolean
        get() = tmdbLoaded && !tmdbLoading && !tmdbOperationPending && !settingsSaving
}

class AdminSettingsViewModel(
    private val container: AppContainer,
    currentUsername: String,
) : ViewModel() {
    private val _state = MutableStateFlow(AdminSettingsUiState(currentUsername = currentUsername.trim()))
    val state: StateFlow<AdminSettingsUiState> = _state.asStateFlow()

    private var settingsLoadJob: Job? = null
    private var tmdbLoadJob: Job? = null
    private var usersLoadJob: Job? = null
    private var nextTorznabId = 1L

    // The settings endpoint also contains TMDB config. Keep its last saved value so
    // saving unrelated app settings cannot publish or discard a separate TMDB draft.
    private var savedTmdbSettings: TMDBConfig? = null

    init {
        loadAppSettings()
        loadTmdbSettings()
        loadUsers()
    }

    fun loadAppSettings() {
        val current = _state.value
        if (settingsLoadJob?.isActive == true || current.settingsSaving) return
        if (current.settingsLoaded && current.settingsDirty) return
        settingsLoadJob = viewModelScope.launch {
            _state.update { it.copy(settingsLoading = true, settingsError = null) }
            try {
                val loaded = container.api.appSettings()
                savedTmdbSettings = savedTmdbSettings ?: loaded.tmdb
                _state.update { state ->
                    state.copy(
                        settingsLoading = false,
                        settingsLoaded = true,
                        settingsError = null,
                        settingsDraft = if (state.settingsDirty) {
                            state.settingsDraft
                        } else {
                            appSettingsDraft(loaded, state.settingsDraft.torznab)
                        },
                        tmdbDraft = if (!state.tmdbLoaded && !state.tmdbDirty) {
                            AdminTmdbDraft(
                                apiKey = loaded.tmdb.apiKey,
                                apiUrl = loaded.tmdb.apiUrl,
                                imageUrl = loaded.tmdb.imageUrl,
                                cacheHours = loaded.tmdb.cacheHours.toString(),
                            )
                        } else {
                            state.tmdbDraft
                        },
                    )
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(settingsLoading = false) }
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        settingsLoading = false,
                        settingsError = e.message ?: "Could not load server settings",
                    )
                }
            }
        }
    }

    fun updateAppSettings(transform: (AdminAppSettingsDraft) -> AdminAppSettingsDraft) {
        val current = _state.value
        if (!current.settingsLoaded || current.settingsSaving) return
        _state.update { state ->
            val draft = transform(state.settingsDraft)
            if (draft == state.settingsDraft) {
                state
            } else {
                state.copy(
                    settingsDraft = draft,
                    settingsDirty = true,
                    settingsSaveError = null,
                    settingsFeedback = null,
                )
            }
        }
    }

    fun updateTorznab(id: Long, transform: (TorznabConfig) -> TorznabConfig) {
        val current = _state.value
        if (!current.settingsLoaded || current.settingsSaving || current.torznabTests[id]?.pending == true) return
        _state.update { state ->
            val draft = state.settingsDraft.copy(
                torznab = state.settingsDraft.torznab.map { indexer ->
                    if (indexer.id == id) indexer.copy(config = transform(indexer.config)) else indexer
                },
            )
            state.copy(
                settingsDraft = draft,
                settingsDirty = draft != state.settingsDraft || state.settingsDirty,
                settingsSaveError = null,
                settingsFeedback = null,
                torznabTests = state.torznabTests - id,
            )
        }
    }

    fun addTorznab() {
        val current = _state.value
        if (!current.settingsLoaded || current.settingsSaving) return
        val id = nextTorznabId++
        updateAppSettings { it.copy(torznab = it.torznab + AdminTorznabDraft(id)) }
    }

    fun removeTorznab(id: Long) {
        val current = _state.value
        if (!current.settingsLoaded || current.settingsSaving || current.torznabTests[id]?.pending == true) return
        _state.update { state ->
            val draft = state.settingsDraft.copy(torznab = state.settingsDraft.torznab.filterNot { it.id == id })
            state.copy(
                settingsDraft = draft,
                settingsDirty = true,
                settingsSaveError = null,
                settingsFeedback = null,
                torznabTests = state.torznabTests - id,
            )
        }
    }

    fun testTorznab(id: Long) {
        val current = _state.value
        if (!current.settingsLoaded || current.settingsSaving || current.torznabTests[id]?.pending == true) return
        val config = current.settingsDraft.torznab.firstOrNull { it.id == id }?.config ?: return
        if (config.host.isBlank()) {
            _state.update {
                it.copy(
                    torznabTests = it.torznabTests + (
                        id to AdminTorznabTestState(error = "Enter an indexer URL before testing")
                    ),
                )
            }
            return
        }
        _state.update {
            it.copy(torznabTests = it.torznabTests + (id to AdminTorznabTestState(pending = true)))
        }
        viewModelScope.launch {
            try {
                container.api.testTorznab(config)
                _state.update {
                    it.copy(
                        torznabTests = it.torznabTests + (
                            id to AdminTorznabTestState(succeeded = true)
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        torznabTests = it.torznabTests + (
                            id to AdminTorznabTestState(
                                error = "Test failed: ${e.message ?: "Could not reach the indexer"}",
                            )
                        ),
                    )
                }
            }
        }
    }

    fun saveAppSettings() {
        val current = _state.value
        if (!current.canSaveSettings) return
        val draft = current.settingsDraft
        val httpsPort = draft.httpsPort.trim().toIntOrNull()
        if (httpsPort == null || httpsPort !in 0..65_535) {
            _state.update { it.copy(settingsSaveError = "HTTPS port must be a whole number from 0 to 65535") }
            return
        }
        val cacheSizeMb = draft.cacheSizeMb.trim().toLongOrNull()
        if (cacheSizeMb == null || cacheSizeMb < 0) {
            _state.update { it.copy(settingsSaveError = "Cache size must be zero or a positive whole number") }
            return
        }
        val incompleteIndexer = draft.torznab.indexOfFirst { it.config.host.isBlank() }
        if (incompleteIndexer >= 0) {
            _state.update {
                it.copy(settingsSaveError = "Indexer ${incompleteIndexer + 1} needs a URL, or remove it")
            }
            return
        }
        val request = draft.toAppSettings(savedTmdbSettings ?: TMDBConfig())
        _state.update {
            it.copy(settingsSaving = true, settingsSaveError = null, settingsFeedback = null)
        }
        viewModelScope.launch {
            try {
                val saved = container.api.updateAppSettings(request)
                savedTmdbSettings = saved.tmdb
                _state.update { state ->
                    state.copy(
                        settingsSaving = false,
                        settingsDraft = appSettingsDraft(saved, state.settingsDraft.torznab),
                        settingsDirty = false,
                        settingsSaveError = null,
                        settingsFeedback = "Server settings saved",
                        torznabTests = emptyMap(),
                        tmdbDraft = if (!state.tmdbLoaded && !state.tmdbDirty) {
                            AdminTmdbDraft(
                                apiKey = saved.tmdb.apiKey,
                                apiUrl = saved.tmdb.apiUrl,
                                imageUrl = saved.tmdb.imageUrl,
                                cacheHours = saved.tmdb.cacheHours.toString(),
                            )
                        } else {
                            state.tmdbDraft
                        },
                    )
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(settingsSaving = false) }
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        settingsSaving = false,
                        settingsSaveError = "Could not save server settings: ${e.message ?: "Unknown error"}",
                    )
                }
            }
        }
    }

    fun loadTmdbSettings() {
        val current = _state.value
        if (tmdbLoadJob?.isActive == true || current.tmdbOperationPending || current.settingsSaving) return
        if (current.tmdbLoaded && current.tmdbDirty) return
        tmdbLoadJob = viewModelScope.launch {
            _state.update { it.copy(tmdbLoading = true, tmdbError = null) }
            try {
                val loaded = container.api.tmdbSettings()
                savedTmdbSettings = loaded
                _state.update { state ->
                    state.copy(
                        tmdbLoading = false,
                        tmdbLoaded = true,
                        tmdbError = null,
                        tmdbDraft = if (state.tmdbDirty) state.tmdbDraft else loaded.toDraft(),
                    )
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(tmdbLoading = false) }
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(tmdbLoading = false, tmdbError = e.message ?: "Could not load TMDB settings")
                }
            }
        }
    }

    fun updateTmdb(transform: (AdminTmdbDraft) -> AdminTmdbDraft) {
        val current = _state.value
        if (!current.tmdbLoaded || current.tmdbOperationPending || current.settingsSaving) return
        _state.update { state ->
            val draft = transform(state.tmdbDraft)
            if (draft == state.tmdbDraft) {
                state
            } else {
                state.copy(
                    tmdbDraft = draft,
                    tmdbDirty = true,
                    tmdbSaveError = null,
                    tmdbSaveFeedback = null,
                )
            }
        }
    }

    fun saveTmdbSettings() {
        val current = _state.value
        if (!current.canSaveTmdb) return
        val cacheHours = current.tmdbDraft.cacheHours.trim().toLongOrNull()
        if (cacheHours == null || cacheHours < 0) {
            _state.update { it.copy(tmdbSaveError = "Cache hours must be zero or a positive whole number") }
            return
        }
        val request = current.tmdbDraft.toConfig(cacheHours)
        _state.update {
            it.copy(tmdbSaving = true, tmdbSaveError = null, tmdbSaveFeedback = null, tmdbCacheError = null)
        }
        viewModelScope.launch {
            try {
                val saved = container.api.updateTmdbSettings(request)
                savedTmdbSettings = saved
                _state.update {
                    it.copy(
                        tmdbSaving = false,
                        tmdbDraft = saved.toDraft(),
                        tmdbDirty = false,
                        tmdbSaveError = null,
                        tmdbSaveFeedback = "TMDB settings saved",
                    )
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(tmdbSaving = false) }
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        tmdbSaving = false,
                        tmdbSaveError = "Could not save TMDB settings: ${e.message ?: "Unknown error"}",
                    )
                }
            }
        }
    }

    fun clearTmdbCache() {
        val current = _state.value
        if (!current.canClearTmdbCache) return
        _state.update {
            it.copy(
                tmdbClearingCache = true,
                tmdbCacheError = null,
                tmdbCacheFeedback = null,
                tmdbSaveError = null,
            )
        }
        viewModelScope.launch {
            try {
                container.api.clearTmdbCache()
                _state.update {
                    it.copy(tmdbClearingCache = false, tmdbCacheFeedback = "TMDB cache cleared")
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(tmdbClearingCache = false) }
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        tmdbClearingCache = false,
                        tmdbCacheError = "Could not clear TMDB cache: ${e.message ?: "Unknown error"}",
                    )
                }
            }
        }
    }

    fun loadUsers() {
        val current = _state.value
        if (usersLoadJob?.isActive == true || current.userMutationPending) return
        usersLoadJob = viewModelScope.launch {
            _state.update { it.copy(usersLoading = true, usersError = null) }
            try {
                val users = container.api.listUsers()
                _state.update { it.copy(usersLoading = false, usersLoaded = true, usersError = null, users = users) }
            } catch (e: CancellationException) {
                _state.update { it.copy(usersLoading = false) }
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(usersLoading = false, usersError = e.message ?: "Could not load users")
                }
            }
        }
    }

    fun onNewUsernameChange(value: String) {
        if (_state.value.addUserPending) return
        _state.update {
            it.copy(newUsername = value, addUserError = null, addUserFeedback = null)
        }
    }

    fun onNewPasswordChange(value: String) {
        if (_state.value.addUserPending) return
        _state.update {
            it.copy(newPassword = value, addUserError = null, addUserFeedback = null)
        }
    }

    fun addUser() {
        val current = _state.value
        if (!current.usersLoaded || current.usersLoading || current.userMutationPending) return
        val username = current.newUsername.trim()
        val password = current.newPassword
        if (username.isEmpty()) {
            _state.update { it.copy(addUserError = "Enter a username") }
            return
        }
        if (password.isEmpty()) {
            _state.update { it.copy(addUserError = "Enter a password") }
            return
        }
        if (current.usernameTaken) {
            _state.update { it.copy(addUserError = "That username already exists") }
            return
        }
        _state.update {
            it.copy(addUserPending = true, addUserError = null, addUserFeedback = null, deleteUserError = null)
        }
        viewModelScope.launch {
            try {
                val created = container.api.addUser(UserRequest(username, password))
                _state.update { state ->
                    state.copy(
                        addUserPending = false,
                        users = state.users.filterNot { it.username.equals(created.username, ignoreCase = true) } + created,
                        newUsername = "",
                        newPassword = "",
                        addUserError = null,
                        addUserFeedback = "User ${created.username} added",
                    )
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(addUserPending = false) }
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        addUserPending = false,
                        addUserError = "Could not add user: ${e.message ?: "Unknown error"}",
                    )
                }
            }
        }
    }

    fun canDeleteUser(username: String): Boolean = _state.value.canDeleteUser(username)

    fun requestUserDelete(username: String): Boolean {
        val current = _state.value
        if (username.equals(current.currentUsername, ignoreCase = true)) {
            _state.update {
                it.copy(
                    deleteUserError = AdminUserDeleteError(
                        username = username,
                        message = "You cannot delete the account you are signed in as",
                    ),
                )
            }
            return false
        }
        if (!current.canDeleteUser(username)) return false
        return true
    }

    fun deleteUser(username: String) {
        if (!requestUserDelete(username)) return
        _state.update {
            it.copy(
                deleteUserPending = username,
                deleteUserError = null,
                deleteUserFeedback = null,
                addUserError = null,
            )
        }
        viewModelScope.launch {
            try {
                container.api.deleteUser(username)
                _state.update { state ->
                    state.copy(
                        deleteUserPending = null,
                        users = state.users.filterNot { it.username.equals(username, ignoreCase = true) },
                        deleteUserError = null,
                        deleteUserFeedback = "User $username deleted",
                    )
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(deleteUserPending = null) }
                throw e
            } catch (e: Exception) {
                _state.update { state ->
                    state.copy(
                        deleteUserPending = null,
                        deleteUserError = AdminUserDeleteError(
                            username = username,
                            message = "Could not delete user: ${e.message ?: "Unknown error"}",
                        ),
                    )
                }
            }
        }
    }

    private fun appSettingsDraft(
        settings: AppSettings,
        previous: List<AdminTorznabDraft> = emptyList(),
    ): AdminAppSettingsDraft = AdminAppSettingsDraft(
        allowSignup = settings.allowSignup,
        proxyMode = settings.proxy.mode,
        proxyUrl = settings.proxy.url,
        httpsEnabled = settings.https.enabled,
        httpsPort = settings.https.port.toString(),
        httpsCertPath = settings.https.certPath,
        httpsKeyPath = settings.https.keyPath,
        httpsRedirectHttp = settings.https.redirectHttp,
        httpsKeepMediaHttp = settings.https.keepMediaHttp,
        cacheUseDisk = settings.cache.useDisk,
        cacheSizeMb = settings.cache.sizeMb.toString(),
        torznab = settings.torznabUrls.mapIndexed { index, config ->
            AdminTorznabDraft(id = previous.getOrNull(index)?.id ?: nextTorznabId++, config = config)
        },
    )

    private fun AdminAppSettingsDraft.toAppSettings(tmdb: TMDBConfig): AppSettings = AppSettings(
        allowSignup = allowSignup,
        proxy = ProxySettings(url = proxyUrl.trim(), mode = proxyMode.trim()),
        https = HttpsSettings(
            enabled = httpsEnabled,
            port = httpsPort.trim().toInt(),
            certPath = httpsCertPath.trim(),
            keyPath = httpsKeyPath.trim(),
            redirectHttp = httpsRedirectHttp,
            keepMediaHttp = httpsKeepMediaHttp,
        ),
        cache = CacheSettings(useDisk = cacheUseDisk, sizeMb = cacheSizeMb.trim().toLong()),
        torznabUrls = torznab.map { indexer ->
            indexer.config.copy(
                host = indexer.config.host.trim(),
                key = indexer.config.key.trim(),
                name = indexer.config.name.trim(),
                categories = indexer.config.categories.trim(),
                catType = indexer.config.catType.trim(),
            )
        },
        tmdb = tmdb,
    )

    private fun TMDBConfig.toDraft(): AdminTmdbDraft = AdminTmdbDraft(
        apiKey = apiKey,
        apiUrl = apiUrl,
        imageUrl = imageUrl,
        cacheHours = cacheHours.toString(),
    )

    private fun AdminTmdbDraft.toConfig(cacheHours: Long): TMDBConfig = TMDBConfig(
        apiKey = apiKey.trim(),
        apiUrl = apiUrl.trim(),
        imageUrl = imageUrl.trim(),
        cacheHours = cacheHours,
    )
}
