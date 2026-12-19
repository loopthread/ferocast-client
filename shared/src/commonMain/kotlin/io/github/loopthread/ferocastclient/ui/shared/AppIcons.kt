package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Small common icon set so shared UI does not depend on Android-only icon artifacts. */
object AppIcons {
    val Home: ImageVector = vector(
        "Home",
        "M10,20v-6h4v6h5v-8h3L12,3 2,12h3v8z",
    )

    val Search: ImageVector = vector(
        "Search",
        "M15.5,14h-0.79l-0.28,-0.27C15.41,12.59 16,11.11 16,9.5 16,5.91 13.09,3 9.5,3S3,5.91 3,9.5 5.91,16 9.5,16c1.61,0 3.09,-0.59 4.23,-1.57l0.27,0.28v0.79l5,4.99L20.49,19l-4.99,-5zM9.5,14C7.01,14 5,11.99 5,9.5S7.01,5 9.5,5 14,7.01 14,9.5 11.99,14 9.5,14z",
    )

    val Star: ImageVector = vector(
        "Star",
        "M12,17.27L18.18,21l-1.64,-7.03L22,9.24l-7.19,-0.61L12,2 9.19,8.63 2,9.24l5.46,4.73L5.82,21z",
    )

    val Torrents: ImageVector = vector(
        "Torrents",
        "M22.7,19l-9.1,-9.1c0.9,-2.3 0.4,-5 -1.5,-6.9 -2,-2 -5,-2.4 -7.4,-1.3L9,6 6,9 1.6,4.7C0.4,7.1 0.9,10.1 2.9,12.1c1.9,1.9 4.6,2.4 6.9,1.5l9.1,9.1c0.4,0.4 1,0.4 1.4,0l2.4,-2.4c0.4,-0.4 0.4,-1 0,-1.4z",
    )

    /**
     * The actual Ferocast mark, ported from the launcher icon
     * (`ic_launcher_foreground.xml`) so shared UI doesn't need a platform resource.
     * Paths are cropped to the artwork's bounds; keep [tint] unspecified when
     * drawing it so its brand gradients survive.
     */
    val Ferocast: ImageVector = ImageVector.Builder(
        name = "Ferocast",
        defaultWidth = 48.dp,
        defaultHeight = 48.dp,
        viewportWidth = 56f,
        viewportHeight = 56f,
    ).apply {
        // Broken ring
        addPath(
            pathData = PathParser().parsePathString("M 24.133 6.64 A 21.45 21.45 0 1 1 6.575 18.947").toNodes(),
            stroke = FerocastRingGradient,
            strokeLineWidth = 6f,
            strokeLineCap = StrokeCap.Round,
        )
        // Claw
        addPath(
            pathData = PathParser().parsePathString(
                "M 14.45 4 C 15.8 3.7 16.85 4.225 16.475 4.75 C 15.8 5.8 13.625 7.9 12.875 9.325 " +
                    "C 12.275 10.45 12.125 11.125 12.65 11.65 C 13.4 12.25 14.375 11.275 14.975 11.2 " +
                    "C 15.8 11.125 16.175 10.375 15.65 9.85 C 16.325 9.625 17.15 8.875 17.3 8.35 " +
                    "C 17.525 7.675 17 7.225 17.525 6.7 C 17.975 6.25 18.65 6.175 19.025 6.625 " +
                    "C 19.475 7.375 19.175 8.725 19.1 9.925 C 18.95 11.8 18.8 12.85 18.35 13.9 " +
                    "C 17.675 15.4 16.625 16.975 15.65 18.1 C 14.525 19.375 13.175 20.275 11.825 20.35 " +
                    "C 10.25 20.5 8.6 19.75 7.4 19.075 C 5.825 18.175 4.775 16.675 4.4 15.175 " +
                    "C 4.025 13.675 4.775 11.875 5.825 10.45 C 7.25 8.425 9.275 6.475 11.15 5.2 " +
                    "C 12.725 4.225 13.625 4.15 14.45 4 Z",
            ).toNodes(),
            fill = FerocastRingGradient,
        )
        // Play triangle
        addPath(
            pathData = PathParser().parsePathString(
                "M 22.55 18.4 Q 19.4 18.4 19.4 21.55 L 19.4 35.95 Q 19.4 39.1 22.55 39.1 " +
                    "L 35.75 30.25 Q 38.15 28.75 35.75 27.25 Z",
            ).toNodes(),
            fill = FerocastAccentGradient,
        )
        // Signal dots
        addPath(
            pathData = PathParser().parsePathString(
                "M 46.55 7 m -2.55 0 a 2.55 2.55 0 1 0 5.1 0 a 2.55 2.55 0 1 0 -5.1 0",
            ).toNodes(),
            fill = FerocastAccentGradient,
        )
        addPath(
            pathData = PathParser().parsePathString(
                "M 50.375 13.3 m -1.575 0 a 1.575 1.575 0 1 0 3.15 0 a 1.575 1.575 0 1 0 -3.15 0",
            ).toNodes(),
            fill = FerocastAccentGradient,
        )
    }.build()

