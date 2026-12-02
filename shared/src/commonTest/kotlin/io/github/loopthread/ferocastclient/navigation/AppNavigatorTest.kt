package io.github.loopthread.ferocastclient.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class AppNavigatorTest {
    @Test
    fun startsAtDashboard() {
        val navigator = AppNavigator()

        assertEquals(AppDestination.Dashboard, navigator.current)
        assertFalse(navigator.canGoBack)
    }

    @Test
    fun pushesAndPopsTypedDestinations() {
        val navigator = AppNavigator()
        val detail = AppDestination.TorrentDetail("abc123")

        navigator.navigate(detail)

        assertEquals(detail, navigator.current)
        assertTrue(navigator.canGoBack)
        assertTrue(navigator.pop())
        assertEquals(AppDestination.Dashboard, navigator.current)
    }

    @Test
    fun topLevelSelectionResetsTheBackStack() {
        val navigator = AppNavigator()
        navigator.navigate(AppDestination.MediaDetail(null, 42, "movie"))

        navigator.selectTopLevel(AppDestination.MediaLibrary)

        assertEquals(listOf(AppDestination.MediaLibrary), navigator.backStack.toList())
        assertFalse(navigator.canGoBack)
    }

    @Test
    fun currentTopLevelTracksTheOriginOfDetailScreens() {
        val navigator = AppNavigator()
        val topLevels = listOf(AppDestination.Dashboard, AppDestination.MediaLibrary)
        navigator.selectTopLevel(AppDestination.MediaLibrary)
        navigator.navigate(AppDestination.TorrentDetail("abc123"))

        assertEquals(AppDestination.MediaLibrary, navigator.currentTopLevel(topLevels))
    }

    @Test
    fun sharedBrowsingFlowReturnsToItsOriginatingTopLevelDestination() {
        val navigator = AppNavigator()
        val topLevels = listOf(AppDestination.Dashboard, AppDestination.MediaLibrary, AppDestination.Torrents)
        navigator.selectTopLevel(AppDestination.MediaLibrary)
        navigator.navigate(AppDestination.TmdbSearch)
        navigator.navigate(AppDestination.MediaDetail(null, 42, "movie"))
        navigator.navigate(AppDestination.Player("abc123", 7))

        assertEquals(AppDestination.MediaLibrary, navigator.currentTopLevel(topLevels))
        assertTrue(navigator.pop())
        assertEquals(AppDestination.MediaDetail(null, 42, "movie"), navigator.current)
        assertTrue(navigator.pop())
        assertEquals(AppDestination.TmdbSearch, navigator.current)
        assertTrue(navigator.pop())
        assertEquals(AppDestination.MediaLibrary, navigator.current)
        assertFalse(navigator.canGoBack)
    }

    @Test
    fun playerRouteContainsOnlyStableIdentifiers() {
        val route = AppDestination.Player(hash = "abc123", fileIndex = 7)

        assertEquals("abc123", route.hash)
        assertEquals(7, route.fileIndex)
    }

    @Test
    fun backStackCanBeSerializedForStateRestoration() {
        val navigator = AppNavigator()
        navigator.navigate(AppDestination.TorrentDetail("abc123"))
        navigator.navigate(AppDestination.Player("abc123", 7))

        val saved = Json.encodeToString(navigator.backStack.toList())
        val restored = Json.decodeFromString<List<AppDestination>>(saved)

        assertEquals(navigator.backStack.toList(), restored)
    }
}
