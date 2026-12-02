package io.github.loopthread.ferocastclient.navigation

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.snapshots.SnapshotStateList
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Typed destinations shared by every client. Playback routes deliberately contain no token-bearing URL. */
@Serializable
sealed interface AppDestination {
    val title: String

    @Serializable
    data object Dashboard : AppDestination {
        override val title = "Home"
    }

    @Serializable
    data object MediaLibrary : AppDestination {
        override val title = "Media Library"
    }

    @Serializable
    data object Torrents : AppDestination {
        override val title = "Torrents"
    }

    @Serializable
    data object Settings : AppDestination {
        override val title = "Settings"
    }

    @Serializable
    data object TmdbSearch : AppDestination {
        override val title = "TMDB Search"
    }

    @Serializable
    data object AdminSettings : AppDestination {
        override val title = "Admin Settings"
    }

    @Serializable
    data class TorrentDetail(val hash: String) : AppDestination {
        override val title = "Torrent"
    }

    @Serializable
    data class MediaDetail(
        val libraryId: String?,
        val tmdbId: Long,
        val tmdbType: String,
    ) : AppDestination {
        override val title = "Details"
    }

    @Serializable
    data class Player(val hash: String, val fileIndex: Int) : AppDestination {
        override val title = "Player"
    }
}

/** Small app-owned back stack that can be used until a full navigation library is adopted. */
class AppNavigator(initialDestination: AppDestination = AppDestination.Dashboard) {
    val backStack: SnapshotStateList<AppDestination> = mutableStateListOf(initialDestination)

    val current: AppDestination
        get() = backStack.last()

    val canGoBack: Boolean
        get() = backStack.size > 1

    fun navigate(destination: AppDestination) {
        if (current != destination) {
            backStack.add(destination)
        }
    }

    fun pop(): Boolean {
        if (!canGoBack) return false
        backStack.removeAt(backStack.lastIndex)
        return true
    }

    fun selectTopLevel(destination: AppDestination) {
        backStack.clear()
        backStack.add(destination)
    }

    fun resetTo(destination: AppDestination = AppDestination.Dashboard) {
        backStack.clear()
        backStack.add(destination)
    }

    fun currentTopLevel(topLevels: List<AppDestination>): AppDestination? =
        backStack.lastOrNull { it in topLevels }
}

val AppNavigatorSaver = Saver<AppNavigator, String>(
    save = { navigator ->
        Json.encodeToString(navigator.backStack.toList())
    },
    restore = { saved ->
        val destinations = Json.decodeFromString<List<AppDestination>>(saved)
        AppNavigator().apply {
            backStack.clear()
            backStack.addAll(destinations)
        }
    },
)