    val Settings: ImageVector = vector(
        "Settings",
        "M19.14,12.94c0.04,-0.3 0.06,-0.61 0.06,-0.94c0,-0.32 -0.02,-0.64 -0.07,-0.94l2.03,-1.58c0.18,-0.14 0.23,-0.41 0.12,-0.61l-1.92,-3.32c-0.12,-0.22 -0.37,-0.29 -0.59,-0.22l-2.39,0.96c-0.5,-0.38 -1.03,-0.7 -1.62,-0.94L14.4,2.81c-0.04,-0.24 -0.24,-0.41 -0.48,-0.41h-3.84c-0.24,0 -0.43,0.17 -0.47,0.41L9.25,5.35C8.66,5.59 8.12,5.92 7.63,6.29L5.24,5.33c-0.22,-0.08 -0.47,0 -0.59,0.22L2.74,8.87C2.62,9.08 2.66,9.34 2.86,9.48l2.03,1.58C4.84,11.36 4.8,11.69 4.8,12s0.02,0.64 0.07,0.94l-2.03,1.58c-0.18,0.14 -0.23,0.41 -0.12,0.61l1.92,3.32c0.12,0.22 0.37,0.29 0.59,0.22l2.39,-0.96c0.5,0.38 1.03,0.7 1.62,0.94l0.36,2.54c0.05,0.24 0.24,0.41 0.48,0.41h3.84c0.24,0 0.44,-0.17 0.47,-0.41l0.36,-2.54c0.59,-0.24 1.13,-0.56 1.62,-0.94l2.39,0.96c0.22,0.08 0.47,0 0.59,-0.22l1.92,-3.32c0.12,-0.22 0.07,-0.47 -0.12,-0.61L19.14,12.94zM12,15.6c-1.98,0 -3.6,-1.62 -3.6,-3.6s1.62,-3.6 3.6,-3.6s3.6,1.62 3.6,3.6S13.98,15.6 12,15.6z",
    )

    val Back: ImageVector = vector(
        "Back",
        "M20,11H7.83l5.59,-5.59L12,4l-8,8 8,8 1.41,-1.41L7.83,13H20v-2z",
    )

    val Add: ImageVector = vector(
        "Add",
        "M19,13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z",
    )

    val Refresh: ImageVector = vector(
        "Refresh",
        "M17.65,6.35C16.2,4.9 14.21,4 12,4c-4.42,0 -7.99,3.58 -7.99,8s3.57,8 7.99,8c3.73,0 6.84,-2.55 7.73,-6h-2.08c-0.82,2.33 -3.04,4 -5.65,4 -3.31,0 -6,-2.69 -6,-6s2.69,-6 6,-6c1.66,0 3.14,0.69 4.22,1.78L13,11h7V4l-2.35,2.35z",
    )

    val Play: ImageVector = vector(
        "Play",
        "M8,5v14l11,-7z",
    )

    val Pause: ImageVector = vector(
        "Pause",
        "M6,19h4V5H6v14zM14,5v14h4V5h-4z",
    )

    val FastRewind: ImageVector = vector(
        "FastRewind",
        "M11,18V6l-8.5,6L11,18zM21,18V6l-8.5,6L21,18z",
    )

    val FastForward: ImageVector = vector(
        "FastForward",
        "M4,18l8.5,-6L4,6v12zM13,18l8.5,-6L13,6v12z",
    )

