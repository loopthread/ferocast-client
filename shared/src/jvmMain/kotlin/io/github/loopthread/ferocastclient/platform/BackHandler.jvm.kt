package io.github.loopthread.ferocastclient.platform

import androidx.compose.runtime.Composable

// Desktop Escape is handled by the common root's preview key handler.
@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) = Unit
