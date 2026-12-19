package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorNode
import androidx.compose.ui.graphics.vector.VectorPath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AppIconsTest {
    @Test
    fun everySharedIconHasVisiblePathDataAndAnOpaqueFill() {
        val icons = listOf(
            AppIcons.Home,
            AppIcons.Search,
            AppIcons.Star,
            AppIcons.Torrents,
            AppIcons.Settings,
            AppIcons.Back,
            AppIcons.Add,
            AppIcons.Refresh,
            AppIcons.Play,
            AppIcons.Pause,
            AppIcons.FastRewind,
            AppIcons.FastForward,
            AppIcons.Fullscreen,
            AppIcons.FullscreenExit,
            AppIcons.Subtitles,
            AppIcons.Audio,
            AppIcons.Close,
            AppIcons.Movie,
            AppIcons.Tv,
            AppIcons.Person,
            AppIcons.Logout,
            AppIcons.Admin,
            AppIcons.Edit,
            AppIcons.Delete,
            AppIcons.Link,
            AppIcons.LinkOff,
            AppIcons.Upload,
            AppIcons.Download,
            AppIcons.OpenExternal,
            AppIcons.More,
            AppIcons.Info,
            AppIcons.Warning,
            AppIcons.Error,
            AppIcons.Check,
            AppIcons.Folder,
            AppIcons.History,
            AppIcons.Visibility,
            AppIcons.VisibilityOff,
            AppIcons.ChevronRight,
            AppIcons.ChevronLeft,
            AppIcons.Sort,
            AppIcons.Server,
        )

        icons.forEach(::assertVisibleIcon)
    }

    private fun assertVisibleIcon(icon: ImageVector) {
        val paths = icon.root.collectPaths()
        assertTrue(paths.isNotEmpty(), "${icon.name} has no path data")

        paths.forEach { path ->
            assertTrue(path.pathData.isNotEmpty(), "${icon.name} has an empty path")
            assertNotNull(path.fill, "${icon.name} has no fill brush and renders transparent")
            assertEquals(1f, path.fillAlpha, "${icon.name} has a non-opaque fill")
        }
    }

    private fun VectorNode.collectPaths(): List<VectorPath> = when (this) {
        is VectorPath -> listOf(this)
        is VectorGroup -> buildList {
            this@collectPaths.forEach { node -> addAll(node.collectPaths()) }
        }
    }
}