    val Fullscreen: ImageVector = vector(
        "Fullscreen",
        "M7,14H5v5h5v-2H7v-3zM5,10h2V7h3V5H5v5zm12,7h-3v2h5v-5h-2v3zM14,5v2h3v3h2V5h-5z",
    )

    val FullscreenExit: ImageVector = vector(
        "FullscreenExit",
        "M5,16h3v3h2v-5H5v2zm3,-8H5v2h5V5H8v3zm6,11h2v-3h3v-2h-5v5zm2,-11V5h-2v5h5V8h-3z",
    )

    val Subtitles: ImageVector = vector(
        "Subtitles",
        "M20,4H4c-1.1,0 -2,0.9 -2,2v12c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V6c0,-1.1 -0.9,-2 -2,-2zM5,12h2v2H5v-2zM9,12h2v2H9v-2zM13,12h2v2h-2v-2zM17,12h2v2h-2v-2z",
    )

    val Audio: ImageVector = vector(
        "Audio",
        "M3,9v6h4l5,5V4L7,9H3zM16.5,12c0,-1.77 -1.02,-3.29 -2.5,-4.03v8.05c1.48,-0.73 2.5,-2.25 2.5,-4.02zM14,3.23v2.06c2.89,0.86 5,3.54 5,6.71s-2.11,5.85 -5,6.71v2.06c4.01,-0.91 7,-4.49 7,-8.77s-2.99,-7.86 -7,-8.77z",
    )

    val Close: ImageVector = vector(
        "Close",
        "M19,6.41L17.59,5 12,10.59 6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 12,13.41 17.59,19 19,17.59 13.41,12z",
    )

    val Movie: ImageVector = vector(
        "Movie",
        "M18,4l2,4h-3l-2,-4h-2l2,4h-3l-2,-4H8l2,4H7L5,4H4v16h2l2,-4h3l2,4h2l-2,-4h3l2,4h2v-16z",
    )

    val Tv: ImageVector = vector(
        "Tv",
        "M21,3H3C1.9,3 1,3.9 1,5v14c0,1.1 0.9,2 2,2h18c1.1,0 2,-0.9 2,-2V5c0,-1.1 -0.9,-2 -2,-2zM21,19H3V5h18v14z",
    )

    val Person: ImageVector = vector(
        "Person",
        "M12,12c2.21,0 4,-1.79 4,-4s-1.79,-4 -4,-4 -4,1.79 -4,4 1.79,4 4,4zM12,14c-2.67,0 -8,1.34 -8,4v2h16v-2c0,-2.66 -5.33,-4 -8,-4z",
    )

    val Logout: ImageVector = vector(
        "Logout",
        "M10,17l5,-5 -5,-5v3H3v4h7v3zM14,3h7v18h-7v-2h5V5h-5V3z",
    )

    val Admin: ImageVector = vector(
        "Admin",
        "M12,1L3,5v6c0,5.55 3.84,10.74 9,12 5.16,-1.26 9,-6.45 9,-12V5l-9,-4zM12,11.9h5c-0.26,2.12 -1.63,4.03 -3.57,5.2L12,18.5l-1.43,-1.4C8.63,15.93 7.26,14.02 7,11.9h5V5.08L12,4l0,7.9z",
    )

    val Edit: ImageVector = vector(
        "Edit",
        "M3,17.25V21h3.75L17.81,9.94l-3.75,-3.75L3,17.25zM20.71,7.04c0.39,-0.39 0.39,-1.02 0,-1.41l-2.34,-2.34c-0.39,-0.39 -1.02,-0.39 -1.41,0l-1.83,1.83 3.75,3.75 1.83,-1.83z",
    )

    val Delete: ImageVector = vector(
        "Delete",
        "M6,19c0,1.1 0.9,2 2,2h8c1.1,0 2,-0.9 2,-2V7H6v12zM19,4h-3.5l-1,-1h-5l-1,1H5v2h14V4z",
    )

    val Link: ImageVector = vector(
        "Link",
        "M3.9,12c0,-1.71 1.39,-3.1 3.1,-3.1h4V7H7c-2.76,0 -5,2.24 -5,5s2.24,5 5,5h4v-1.9H7C5.29,15.1 3.9,13.71 3.9,12zM8,13h8v-2H8v2zM17,7h-4v1.9h4c1.71,0 3.1,1.39 3.1,3.1s-1.39,3.1 -3.1,3.1h-4V17h4c2.76,0 5,-2.24 5,-5s-2.24,-5 -5,-5z",
    )

