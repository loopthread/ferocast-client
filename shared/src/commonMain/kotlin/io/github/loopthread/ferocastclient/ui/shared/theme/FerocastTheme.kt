package io.github.loopthread.ferocastclient.ui.shared.theme

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.loopthread.ferocastclient.data.storage.ThemeMode
import io.github.loopthread.ferocastclient.ui.shared.PlatformUiConfig

// Palette from the Ferocast web UI (src/style.css and public/favicon.svg):
// brand-200 #FFB3BB, brand-300 #FF8A96, brand-400 #FF5368, brand-500 #E9364E,
// brand-600 #C42A3F, panel #242A31, highlight #343A42, background #171B20,
// text #E6E9F2 and muted slate #94A3B8.
private val Brand200 = Color(0xFFFFB3BB)
private val Brand300 = Color(0xFFFF8A96)
private val Brand400 = Color(0xFFFF5368)
private val Brand500 = Color(0xFFE9364E)
private val Brand600 = Color(0xFFC42A3F)
private val Panel = Color(0xFF242A31)
private val PanelHighlight = Color(0xFF343A42)
private val Background = Color(0xFF171B20)
private val Text = Color(0xFFE6E9F2)
private val MutedSlate = Color(0xFF94A3B8)
private val WebError = Color(0xFFF87171)

/** The signature dark theme, matching the web UI and icon. */
val FerocastDarkColors: ColorScheme = darkColorScheme(
    primary = Brand300,
    onPrimary = Color(0xFF2A0B11),
    primaryContainer = Color(0xFF4A1822),
    onPrimaryContainer = Brand200,
    inversePrimary = Brand500,
    secondary = Brand400,
    onSecondary = Background,
    secondaryContainer = Color(0xFF3E2028),
    onSecondaryContainer = Brand200,
    tertiary = MutedSlate,
    onTertiary = Background,
    tertiaryContainer = PanelHighlight,
    onTertiaryContainer = Text,
    background = Background,
    onBackground = Text,
    surface = Panel,
    onSurface = Text,
    surfaceVariant = PanelHighlight,
    onSurfaceVariant = MutedSlate,
    surfaceTint = Brand500,
    surfaceDim = Color(0xFF12161A),
    surfaceBright = Color(0xFF323942),
    surfaceContainerLowest = Color(0xFF0F1317),
    surfaceContainerLow = Color(0xFF1B2026),
    surfaceContainer = Panel,
    surfaceContainerHigh = Color(0xFF2D343D),
    surfaceContainerHighest = PanelHighlight,
    inverseSurface = Text,
    inverseOnSurface = Background,
    error = WebError,
    onError = Background,
    errorContainer = Color(0xFF4A1E23),
    onErrorContainer = Brand200,
    outline = MutedSlate,
    // Outlined controls (buttons, dividers) sit on surfaceVariant cards. Keep this
    // distinct from PanelHighlight, otherwise an outlined button is invisible on a card.
    outlineVariant = Color(0xFF52606F),
    scrim = Color.Black,
)

/** A light-inspired variant using the same brand accents and web panel tones. */
val FerocastLightColors: ColorScheme = lightColorScheme(
    primary = Brand600,
    onPrimary = Color.White,
    primaryContainer = Brand200,
    onPrimaryContainer = Color(0xFF4A0F18),
    inversePrimary = Brand300,
    secondary = Brand500,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFD9DD),
    onSecondaryContainer = Color(0xFF57121F),
    tertiary = Color(0xFF475569),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE7EBF1),
    onTertiaryContainer = Background,
    background = Color(0xFFFBF7F8),
    onBackground = Background,
    surface = Color.White,
    onSurface = Background,
    surfaceVariant = Color(0xFFF4E9EB),
    onSurfaceVariant = Color(0xFF475569),
    surfaceTint = Brand500,
    surfaceDim = Color(0xFFE4E0E1),
    surfaceBright = Color.White,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFBF7F8),
    surfaceContainer = Color(0xFFF7F1F2),
    surfaceContainerHigh = Color(0xFFF2E9EB),
    surfaceContainerHighest = Color(0xFFF4E9EB),
    inverseSurface = Panel,
    inverseOnSurface = Text,
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFFDADA),
    onErrorContainer = Color(0xFF7F1D1D),
    outline = Color(0xFF94A3B8),
    outlineVariant = Color(0xFFCBC3C7),
    scrim = Color.Black,
)

/** Resolves the palette for a stored theme preference. */
fun ferocastColorScheme(themeMode: ThemeMode): ColorScheme =
    if (themeMode.isDark) FerocastDarkColors else FerocastLightColors

private val TvShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

private fun tvTypography(): Typography {
    val base = Typography()
    return Typography(
        displayMedium = base.displayMedium.copy(fontSize = 38.sp, lineHeight = 46.sp),
        displaySmall = base.displaySmall.copy(fontSize = 32.sp, lineHeight = 40.sp),
        headlineMedium = base.headlineMedium.copy(fontSize = 27.sp, lineHeight = 34.sp),
        headlineSmall = base.headlineSmall.copy(fontSize = 24.sp, lineHeight = 30.sp),
        titleLarge = base.titleLarge.copy(fontSize = 21.sp, lineHeight = 28.sp),
        titleMedium = base.titleMedium.copy(fontSize = 17.sp, lineHeight = 23.sp),
        bodyLarge = base.bodyLarge.copy(fontSize = 17.sp, lineHeight = 25.sp),
        bodyMedium = base.bodyMedium.copy(fontSize = 15.sp, lineHeight = 21.sp),
        bodySmall = base.bodySmall.copy(fontSize = 14.sp, lineHeight = 20.sp),
        labelLarge = base.labelLarge.copy(fontSize = 14.sp, lineHeight = 20.sp),
        labelMedium = base.labelMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
        labelSmall = base.labelSmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
    )
}

@Composable
fun FerocastTheme(
    themeMode: ThemeMode = ThemeMode.DEFAULT,
    config: PlatformUiConfig = PlatformUiConfig(),
    content: @Composable () -> Unit,
) {
    val colorScheme = ferocastColorScheme(themeMode)
    CompositionLocalProvider(
        // TV uses a 44dp interactive box so a button's 40dp surface and its focus ring
        // stay close together; touch platforms keep the standard 48dp target.
        LocalMinimumInteractiveComponentSize provides if (config.isTv) 44.dp else 48.dp,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = if (config.isTv) tvTypography() else Typography(),
            shapes = if (config.isTv) TvShapes else Shapes(),
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = colorScheme.background,
                contentColor = colorScheme.onBackground,
                content = content,
            )
        }
    }
}
