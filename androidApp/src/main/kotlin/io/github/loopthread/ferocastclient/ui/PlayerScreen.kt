package io.github.loopthread.ferocastclient.ui

import android.app.Activity
import android.view.WindowManager

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player

import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.model.TorrentStats
import io.github.loopthread.ferocastclient.data.model.ViewedEntry
import io.github.loopthread.ferocastclient.platform.SubtitleLoadState
import io.github.loopthread.ferocastclient.platform.SubtitleTrack
import io.github.loopthread.ferocastclient.platform.VideoPlayer
import io.github.loopthread.ferocastclient.ui.shared.AppIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import io.github.loopthread.ferocastclient.util.formatBytes
import io.github.loopthread.ferocastclient.util.percent

private const val MAX_RETRY_ATTEMPTS = 3

@Composable
fun PlayerScreen(
    container: AppContainer,
    url: String,
    hash: String = "",
    fileIndex: Int = 0,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    // Immersive full-screen: hide system bars while playing.
    val view = LocalView.current
    DisposableEffect(Unit) {
        val activity = view.context as? Activity
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val previousBehavior = controller?.systemBarsBehavior
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            if (previousBehavior != null) controller.systemBarsBehavior = previousBehavior
        }
    }

    // Keep screen on while playing.
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    var player by remember { mutableStateOf<Player?>(null) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var retryAttempt by remember { mutableIntStateOf(0) }
    var autoRetrying by remember { mutableStateOf(false) }
    var stats by remember(hash) { mutableStateOf<TorrentStats?>(null) }
    var showControls by remember { mutableStateOf(true) }
    var statsError by remember(hash) { mutableStateOf<String?>(null) }
    var startPositionMs by remember(hash, fileIndex) { mutableLongStateOf(0L) }
    var resumeReady by remember(hash, fileIndex) { mutableStateOf(false) }
    var retryPositionMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(hash, fileIndex) {
        if (hash.isNotBlank()) {
            try {
                withTimeout(3_000) { container.api.listViewed(hash) }
                    .firstOrNull { it.fileIndex == fileIndex }
                    ?.let { startPositionMs = (it.timeCode * 1_000).toLong().coerceAtLeast(0L) }
            } catch (_: TimeoutCancellationException) {
                // Resume lookup must not delay playback indefinitely.
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Playback can start at zero when saved progress is unavailable.
            }
        }
        resumeReady = true
    }

    // Fetch available subtitle tracks before preparing the player, avoiding a mid-playback rebuild.
    val subtitleState by produceState(initialValue = SubtitleLoadState(), container, hash, fileIndex) {
        if (hash.isBlank()) {
            value = SubtitleLoadState(isReady = true)
            return@produceState
        }
        try {
            val el = container.api.listSubtitles(hash, fileIndex)
            val arr: JsonArray = when (el) {
                is JsonArray -> el
                is JsonObject -> (el.jsonObject["subtitles"] ?: el.jsonObject["tracks"]) as? JsonArray ?: JsonArray(emptyList())
                else -> JsonArray(emptyList())
            }
            val tracks = arr.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val idx = obj["index"]?.jsonPrimitive?.content?.toIntOrNull() ?: return@mapNotNull null
                val lang = obj["lang"]?.jsonPrimitive?.content
                val name = obj["name"]?.jsonPrimitive?.content
                val title = obj["title"]?.jsonPrimitive?.content
                SubtitleTrack(
                    url = container.api.subtitleUrl(hash, fileIndex, idx),
                    label = title ?: name ?: lang ?: "Subtitle ${idx + 1}",
                    language = lang,
                )
            }
            value = SubtitleLoadState(tracks = tracks, isReady = true)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            value = SubtitleLoadState(isReady = true)
        }
    }

    fun handlePlaybackError(error: PlaybackException) {
        if (autoRetrying) return
        if (retryAttempt < MAX_RETRY_ATTEMPTS) {
            retryAttempt++
            retryPositionMs = player?.currentPosition?.coerceAtLeast(0L) ?: startPositionMs
            playbackError = null
            autoRetrying = true
        } else {
            playbackError = error.message ?: "Playback failed"
        }
    }

    // Listen for playback errors to auto-retry up to 3 attempts.
    DisposableEffect(player) {
        val activePlayer = player
        if (activePlayer == null) {
            onDispose { }
        } else {
            val listener = object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY) {
                        playbackError = null
                        retryAttempt = 0
                    }
                }
            }
            activePlayer.addListener(listener)
            onDispose { activePlayer.removeListener(listener) }
        }
    }

    // Retry count is consumed before prepare so synchronous failures cannot terminate early.
    androidx.compose.runtime.LaunchedEffect(autoRetrying) {
        if (!autoRetrying) return@LaunchedEffect
        delay(2_000)
        val activePlayer = player
        if (activePlayer != null) {
            activePlayer.seekTo(retryPositionMs)
            activePlayer.prepare()
            activePlayer.playWhenReady = true
            autoRetrying = false
            activePlayer.playerError?.let { handlePlaybackError(it) }
        } else {
            autoRetrying = false
        }
    }

    // Poll torrent stats for the currently playing item.
    androidx.compose.runtime.LaunchedEffect(hash) {
        if (hash.isBlank()) return@LaunchedEffect
        while (true) {
            try {
                stats = container.api.torrentStats(hash)
                statsError = null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                statsError = "Stats unavailable — retrying"
            }
            delay(4_000)
        }
    }

    androidx.compose.runtime.LaunchedEffect(player, hash, fileIndex, resumeReady) {
        if (!resumeReady || hash.isBlank()) return@LaunchedEffect
        while (true) {
            player?.currentPosition?.takeIf { it > 0L }?.let {
                container.playbackProgress.record(ViewedEntry(hash, fileIndex, it / 1_000.0))
            }
            delay(10_000)
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        VideoPlayer(
            url = url,
            subtitles = subtitleState.tracks,
            subtitlesReady = subtitleState.isReady && resumeReady,
            token = container.tokenStorage.getToken(),
            startPositionMs = startPositionMs,
            modifier = Modifier.fillMaxSize(),
            onPlayerReady = { readyPlayer -> player = readyPlayer },
            onPlaybackError = ::handlePlaybackError,
            onDisposePosition = { positionMs ->
                if (hash.isNotBlank() && positionMs > 0L) {
                    container.playbackProgress.checkpoint(ViewedEntry(hash, fileIndex, positionMs / 1_000.0))
                }
            },
            useController = true,
            onControllerVisibilityChanged = { visible -> showControls = visible },
        )

        if (autoRetrying) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 4.dp, modifier = Modifier.size(48.dp))
                    Text("Retrying playback… (attempt $retryAttempt of $MAX_RETRY_ATTEMPTS)", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        playbackError?.let { message ->
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(24.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Error,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(36.dp),
                    )
                    Text("Playback failed", color = Color.White, style = MaterialTheme.typography.titleLarge)
                    Text(message, color = Color.White, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                    Button(onClick = {
                        retryPositionMs = player?.currentPosition?.coerceAtLeast(0L) ?: startPositionMs
                        retryAttempt = 0
                        playbackError = null
                        autoRetrying = true
                    }) {
                        Icon(AppIcons.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Retry")
                    }
                }
            }
        }

        // Torrent stats overlay (top-left). Follows the player's controller
        // visibility so it disappears together with the controls.
        if (hash.isNotBlank() && showControls) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(16.dp),
                shape = RoundedCornerShape(12.dp),
                color = Color.Black.copy(alpha = 0.55f),
                contentColor = Color.White,
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = AppIcons.Torrents,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(16.dp),
                        )
                        Text("Torrent", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.7f))
                    }
                    val s = stats
                    if (s != null) {
                        val downloaded = s.downloaded.takeIf { it > 0 } ?: 0L
                        val total = s.total.takeIf { it > 0 } ?: 0L
                        val progress = if (total > 0) percent(downloaded, total) else (s.progress * 100).toInt().coerceIn(0, 100)
                        Text("${s.state.replaceFirstChar { it.uppercase() }}  •  $progress%", style = MaterialTheme.typography.bodySmall, color = Color.White)
                        if (total > 0) {
                            LinearProgressIndicator(
                                progress = { (progress / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier.width(220.dp).height(4.dp).clip(RoundedCornerShape(50)),
                                color = Color.White,
                                trackColor = Color.White.copy(alpha = 0.25f),
                            )
                        }
                        Text("Peers ${s.peers}  •  Seeds ${s.seeds}  •  ↓ ${speedText(s.downloadSpeedMbps)}  •  ↑ ${speedText(s.uploadSpeedMbps)}", style = MaterialTheme.typography.labelSmall, color = Color.White)
                        if (total > 0) {
                            Text("${formatBytes(downloaded)} / ${formatBytes(total)}", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f))
                        }
                    } else {
                        Text(statsError ?: "Loading stats…", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.7f))
                    }
                    statsError?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f))
                    }
                    s?.error?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                }
            }
        }
    }
}

private fun speedText(mbps: Double): String =
    if (mbps <= 0.0) "—" else "${String.format("%.1f", mbps)} Mb/s"