    val LinkOff: ImageVector = vector(
        "LinkOff",
        "M17,7h-4v1.9h4c1.71,0 3.1,1.39 3.1,3.1 0,0.62 -0.18,1.19 -0.49,1.68l1.46,1.46C21.64,14.28 22,13.18 22,12c0,-2.76 -2.24,-5 -5,-5zM2,4.27l2.28,2.28 0.46,0.46C3.08,8.3 1.78,10.02 1,12c1.73,4.39 6,7.5 11,7.5 1.55,0 3.03,-0.3 4.38,-0.84l0.42,0.42L19.73,22 21,20.73 3.27,3 2,4.27zM7.53,9.8l1.55,1.55c-0.05,0.21 -0.08,0.43 -0.08,0.65 0,1.66 1.34,3 3,3 0.22,0 0.44,-0.03 0.65,-0.08l1.55,1.55c-0.67,0.33 -1.41,0.53 -2.2,0.53 -2.76,0 -5,-2.24 -5,-5 0,-0.79 0.2,-1.53 0.53,-2.2zM11.84,9.2l2.92,2.92c0.03,-0.03 0.06,-0.06 0.08,-0.09L11.92,9.12c0.03,0.02 0.06,0.06 0.09,0.08z",
    )

    val Upload: ImageVector = vector(
        "Upload",
        "M9,16h6v-6h4l-7,-7 -7,7h4v6zM5,18v2h14v-2H5z",
    )

    val Download: ImageVector = vector(
        "Download",
        "M19,9h-4V3H9v6H5l7,7 7,-7zM5,18v2h14v-2H5z",
    )

    val OpenExternal: ImageVector = vector(
        "OpenExternal",
        "M19,19H5V5h7V3H5c-1.11,0 -2,0.9 -2,2v14c0,1.1 0.89,2 2,2h14c1.1,0 2,-0.9 2,-2v-7h-2v7zM14,3v2h3.59l-9.83,9.83 1.41,1.41L19,6.41V10h2V3h-7z",
    )

    val More: ImageVector = vector(
        "More",
        "M12,8c1.1,0 2,-0.9 2,-2s-0.9,-2 -2,-2 -2,0.9 -2,2 0.9,2 2,2zM12,10c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2zM12,16c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2z",
    )

    val Info: ImageVector = vector(
        "Info",
        "M11,7h2v2h-2V7zM11,11h2v6h-2v-6zM12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM12,20c-4.41,0 -8,-3.59 -8,-8s3.59,-8 8,-8 8,3.59 8,8 -3.59,8 -8,8z",
    )

    val Warning: ImageVector = vector(
        "Warning",
        "M1,21h22L12,2 1,21zM13,18h-2v-2h2v2zM13,14h-2v-4h2v4z",
    )

    val Error: ImageVector = vector(
        "Error",
        "M12,2C6.47,2 2,6.47 2,12s4.47,10 10,10 10,-4.47 10,-10S17.53,2 12,2zM17,15.59L15.59,17 12,13.41 8.41,17 7,15.59 10.59,12 7,8.41 8.41,7 12,10.59 15.59,7 17,8.41 13.41,12 17,15.59z",
    )

    val Check: ImageVector = vector(
        "Check",
        "M9,16.17L4.83,12l-1.42,1.41L9,19 21,7l-1.41,-1.41L9,16.17z",
    )

    val Folder: ImageVector = vector(
        "Folder",
        "M10,4H2c-1.11,0 -1.99,0.9 -1.99,2L0,18c0,1.1 0.9,2 2,2h20c1.1,0 2,-0.9 2,-2V8c0,-1.1 -0.9,-2 -2,-2h-10l-2,-2z",
    )

    val History: ImageVector = vector(
        "History",
        "M13,3c-4.97,0 -9,4.03 -9,9H1l3.89,3.89 0.07,0.14L9,12H6c0,-3.87 3.13,-7 7,-7s7,3.13 7,7 -3.13,7 -7,7c-1.93,0 -3.68,-0.79 -4.94,-2.06l-1.42,1.42C8.27,20.01 10.51,21 13,21c4.97,0 9,-4.03 9,-9s-4.03,-9 -9,-9zM12,8v5l4.25,2.52 0.77,-1.28 -3.52,-2.09V8H12z",
    )

