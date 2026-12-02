package io.github.loopthread.ferocastclient.ui

import android.app.Activity
import android.view.WindowManager

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape

import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.model.TorrentStats
import io.github.loopthread.ferocastclient.data.model.ViewedEntry
import io.github.loopthread.ferocastclient.platform.SubtitleLoadState
import io.github.loopthread.ferocastclient.platform.SubtitleTrack
import io.github.loopthread.ferocastclient.platform.VideoPlayer
import io.github.loopthread.ferocastclient.ui.shared.AppIcons
import io.github.loopthread.ferocastclient.ui.shared.focusHighlight
import io.github.loopthread.ferocastclient.ui.shared.requestFocusWhenReady
import io.github.loopthread.ferocastclient.util.formatBytes
import io.github.loopthread.ferocastclient.util.formatSpeed
import io.github.loopthread.ferocastclient.util.percent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private data class TrackOption(
    val group: TrackGroup,
    val index: Int,
    val label: String,
)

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

    val view = LocalView.current
    val focusRequester = remember { FocusRequester() }
    val playPauseFocus = remember { FocusRequester() }

    var player by remember { mutableStateOf<Player?>(null) }
    var playWhenReady by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var showControls by remember { mutableStateOf(true) }
    var controlsTick by remember { mutableIntStateOf(0) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    val errorFocus = remember { FocusRequester() }

    var tracks by remember { mutableStateOf<Tracks?>(null) }
    var showSubtitleMenu by remember { mutableStateOf(false) }
    var showAudioMenu by remember { mutableStateOf(false) }
    var controlsFocused by remember { mutableStateOf(false) }
    var retryAttempt by remember { mutableIntStateOf(0) }
    var autoRetrying by remember { mutableStateOf(false) }
    var stats by remember(hash) { mutableStateOf<TorrentStats?>(null) }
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

    // Immersive full-screen playback.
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

    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Fetch available subtitle tracks for this file.
    val subtitleState by produceState(initialValue = SubtitleLoadState(), container, hash, fileIndex) {
        if (hash.isBlank()) {
            value = SubtitleLoadState(isReady = true)
            return@produceState
        }
        try {
            val element = container.api.listSubtitles(hash, fileIndex)
            val array: JsonArray = when (element) {
                is JsonArray -> element
                is JsonObject -> (element.jsonObject["subtitles"] ?: element.jsonObject["tracks"]) as? JsonArray
                    ?: JsonArray(emptyList())
                else -> JsonArray(emptyList())
            }
            val tracks = array.mapNotNull { item ->
                val obj = item as? JsonObject ?: return@mapNotNull null
                val index = obj["index"]?.jsonPrimitive?.content?.toIntOrNull() ?: return@mapNotNull null
                val lang = obj["lang"]?.jsonPrimitive?.content
                val name = obj["name"]?.jsonPrimitive?.content
                val title = obj["title"]?.jsonPrimitive?.content
                SubtitleTrack(
                    url = container.api.subtitleUrl(hash, fileIndex, index),
                    label = title ?: name ?: lang ?: "Subtitle ${index + 1}",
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

    DisposableEffect(player) {
        val activePlayer = player
        if (activePlayer == null) {
            onDispose { }
        } else {
            val listener = object : Player.Listener {
                override fun onPlayWhenReadyChanged(ready: Boolean, reason: Int) {
                    playWhenReady = ready
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    isBuffering = playbackState == Player.STATE_BUFFERING
                    if (playbackState == Player.STATE_READY) {
                        playbackError = null
                        retryAttempt = 0
                    }
                }

                override fun onTracksChanged(t: Tracks) {
                    tracks = t
                }
            }
            activePlayer.addListener(listener)
            playWhenReady = activePlayer.playWhenReady
            isBuffering = activePlayer.playbackState == Player.STATE_BUFFERING
            tracks = activePlayer.currentTracks
            onDispose { activePlayer.removeListener(listener) }
        }
    }

    // Poll torrent stats for the currently playing item.
    LaunchedEffect(hash) {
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

    LaunchedEffect(player, hash, fileIndex, resumeReady) {
        if (!resumeReady || hash.isBlank()) return@LaunchedEffect
        while (true) {
            player?.currentPosition?.takeIf { it > 0L }?.let {
                container.playbackProgress.record(ViewedEntry(hash, fileIndex, it / 1_000.0))
            }
            delay(10_000)
        }
    }

    // Auto-hide the HUD while playing; any D-pad key brings it back. Keep it
    // visible when paused so the playback state stays obvious.
    LaunchedEffect(controlsTick, playWhenReady, showSubtitleMenu, showAudioMenu) {
        showControls = true
        if (playWhenReady && !showSubtitleMenu && !showAudioMenu) {
            delay(4_000)
            showControls = false
        }
    }

    LaunchedEffect(showControls, showSubtitleMenu, showAudioMenu) {
        if (showControls && !showSubtitleMenu && !showAudioMenu && !controlsFocused) {
            playPauseFocus.requestFocusWhenReady()
        }
        if (!showControls) {
            controlsFocused = false
            runCatching { focusRequester.requestFocus() }
        }
    }

    LaunchedEffect(player) {
        val activePlayer = player ?: return@LaunchedEffect
        while (true) {
            positionMs = activePlayer.currentPosition.coerceAtLeast(0L)
            durationMs = activePlayer.duration.coerceAtLeast(0L)
            delay(500)
        }
    }

    LaunchedEffect(autoRetrying) {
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

    // Derived track lists.
    val audioTracks = remember(tracks) {
        val result = mutableListOf<TrackOption>()
        tracks?.groups?.forEach { group ->
            if (group.type == C.TRACK_TYPE_AUDIO && group.isSupported) {
                for (i in 0 until group.length) {
                    val format = group.getTrackFormat(i)
                    val label = format.label?.takeIf { it.isNotBlank() }
                        ?: format.language?.takeIf { it.isNotBlank() }
                        ?: "Audio ${result.size + 1}"
                    result += TrackOption(group.getMediaTrackGroup(), i, label)
                }
            }
        }
        result
    }

    val textTracks = remember(tracks) {
        val result = mutableListOf<TrackOption>()
        tracks?.groups?.forEach { group ->
            if (group.type == C.TRACK_TYPE_TEXT && group.isSupported) {
                for (i in 0 until group.length) {
                    val format = group.getTrackFormat(i)
                    val label = format.label?.takeIf { it.isNotBlank() }
                        ?: format.language?.takeIf { it.isNotBlank() }
                        ?: "Subtitle ${result.size + 1}"
                    result += TrackOption(group.getMediaTrackGroup(), i, label)
                }
            }
        }
        result
    }

    fun isSelected(option: TrackOption): Boolean {
        val g = tracks?.groups?.firstOrNull { it.getMediaTrackGroup() == option.group } ?: return false
        return g.isTrackSelected(option.index)
    }

    val selectedAudioLabel = audioTracks.firstOrNull { isSelected(it) }?.label ?: "Auto"
    val selectedSubtitleLabel = textTracks.firstOrNull { isSelected(it) }?.label ?: "Off"

    fun selectAudio(option: TrackOption?) {
        val activePlayer = player ?: return
        val builder = activePlayer.trackSelectionParameters.buildUpon()
        builder.clearOverridesOfType(C.TRACK_TYPE_AUDIO)
        builder.setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
        if (option != null) {
            builder.setOverrideForType(TrackSelectionOverride(option.group, option.index))
        }
        activePlayer.trackSelectionParameters = builder.build()
        showAudioMenu = false
    }

    fun selectSubtitle(option: TrackOption?) {
        val activePlayer = player ?: return
        val builder = activePlayer.trackSelectionParameters.buildUpon()
        builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
        if (option == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            builder.setOverrideForType(TrackSelectionOverride(option.group, option.index))
        }
        activePlayer.trackSelectionParameters = builder.build()
        showSubtitleMenu = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { event: KeyEvent ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                controlsTick++
                if (showSubtitleMenu || showAudioMenu) {
                    when (event.key) {
                        Key.Back, Key.Escape -> {
                            showSubtitleMenu = false
                            showAudioMenu = false
                            true
                        }
                        else -> false
                    }
                } else {
                    when (event.key) {
                        Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight -> {
                            if (!showControls || !controlsFocused) {
                                showControls = true
                                runCatching { playPauseFocus.requestFocus() }
                                true
                            } else {
                                false
                            }
                        }
                        Key.DirectionCenter, Key.Enter, Key.Spacebar, Key.MediaPlayPause -> {
                            player?.let { it.playWhenReady = !it.playWhenReady }
                            showControls = true
                            runCatching { playPauseFocus.requestFocus() }
                            true
                        }
                        Key.MediaPlay -> {
                            player?.play()
                            true
                        }
                        Key.MediaPause -> {
                            player?.pause()
                            true
                        }
                        Key.MediaRewind -> {
                            player?.seekBack()
                            true
                        }
                        Key.MediaFastForward -> {
                            player?.seekForward()
                            true
                        }
                        else -> false
                    }
                }
            },
    ) {
        VideoPlayer(
            url = url,
            subtitles = subtitleState.tracks,
            subtitlesReady = subtitleState.isReady && resumeReady,
            token = container.tokenStorage.getToken(),
            startPositionMs = startPositionMs,
            modifier = Modifier.fillMaxSize(),
            onPlayerReady = { readyPlayer ->
                player = readyPlayer
                if (readyPlayer != null) {
                    playWhenReady = readyPlayer.playWhenReady
                    isBuffering = readyPlayer.playbackState == Player.STATE_BUFFERING
                    tracks = readyPlayer.currentTracks
                }
            },
            onPlaybackError = ::handlePlaybackError,
            onDisposePosition = { positionMs ->
                if (hash.isNotBlank() && positionMs > 0L) {
                    container.playbackProgress.checkpoint(ViewedEntry(hash, fileIndex, positionMs / 1_000.0))
                }
            },
            useController = false,
        )

        if (playbackError == null && (isBuffering || autoRetrying)) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(56.dp),
                    color = Color.White,
                    strokeWidth = 4.dp,
                )
                if (autoRetrying) {
                    Text(
                        text = "Retrying playback… (attempt $retryAttempt of $MAX_RETRY_ATTEMPTS)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                    )
                }
            }
        }

        playbackError?.let { message ->
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Error,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(40.dp),
                )
                Text(
                    text = "Playback failed",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.75f),
                    textAlign = TextAlign.Center,
                )
                TvOutlinedButton(
                    onClick = {
                        retryPositionMs = player?.currentPosition?.coerceAtLeast(0L) ?: startPositionMs
                        retryAttempt = 0
                        playbackError = null
                        autoRetrying = true
                    },
                    modifier = Modifier.focusRequester(errorFocus),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                ) {
                    PlayerControlLabel(AppIcons.Refresh, "Retry")
                }
                TvOutlinedButton(
                    onClick = onBack,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                ) {
                    PlayerControlLabel(AppIcons.Back, "Back to browse")
                }
            }
        }

        // Torrent stats overlay (top-left). Tied to the HUD so it disappears
        // together with the controls instead of lingering on screen.
        if (hash.isNotBlank() && showControls) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(24.dp),
                shape = RoundedCornerShape(16.dp),
                color = Color.Black.copy(alpha = 0.55f),
                contentColor = Color.White,
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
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
                        Text(
                            text = "Torrent",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.7f),
                        )
                    }
                    val s = stats
                    if (s != null) {
                        val downloaded = s.downloaded.takeIf { it > 0 } ?: 0L
                        val total = s.total.takeIf { it > 0 } ?: 0L
                        val progress = if (total > 0) percent(downloaded, total) else (s.progress * 100).toInt().coerceIn(0, 100)
                        Text(
                            text = "${s.state.replaceFirstChar { it.uppercase() }}  •  $progress%",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (total > 0) {
                            LinearProgressIndicator(
                                progress = { (progress / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .width(260.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(50)),
                                color = Color.White,
                                trackColor = Color.White.copy(alpha = 0.25f),
                            )
                        }
                        Text(
                            text = "Peers ${s.peers}  •  Seeds ${s.seeds}  •  ↓ ${speedText(s.downloadSpeedMbps)}  •  ↑ ${speedText(s.uploadSpeedMbps)}",
                            style = MaterialTheme.typography.labelMedium,
                        )
                        if (total > 0) {
                            Text(
                                text = "${formatBytes(downloaded)} / ${formatBytes(total)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.7f),
                            )
                        }
                    } else {
                        Text(
                            text = statsError ?: "Loading stats…",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.7f),
                        )
                    }
                    statsError?.let {
                        Text(text = it, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f))
                    }
                    s?.error?.takeIf { it.isNotBlank() }?.let {
                        Text(text = it, style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                }
            }
        }

        if (showControls && playbackError == null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Transparent,
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.82f),
                            ),
                        ),
                    ),
            ) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 24.dp)
                        .onFocusChanged { controlsFocused = it.hasFocus },
                    shape = RoundedCornerShape(24.dp),
                    color = Color.White.copy(alpha = 0.14f),
                    contentColor = Color.White,
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (durationMs > 0) {
                            Text(
                                text = "${formatClock(positionMs)} / ${formatClock(durationMs)}",
                                style = MaterialTheme.typography.labelLarge,
                            )
                            LinearProgressIndicator(
                                progress = { (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .width(560.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(50)),
                                color = Color.White,
                                trackColor = Color.White.copy(alpha = 0.25f),
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            TvOutlinedButton(
                                onClick = {
                                    val p = player ?: return@TvOutlinedButton
                                    p.playWhenReady = !p.playWhenReady
                                },
                                modifier = Modifier.focusRequester(playPauseFocus),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            ) {
                                PlayerControlLabel(
                                    icon = if (playWhenReady) AppIcons.Pause else AppIcons.Play,
                                    text = if (playWhenReady) "Pause" else "Play",
                                )
                            }
                            TvOutlinedButton(
                                onClick = { player?.seekBack() },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            ) {
                                PlayerControlLabel(AppIcons.FastRewind, "Rewind 10s")
                            }
                            TvOutlinedButton(
                                onClick = { player?.seekForward() },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            ) {
                                PlayerControlLabel(AppIcons.FastForward, "Forward 10s")
                            }
                            TvOutlinedButton(
                                onClick = { showSubtitleMenu = true; controlsTick++ },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            ) {
                                PlayerControlLabel(AppIcons.Subtitles, "Subs: $selectedSubtitleLabel")
                            }
                            TvOutlinedButton(
                                onClick = { showAudioMenu = true; controlsTick++ },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            ) {
                                PlayerControlLabel(AppIcons.Audio, "Audio: $selectedAudioLabel")
                            }
                        }
                    }
                }
            }
        }

        // Subtitle selection menu.
        if (showSubtitleMenu) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFF1E1E1E),
                    contentColor = Color.White,
                ) {
                    Column(
                        modifier = Modifier.widthIn(max = 560.dp).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(AppIcons.Subtitles, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                            Text("Subtitle track", style = MaterialTheme.typography.titleLarge, color = Color.White)
                        }
                        TvOutlinedButton(
                            onClick = { selectSubtitle(null) },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        ) {
                            PlayerControlLabel(
                                icon = if (selectedSubtitleLabel == "Off") AppIcons.Check else AppIcons.Subtitles,
                                text = "Off",
                            )
                        }
                        textTracks.forEach { opt ->
                            TvOutlinedButton(
                                onClick = { selectSubtitle(opt) },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            ) {
                                PlayerControlLabel(
                                    icon = if (isSelected(opt)) AppIcons.Check else AppIcons.Subtitles,
                                    text = opt.label,
                                )
                            }
                        }
                        if (textTracks.isEmpty()) {
                            Text(
                                "No subtitle tracks available",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.6f),
                            )
                        }
                        TvTextButton(
                            onClick = { showSubtitleMenu = false },
                            colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                        ) {
                            PlayerControlLabel(AppIcons.Close, "Close")
                        }
                    }
                }
            }
        }

        // Audio selection menu.
        if (showAudioMenu) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFF1E1E1E),
                    contentColor = Color.White,
                ) {
                    Column(
                        modifier = Modifier.widthIn(max = 560.dp).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(AppIcons.Audio, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                            Text("Audio track", style = MaterialTheme.typography.titleLarge, color = Color.White)
                        }
                        TvOutlinedButton(
                            onClick = { selectAudio(null) },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        ) {
                            PlayerControlLabel(
                                icon = if (selectedAudioLabel == "Auto") AppIcons.Check else AppIcons.Audio,
                                text = "Auto",
                            )
                        }
                        audioTracks.forEach { opt ->
                            TvOutlinedButton(
                                onClick = { selectAudio(opt) },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            ) {
                                PlayerControlLabel(
                                    icon = if (isSelected(opt)) AppIcons.Check else AppIcons.Audio,
                                    text = opt.label,
                                )
                            }
                        }
                        if (audioTracks.isEmpty()) {
                            Text(
                                "No audio tracks available",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.6f),
                            )
                        }
                        TvTextButton(
                            onClick = { showAudioMenu = false },
                            colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                        ) {
                            PlayerControlLabel(AppIcons.Close, "Close")
                        }
                    }
                }
            }
        }
    }

    // Focus the error action when playback fails, and return focus to the player
    // surface when it recovers, since the action button leaves the tree.
    LaunchedEffect(playbackError == null) {
        if (playbackError != null) {
            errorFocus.requestFocusWhenReady()
        } else {
            focusRequester.requestFocusWhenReady()
        }
    }
}

private fun formatClock(ms: Long): String {
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

private fun speedText(mbps: Double): String = formatSpeed(mbps)

private val PlayerButtonContentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
private val PlayerTextContentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)

@Composable
private fun PlayerControlLabel(icon: ImageVector, text: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(text)
    }
}

@Composable
private fun TvOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    content: @Composable RowScope.() -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 48.dp)
            .focusHighlight(shape = ButtonDefaults.shape, scaleFactor = 1.02f),
        contentPadding = PlayerButtonContentPadding,
        colors = colors,
        content = content,
    )
}

@Composable
private fun TvTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    content: @Composable RowScope.() -> Unit,
) {
    TextButton(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 48.dp)
            .focusHighlight(shape = ButtonDefaults.shape, borderWidth = 1.dp, scaleFactor = 1.02f),
        contentPadding = PlayerTextContentPadding,
        colors = colors,
        content = content,
    )
}
