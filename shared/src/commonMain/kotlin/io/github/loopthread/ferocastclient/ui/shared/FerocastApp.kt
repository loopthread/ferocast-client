package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.api.SessionEvent
import io.github.loopthread.ferocastclient.data.model.MediaSearchResult
import io.github.loopthread.ferocastclient.data.storage.ThemeMode
import io.github.loopthread.ferocastclient.data.storage.ThemeModeStorage
import io.github.loopthread.ferocastclient.navigation.AppDestination
import io.github.loopthread.ferocastclient.navigation.AppNavigator
import io.github.loopthread.ferocastclient.navigation.AppNavigatorSaver
import io.github.loopthread.ferocastclient.platform.PlatformBackHandler
import io.github.loopthread.ferocastclient.platform.applySystemBarAppearance
import io.github.loopthread.ferocastclient.platform.openUrl
import io.github.loopthread.ferocastclient.ui.LocalRailFocused
import io.github.loopthread.ferocastclient.ui.shared.theme.FerocastTheme
import io.github.loopthread.ferocastclient.viewmodel.AdminSettingsViewModel
import io.github.loopthread.ferocastclient.viewmodel.DashboardViewModel
import io.github.loopthread.ferocastclient.viewmodel.LoginViewModel
import io.github.loopthread.ferocastclient.viewmodel.MediaDetailViewModel
import io.github.loopthread.ferocastclient.viewmodel.MediaLibraryViewModel
import io.github.loopthread.ferocastclient.viewmodel.TmdbSearchViewModel
import io.github.loopthread.ferocastclient.viewmodel.TorrentDetailViewModel
import io.github.loopthread.ferocastclient.viewmodel.TorrentsViewModel
import io.github.loopthread.ferocastclient.viewmodel.UpdateViewModel
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

