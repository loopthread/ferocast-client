package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.loopthread.ferocastclient.data.model.TorrentStats
import io.github.loopthread.ferocastclient.util.formatBytes
import io.github.loopthread.ferocastclient.util.formatSpeed
import io.github.loopthread.ferocastclient.util.percent

/** Download progress for the torrent behind a stream, shown over the video. */
@Composable
fun PlayerStatsOverlay(stats: TorrentStats?, modifier: Modifier = Modifier, error: String? = null) {
    val muted = Color.White.copy(alpha = 0.7f)
    Column(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(
                imageVector = AppIcons.Torrents,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = muted,
            )
            Text(
                "Torrent",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = muted,
            )
        }
        if (stats == null) {
            Text(error ?: "Loading stats…", style = MaterialTheme.typography.labelSmall, color = muted)
        }
        stats?.let { current ->
            val progress = if (current.total > 0) percent(current.downloaded, current.total) else (current.progress * 100).toInt()
            Text(
                "${current.state.replaceFirstChar { it.uppercase() }}  •  $progress%",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
            )
            Text(
                "Peers ${current.peers}  •  Seeds ${current.seeds}  •  ↓ ${formatSpeed(current.downloadSpeedMbps)}  •  ↑ ${formatSpeed(current.uploadSpeedMbps)}",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
            )
            if (current.total > 0) {
                Text(
                    "${formatBytes(current.downloaded)} / ${formatBytes(current.total)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = muted,
                )
            }
            current.error?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = Color.White)
            }
        }
        error?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = muted) }
    }
}