    val Visibility: ImageVector = vector(
        "Visibility",
        "M12,4.5C7,4.5 2.73,7.61 1,12c1.73,4.39 6,7.5 11,7.5s9.27,-3.11 11,-7.5c-1.73,-4.39 -6,-7.5 -11,-7.5zM12,17c-2.76,0 -5,-2.24 -5,-5s2.24,-5 5,-5 5,2.24 5,5 -2.24,5 -5,5zM12,9c-1.66,0 -3,1.34 -3,3s1.34,3 3,3 3,-1.34 3,-3 -1.34,-3 -3,-3z",
    )

    val VisibilityOff: ImageVector = vector(
        "VisibilityOff",
        "M12,7c2.76,0 5,2.24 5,5 0,0.65 -0.13,1.26 -0.36,1.83l2.92,2.92c1.51,-1.26 2.7,-2.89 3.43,-4.75 -1.73,-4.39 -6,-7.5 -11,-7.5 -1.4,0 -2.74,0.25 -3.98,0.7l2.16,2.16C10.74,7.13 11.35,7 12,7zM2,4.27l2.28,2.28 0.46,0.46C3.08,8.3 1.78,10.02 1,12c1.73,4.39 6,7.5 11,7.5 1.55,0 3.03,-0.3 4.38,-0.84l0.42,0.42L19.73,22 21,20.73 3.27,3 2,4.27zM7.53,9.8l1.55,1.55c-0.05,0.21 -0.08,0.43 -0.08,0.65 0,1.66 1.34,3 3,3 0.22,0 0.44,-0.03 0.65,-0.08l1.55,1.55c-0.67,0.33 -1.41,0.53 -2.2,0.53 -2.76,0 -5,-2.24 -5,-5 0,-0.79 0.2,-1.53 0.53,-2.2zM11.84,9.2l2.92,2.92c0.03,-0.03 0.06,-0.06 0.08,-0.09L11.92,9.12c0.03,0.02 0.06,0.06 0.09,0.08z",
    )

    val ChevronRight: ImageVector = vector(
        "ChevronRight",
        "M10,6L8.59,7.41 13.17,12l-4.58,4.59L10,18l6,-6 -6,-6z",
    )

    val ChevronLeft: ImageVector = vector(
        "ChevronLeft",
        "M15.41,7.41L14,6l-6,6 6,6 1.41,-1.41L10.83,12z",
    )

    val Sort: ImageVector = vector(
        "Sort",
        "M3,18h6v-2H3v2zM3,6v2h18V6H3zM3,13h12v-2H3v2z",
    )

    val Server: ImageVector = vector(
        "Server",
        "M4,1h16c1.1,0 2,0.9 2,2v4c0,1.1 -0.9,2 -2,2H4c-1.1,0 -2,-0.9 -2,-2V3c0,-1.1 0.9,-2 2,-2zM4,3v4h16V3H4zM5,9c-1.1,0 -2,0.9 -2,2v4c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2v-4c0,-1.1 -0.9,-2 -2,-2H5zM5,11v4h14v-4H5zM7,4.5h0.01M7,5.5h0.01M7,12.5h0.01M7,13.5h0.01",
    )
}

// The launcher icon's 108dp canvas is cropped to the mark (x 28..84, y 26..82),
// so its gradient coordinates are shifted by the same offset.
private val FerocastRingGradient = Brush.linearGradient(
    colors = listOf(Color(0xFFEF4158), Color(0xFFD52843), Color(0xFFA91431)),
    start = Offset(26f, -6.6f),
    end = Offset(26f, 62.8f),
)

private val FerocastAccentGradient = Brush.linearGradient(
    colors = listOf(Color(0xFFFF6578), Color(0xFFF13B55), Color(0xFFDE2442)),
    start = Offset(26f, -6.6f),
    end = Offset(26f, 62.8f),
)

private fun vector(name: String, pathData: String): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        // Compose 1.13 defaults vector paths to no fill. Icon tint only colors an
        // existing brush, so every shared icon needs an explicit opaque fill.
        addPath(
            pathData = PathParser().parsePathString(pathData).toNodes(),
            fill = SolidColor(Color.Black),
        )
    }.build()