typealias LegacyScreenContent = @Composable (AppDestination, AppNavigator, AppContainer) -> Unit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FerocastApp(
    container: AppContainer,
    config: PlatformUiConfig = PlatformUiConfig(),
    legacyContent: LegacyScreenContent = { destination, _, _ -> UnmigratedScreen(destination) },
) {
    val themeStorage = remember { ThemeModeStorage() }
    var savedThemeMode by remember { mutableStateOf(themeStorage.getMode()) }
    // TV always uses Ferocast Dark: the theme selector is hidden there and the
    // signature palette is tuned for a 10-foot screen in a dim room.
    val themeMode = if (config.isTv) ThemeMode.DEFAULT else savedThemeMode
    val scope = rememberCoroutineScope()

    LaunchedEffect(themeMode.isDark) { applySystemBarAppearance(themeMode.isDark) }

    FerocastTheme(themeMode = themeMode, config = config) {
        ProvideAppImageLoader(container) {
            val loginViewModel = remember(container) { LoginViewModel(container) }
            val loginState by loginViewModel.state.collectAsState()
            // Never carry one account's cached library/search state into another session.
            val dashboardViewModel = remember(container, loginState.user) { DashboardViewModel(container) }
            val mediaLibraryViewModel = remember(container, loginState.user) { MediaLibraryViewModel(container) }
            val tmdbSearchViewModel = remember(container, loginState.user) { TmdbSearchViewModel(container) }
            val torrentsViewModel = remember(container, loginState.user) { TorrentsViewModel(container) }
            val updateViewModel = remember(config) {
                config.releaseRepository?.let { UpdateViewModel(it, config.releaseAssetMatcher) }
            }
            DisposableEffect(loginViewModel) {
                onDispose { loginViewModel.viewModelScope.cancel() }
            }
            DisposableEffect(dashboardViewModel, mediaLibraryViewModel, tmdbSearchViewModel, torrentsViewModel) {
                onDispose {
                    dashboardViewModel.viewModelScope.cancel()
                    mediaLibraryViewModel.viewModelScope.cancel()
                    tmdbSearchViewModel.viewModelScope.cancel()
                    torrentsViewModel.viewModelScope.cancel()
                }
            }
            DisposableEffect(updateViewModel) {
                onDispose { updateViewModel?.viewModelScope?.cancel() }
            }
            val navigator = rememberSaveable(saver = AppNavigatorSaver) { AppNavigator() }
            val railFocused = remember { mutableStateOf(false) }
            val railSelectedFocus = remember { FocusRequester() }

            LaunchedEffect(updateViewModel) {
                updateViewModel?.checkOnLaunch()
            }

            LaunchedEffect(container) {
                container.sessionExpired.collect {
                    container.markSessionExpired()
                    loginViewModel.onSessionExpired()
                    navigator.resetTo()
                    railFocused.value = false
                }
            }

            LaunchedEffect(container, loginViewModel) {
                container.sessionEvents.collect { event ->
                    when (event) {
                        is SessionEvent.SignedIn -> loginViewModel.onAuthenticated(event.user)
                        SessionEvent.SignedOut -> {
                            loginViewModel.onSignedOut()
                            navigator.resetTo()
                            railFocused.value = false
                        }
                        SessionEvent.Expired -> Unit // Handled by sessionExpired above.
                    }
                }
            }

            CompositionLocalProvider(
                LocalPlatformUiConfig provides config,
                LocalRailFocused provides railFocused,
            ) {
                if (updateViewModel != null) {
                    val updateState by updateViewModel.state.collectAsState()
                    UpdateAvailableDialog(
                        state = updateState,
                        onInstall = updateViewModel::install,
                        onDismiss = updateViewModel::dismiss,
                        onOpenReleasePage = config.releasePageUrl?.let { url ->
                            {
                                if (openUrl(url)) updateViewModel.dismiss()
                            }
                        },
                    )
                }
                if (loginState.user == null) {
                    Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
                        LoginScreen(viewModel = loginViewModel, config = config)
                    }
                } else {
                    val topLevels = buildList {
                        add(TopLevelItem(AppDestination.Dashboard, "Home", AppIcons.Home))
                        if (config.showSearchTopLevel) {
                            add(TopLevelItem(AppDestination.TmdbSearch, "Search", AppIcons.Search))
                        }
                        add(TopLevelItem(AppDestination.MediaLibrary, "Media", AppIcons.Movie))
                        add(TopLevelItem(AppDestination.Torrents, "Torrents", AppIcons.Torrents))
                        add(TopLevelItem(AppDestination.Settings, "Settings", AppIcons.Settings))
                    }
                    val topLevelDestinations = topLevels.map { it.destination }
                    val selectedTopLevel = navigator.currentTopLevel(topLevelDestinations) ?: AppDestination.Dashboard
                    val current = navigator.current
                    val isTopLevel = current in topLevelDestinations

                    fun handleBack() {
                        if (!navigator.pop() && config.isTv && current != AppDestination.Dashboard) {
                            navigator.selectTopLevel(AppDestination.Dashboard)
                        }
                    }

                    fun openTmdbSearch() {
                        if (config.showSearchTopLevel) {
                            navigator.selectTopLevel(AppDestination.TmdbSearch)
                        } else {
                            navigator.navigate(AppDestination.TmdbSearch)
                        }
                    }

                    PlatformBackHandler(
                        enabled = navigator.canGoBack || (config.isTv && current != AppDestination.Dashboard),
                        onBack = { handleBack() },
                    )

                    if (current is AppDestination.Player) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .onPreviewKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                                        handleBack()
                                        true
                                    } else {
                                        false
                                    }
                                },
                        ) {
                            if (config.supportsInAppPlayback) {
                                legacyContent(current, navigator, container)
                            } else {
                                UnmigratedScreen(current, onBack = { handleBack() })
                            }
                        }
                    } else {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                                .windowInsetsPadding(WindowInsets.systemBars)
                                .onPreviewKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                                        handleBack()
                                        true
                                    } else {
                                        false
                                    }
                                },
                        ) {
                            val useRail = config.isTv || maxWidth >= 600.dp
                            val screenContent: @Composable () -> Unit = {
                                when (val destination = current) {
                                    AppDestination.Dashboard -> DashboardScreen(
                                        viewModel = dashboardViewModel,
                                        onOpenDetail = { item: MediaSearchResult ->
                                            navigator.navigate(
                                                AppDestination.MediaDetail(
                                                    libraryId = null,
                                                    tmdbId = item.id,
                                                    tmdbType = item.mediaType.ifBlank { "movie" },
                                                ),
                                            )
                                        },
                                        config = config,
                                        showHeader = useRail,
                                    )
                                    AppDestination.MediaLibrary -> MediaLibraryScreen(
                                        viewModel = mediaLibraryViewModel,
                                        onOpenTmdbSearch = ::openTmdbSearch,
                                        onOpenDetail = { item ->
                                            navigator.navigate(
                                                AppDestination.MediaDetail(
                                                    libraryId = item.id,
                                                    tmdbId = item.tmdbId,
                                                    tmdbType = item.mediaType.ifBlank { "movie" },
                                                ),
                                            )
                                        },
                                        config = config,
                                        showHeader = useRail,
                                    )
                                    AppDestination.Settings -> SettingsScreen(
                                        container = container,
                                        themeMode = themeMode,
                                        onThemeModeChange = { mode ->
                                            savedThemeMode = mode
                                            themeStorage.setMode(mode)
                                        },
                                        currentUser = loginState.user,
                                        onLogout = {
                                            scope.launch {
                                                loginViewModel.logout()
                                                navigator.resetTo()
                                                railFocused.value = false
                                            }
                                        },
                                        onChangeServer = { url ->
                                            scope.launch {
                                                loginViewModel.changeServer(url)
                                                navigator.resetTo()
                                                railFocused.value = false
                                            }
                                        },
                                        onOpenAdmin = { navigator.navigate(AppDestination.AdminSettings) },
                                        updateViewModel = updateViewModel,
                                        config = config,
                                        showHeader = useRail,
                                    )

                                    AppDestination.AdminSettings -> {
                                        val username = loginState.user?.username.orEmpty()
                                        val adminViewModel = remember(container, username) {
                                            AdminSettingsViewModel(container, username)
                                        }
                                        DisposableEffect(adminViewModel) {
                                            onDispose { adminViewModel.viewModelScope.cancel() }
                                        }
                                        AdminSettingsScreen(
                                            viewModel = adminViewModel,
                                            onBack = { navigator.pop() },
                                            config = config,
                                            showHeader = useRail,
                                        )
                                    }

                                    AppDestination.Torrents -> TorrentsScreen(
                                        viewModel = torrentsViewModel,
                                        onOpenDetail = { hash -> navigator.navigate(AppDestination.TorrentDetail(hash)) },
                                        config = config,
                                        showHeader = useRail,
                                    )

                                    AppDestination.TmdbSearch -> TmdbSearchScreen(
                                        viewModel = tmdbSearchViewModel,
                                        onBack = ::handleBack,
                                        onOpenDetail = { result, mediaType ->
                                            navigator.navigate(
                                                AppDestination.MediaDetail(
                                                    libraryId = null,
                                                    tmdbId = result.id,
                                                    tmdbType = mediaType.ifBlank { result.mediaType }.ifBlank { "movie" },
                                                ),
                                            )
                                        },
                                        config = config,
                                        showHeader = useRail,
                                    )

                                    is AppDestination.TorrentDetail -> {
                                        val detailViewModel = remember(container, destination.hash) {
                                            TorrentDetailViewModel(container, destination.hash)
                                        }
                                        DisposableEffect(detailViewModel) {
                                            onDispose { detailViewModel.viewModelScope.cancel() }
                                        }
                                        TorrentDetailScreen(
                                            viewModel = detailViewModel,
                                            container = container,
                                            onBack = { navigator.pop() },
                                            onPlay = { _, hash, fileIndex ->
                                                navigator.navigate(AppDestination.Player(hash, fileIndex))
                                            },
                                            config = config,
                                            showHeader = useRail,
                                        )
                                    }

                                    is AppDestination.MediaDetail -> {
                                        val detailViewModel = remember(
                                            container,
                                            destination.libraryId,
                                            destination.tmdbId,
                                            destination.tmdbType,
                                        ) {
                                            MediaDetailViewModel(
                                                container,
                                                destination.libraryId,
                                                destination.tmdbId,
                                                destination.tmdbType,
                                            )
                                        }
                                        DisposableEffect(detailViewModel) {
                                            onDispose { detailViewModel.viewModelScope.cancel() }
                                        }
                                        MediaDetailScreen(
                                            viewModel = detailViewModel,
                                            container = container,
                                            onBack = { navigator.pop() },
                                            onPlay = { _, hash, fileIndex ->
                                                navigator.navigate(AppDestination.Player(hash, fileIndex))
                                            },
                                            onOpenTorrentDetail = { hash ->
                                                navigator.navigate(AppDestination.TorrentDetail(hash))
                                            },
                                            config = config,
                                        )
                                    }

                                }
                            }

                            if (useRail) {
                                Row(modifier = Modifier.fillMaxSize()) {
                                    if (config.isTv) {
                                        TvNavigationRail(
                                            items = topLevels,
                                            selected = selectedTopLevel,
                                            onSelect = { navigator.selectTopLevel(it) },
                                            selectedFocusRequester = railSelectedFocus,
                                            onRailFocusChanged = { railFocused.value = it },
                                            username = loginState.user?.username,
                                        )
                                    } else {
                                        NavigationRail(
                                            modifier = Modifier
                                                .fillMaxHeight()
                                                .width(128.dp),
                                        ) {
                                            topLevels.forEach { item ->
                                                val selected = selectedTopLevel == item.destination
                                                NavigationRailItem(
                                                    selected = selected,
                                                    onClick = { navigator.selectTopLevel(item.destination) },
                                                    icon = { Icon(item.icon, contentDescription = null) },
                                                    label = { Text(item.label) },
                                                    modifier = Modifier
                                                        .then(
                                                            if (selected) {
                                                                Modifier.focusRequester(railSelectedFocus)
                                                            } else {
                                                                Modifier
                                                            },
                                                        )
                                                        .onFocusChanged { railFocused.value = it.isFocused },
                                                )
                                            }
                                            Spacer(Modifier.weight(1f))
                                            loginState.user?.username?.takeIf { it.isNotBlank() }?.let { username ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 16.dp, vertical = 16.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Icon(
                                                        imageVector = AppIcons.Person,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(20.dp),
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                    Text(
                                                        text = username,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxSize()
                                            .then(
                                                if (config.isTv) {
                                                    Modifier.focusProperties {
                                                        left = railSelectedFocus
                                                        start = railSelectedFocus
                                                    }
                                                } else {
                                                    Modifier
                                                },
                                            )

                                    ) {
                                        screenContent()
                                    }
                                }
                            } else {
                                Scaffold(
                                    topBar = {
                                        TopAppBar(
                                            title = { Text(current.title) },
                                            navigationIcon = {
                                                if (!isTopLevel) {
                                                    IconButton(onClick = { handleBack() }) {
                                                        Icon(
                                                            AppIcons.Back,
                                                            contentDescription = "Back",
                                                        )
                                                    }
                                                }
                                            },
                                            actions = {
                                                when (current) {
                                                    AppDestination.Dashboard -> {
                                                        HeaderIconAction(
                                                            AppIcons.Refresh,
                                                            "Refresh",
                                                            onClick = dashboardViewModel::load,
                                                        )
                                                        HeaderIconAction(
                                                            AppIcons.Search,
                                                            "Search media",
                                                            onClick = { openTmdbSearch() },
                                                        )
                                                    }
                                                    AppDestination.MediaLibrary -> {
                                                        HeaderIconAction(
                                                            AppIcons.Search,
                                                            "Search media",
                                                            onClick = { openTmdbSearch() },
                                                        )
                                                        HeaderIconAction(
                                                            AppIcons.Refresh,
                                                            "Refresh",
                                                            onClick = mediaLibraryViewModel::refresh,
                                                        )
                                                    }
                                                    AppDestination.Torrents -> {
                                                        HeaderIconAction(
                                                            AppIcons.Refresh,
                                                            "Refresh",
                                                            onClick = torrentsViewModel::load,
                                                        )
                                                    }
                                                    else -> Unit
                                                }
                                            },
                                        )
                                    },
                                    bottomBar = {
                                        if (isTopLevel) {
                                            NavigationBar {
                                                topLevels.forEach { item ->
                                                    NavigationBarItem(
                                                        selected = selectedTopLevel == item.destination,
                                                        onClick = { navigator.selectTopLevel(item.destination) },
                                                        icon = { Icon(item.icon, contentDescription = item.label) },
                                                        label = { Text(item.label) },
                                                    )
                                                }
                                            }
                                        }
                                    },
                                ) { padding ->
                                    Box(modifier = Modifier.padding(padding)) {
                                        screenContent()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
