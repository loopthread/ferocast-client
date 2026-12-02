package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.loopthread.ferocastclient.navigation.AppDestination

/** Fallback for destinations without a host implementation. */
@Composable
fun UnmigratedScreen(destination: AppDestination, onBack: (() -> Unit)? = null) {
    val isPlayer = destination is AppDestination.Player
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        EmptyState(
            title = if (isPlayer) "External playback" else destination.title,
            message = if (isPlayer) {
                "In-app playback is not available on this platform. Return to browsing and choose Open externally."
            } else {
                "This screen is unavailable right now. Return to browsing and try again."
            },
            icon = if (isPlayer) AppIcons.OpenExternal else AppIcons.Info,
            action = onBack?.let { back ->
                {
                    Button(
                        onClick = back,
                        modifier = if (LocalPlatformUiConfig.current.isTv) Modifier.focusHighlight() else Modifier,
                    ) {
                        Icon(AppIcons.Back, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Back to browse")
                    }
                }
            },
        )
    }
}
