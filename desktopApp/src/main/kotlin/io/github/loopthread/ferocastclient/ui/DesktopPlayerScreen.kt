package io.github.loopthread.ferocastclient.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.loopthread.ferocastclient.data.api.ApiException
import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.model.SubtitleTrackInfo
import io.github.loopthread.ferocastclient.data.model.TorrentStats
import io.github.loopthread.ferocastclient.data.model.ViewedEntry
import io.github.loopthread.ferocastclient.data.model.parseSubtitleTracks
import io.github.loopthread.ferocastclient.platform.openUrl
import io.github.loopthread.ferocastclient.player.LibMpvPlayer
import io.github.loopthread.ferocastclient.player.MpvEvent
import io.github.loopthread.ferocastclient.player.MpvPlaybackState
import io.github.loopthread.ferocastclient.player.MpvVideoFrame
import io.github.loopthread.ferocastclient.ui.shared.AppIcons
import io.github.loopthread.ferocastclient.ui.shared.PlayerStatsOverlay
import io.github.loopthread.ferocastclient.util.SubtitleCue
import io.github.loopthread.ferocastclient.util.parseSubtitleCues
import io.github.loopthread.ferocastclient.util.textAt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image as SkiaImage
import org.jetbrains.skia.ImageInfo
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.min

private const val MAX_RENDER_WIDTH = 1920
private const val MAX_RENDER_HEIGHT = 1080
private const val FRAME_INTERVAL_MS = 16L
private const val STATE_POLL_MS = 200L
private const val END_FILE_REASON_ERROR = 4

@Composable
fun DesktopPlayerScreen(
    container: AppContainer,
    hash: String,
    fileIndex: Int,
    onBack: () -> Unit,
    isFullscreen: Boolean = false,
    onToggleFullscreen: (() -> Unit)? = null,
) {
    val api = container.api
    val url = remember(hash, fileIndex) { api.streamUrl(hash, fileIndex) }
    val playerResult = remember(url) { runCatching { LibMpvPlayer() } }
    val player = playerResult.getOrNull()

    var error by remember(url) {
        mutableStateOf(playerResult.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName })
    }
    var playback by remember(url) { mutableStateOf(MpvPlaybackState()) }
    var videoFrame by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    var isLoaded by remember(url) { mutableStateOf(false) }
    var lastErrorPosition by remember(url) { mutableDoubleStateOf(0.0) }

    var startPositionMs by remember(hash, fileIndex) { mutableLongStateOf(0L) }
    var requestedStartSeconds by remember(url) { mutableDoubleStateOf(0.0) }
    var resumeReady by remember(hash, fileIndex) { mutableStateOf(false) }
    var loadGeneration by remember(url) { mutableIntStateOf(0) }

    var stats by remember(hash) { mutableStateOf<TorrentStats?>(null) }
    var statsError by remember(hash) { mutableStateOf<String?>(null) }
    var externalMessage by remember(url) { mutableStateOf<String?>(null) }

    var scrubbing by remember(url) { mutableStateOf(false) }
    var scrubPosition by remember(url) { mutableDoubleStateOf(0.0) }

    val renderSize = remember(url) { AtomicReference(IntSize(1280, 720)) }
    val focusRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val latestPlayback by rememberUpdatedState(playback)

    val tracks by produceState(initialValue = emptyList<SubtitleTrackInfo>(), container, hash, fileIndex) {
        if (hash.isBlank()) return@produceState
        value = try {
            parseSubtitleTracks(container.api.listSubtitles(hash, fileIndex))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }
    var selectedTrack by remember(hash, fileIndex) { mutableStateOf<Int?>(null) }
    LaunchedEffect(tracks) {
        if (selectedTrack == null || tracks.none { it.index == selectedTrack }) {
            selectedTrack = tracks.firstOrNull()?.index
        }
    }
    val cues by produceState(initialValue = emptyList<SubtitleCue>(), container, hash, fileIndex, selectedTrack) {
        val track = selectedTrack
        if (track == null || hash.isBlank()) {
            value = emptyList()
            return@produceState
        }
        value = try {
            parseSubtitleCues(container.api.getSubtitleTrack(hash, fileIndex, track))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }
    val subtitleText = remember(cues, playback.positionSeconds) { cues.textAt(playback.positionSeconds) }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    LaunchedEffect(hash, fileIndex) {
        if (hash.isNotBlank()) {
            try {
                withTimeout(3_000) { api.listViewed(hash) }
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
        requestedStartSeconds = startPositionMs / 1_000.0
        resumeReady = true
    }

    LaunchedEffect(player, resumeReady, loadGeneration) {
        val activePlayer = player ?: return@LaunchedEffect
        if (!resumeReady) return@LaunchedEffect
        error = null
        isLoaded = false
        try {
            withContext(Dispatchers.IO) { api.checkStreamAccess(hash, fileIndex) }
            activePlayer.load(url, requestedStartSeconds)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            error = if (e.status == 401) "Your session has expired. Please sign in again." else (e.message ?: "Could not open this stream.")
        } catch (_: Exception) {
            error = "Could not open this stream. Check the server connection and retry."
        }
    }

    LaunchedEffect(player) {
        val activePlayer = player ?: return@LaunchedEffect
        while (isActive) {
            val events = withContext(Dispatchers.Default) { activePlayer.drainEvents() }
            for (event in events) {
                when (event) {
                    MpvEvent.FileLoaded -> {
                        if (error == null) isLoaded = true
                    }
                    is MpvEvent.EndFile -> {
                        if (event.reason == END_FILE_REASON_ERROR) {
                            lastErrorPosition = latestPlayback.positionSeconds
                            error = event.message?.let { "Playback failed: $it" } ?: "Playback failed."
                        }
                    }
                }
            }
            val snapshot = withContext(Dispatchers.Default) { activePlayer.snapshot() }
            playback = snapshot
            if (snapshot.durationSeconds > 0.0) isLoaded = true
            delay(STATE_POLL_MS)
        }
    }

    LaunchedEffect(player) {
        val activePlayer = player ?: return@LaunchedEffect
        withContext(Dispatchers.Default) {
            while (isActive) {
                val request = renderSize.get()
                val (width, height) = fitRenderSize(request.width, request.height)
                if (width > 0 && height > 0) {
                    try {
                        val frame = activePlayer.renderFrame(width, height)
                        if (frame != null) {
                            val bitmap = frame.toImageBitmap()
                            withContext(Dispatchers.Main.immediate) { videoFrame = bitmap }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        withContext(Dispatchers.Main.immediate) {
                            if (error == null) error = e.message ?: "Video rendering failed."
                        }
                        break
                    }
                }
                delay(FRAME_INTERVAL_MS)
            }
        }
    }

    LaunchedEffect(hash) {
        if (hash.isBlank()) return@LaunchedEffect
        while (isActive) {
            try {
                stats = api.torrentStats(hash)
                statsError = null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                statsError = "Stats unavailable — retrying"
            }
            delay(4_000)
        }
    }

    LaunchedEffect(player, hash, fileIndex) {
        if (player == null) return@LaunchedEffect
        while (isActive) {
            delay(10_000)
            val position = latestPlayback.positionSeconds
            if (hash.isNotBlank() && position > 0.0) {
                try {
                    container.playbackProgress.record(ViewedEntry(hash, fileIndex, position))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // The progress store queues failures locally.
                }
            }
        }
    }

    DisposableEffect(player) {
        onDispose {
            val position = latestPlayback.positionSeconds
            if (hash.isNotBlank() && position > 0.0) {
                container.playbackProgress.checkpoint(ViewedEntry(hash, fileIndex, position))
            }
            player?.close()
        }
    }

    fun togglePlayback() {
        val activePlayer = player ?: return
        if (playback.eofReached) activePlayer.replay() else activePlayer.setPaused(!playback.paused)
    }

    fun retryPlayback() {
        if (player == null) return
        requestedStartSeconds = if (lastErrorPosition > 0.0) lastErrorPosition else startPositionMs / 1_000.0
        loadGeneration++
    }

    fun openExternally() {
        if (hash.isBlank()) return
        externalMessage = null
        scope.launch {
            try {
                val link = container.api.mintStreamUrl(hash, fileIndex)
                if (!openUrl(link)) externalMessage = "No application is available to open the stream link."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                externalMessage = "Could not create a stream link. Check the connection and retry."
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onSizeChanged { renderSize.set(it) }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Spacebar -> {
                        togglePlayback()
                        true
                    }
                    Key.DirectionLeft -> {
                        player?.seekBy(-10.0)
                        true
                    }
                    Key.DirectionRight -> {
                        player?.seekBy(10.0)
                        true
                    }
                    Key.DirectionUp -> {
                        player?.setVolume((playback.volume + 5.0).coerceAtMost(100.0))
                        true
                    }
                    Key.DirectionDown -> {
                        player?.setVolume((playback.volume - 5.0).coerceAtLeast(0.0))
                        true
                    }
                    Key.M -> {
                        player?.setMuted(!playback.muted)
                        true
                    }
                    else -> false
                }
            },
    ) {
        videoFrame?.let { bitmap ->
            Image(
                bitmap = bitmap,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        }

        if (player != null && error == null && (!isLoaded || playback.buffering)) {
            Box(modifier = Modifier.align(Alignment.Center), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White)
            }
        }

        if (error == null) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onBack) {
                        Icon(AppIcons.Back, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Back", color = Color.White)
                    }
                    if (tracks.isNotEmpty()) {
                        TextButton(onClick = {
                            val options = listOf<Int?>(null) + tracks.map { it.index }
                            val currentIndex = options.indexOf(selectedTrack)
                            selectedTrack = options[(currentIndex + 1) % options.size]
                        }) {
                            val label = tracks.firstOrNull { it.index == selectedTrack }?.label ?: "Off"
                            Icon(AppIcons.Subtitles, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Subs: $label", color = Color.White)
                        }
                    }
                }
                if (hash.isNotBlank()) {
                    PlayerStatsOverlay(stats = stats, error = statsError)
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = ::openExternally) {
                    Icon(AppIcons.OpenExternal, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Open externally", color = Color.White)
                }
            }

            subtitleText?.let { text ->
                Surface(
                    color = Color.Black.copy(alpha = 0.72f),
                    contentColor = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 24.dp, vertical = 116.dp),
                ) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }

        if (error != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 460.dp)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Error,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(36.dp),
                    )
                    Text("Playback failed", color = Color.White, style = MaterialTheme.typography.titleLarge)
                    Text(
                        error.orEmpty(),
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(onClick = onBack) {
                            Text("Back", color = Color.White)
                        }
                        if (player != null) {
                            Button(onClick = ::retryPlayback) {
                                Icon(AppIcons.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Retry")
                            }
                        }
                        Button(onClick = ::openExternally) {
                            Icon(AppIcons.OpenExternal, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open externally")
                        }
                    }
                }
            }
        }

        if (error == null) {
            val duration = playback.durationSeconds
            val shownPosition = if (scrubbing) scrubPosition else playback.positionSeconds
            val sliderMax = duration.coerceAtLeast(1.0)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)),
                        ),
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(formatTime(shownPosition), color = Color.White, style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = shownPosition.coerceIn(0.0, sliderMax).toFloat(),
                        onValueChange = {
                            scrubbing = true
                            scrubPosition = it.toDouble()
                        },
                        onValueChangeFinished = {
                            val target = scrubPosition
                            scrubbing = false
                            player?.seekTo(target)
                        },
                        valueRange = 0f..sliderMax.toFloat(),
                        enabled = duration > 0.0 && player != null,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.White,
                            inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                            disabledThumbColor = Color.White.copy(alpha = 0.5f),
                            disabledActiveTrackColor = Color.White.copy(alpha = 0.4f),
                            disabledInactiveTrackColor = Color.White.copy(alpha = 0.2f),
                        ),
                    )
                    Text(formatTime(duration), color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(
                        onClick = { player?.seekBy(-10.0) },
                        enabled = player != null && isLoaded,
                        colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White),
                    ) {
                        Icon(AppIcons.FastRewind, contentDescription = "Rewind 10 seconds")
                    }
                    IconButton(
                        onClick = ::togglePlayback,
                        enabled = player != null && isLoaded,
                        colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White),
                    ) {
                        if (playback.eofReached) {
                            Icon(AppIcons.Refresh, contentDescription = "Replay")
                        } else if (playback.paused) {
                            Icon(AppIcons.Play, contentDescription = "Play")
                        } else {
                            Icon(AppIcons.Pause, contentDescription = "Pause")
                        }
                    }
                    IconButton(
                        onClick = { player?.seekBy(10.0) },
                        enabled = player != null && isLoaded,
                        colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White),
                    ) {
                        Icon(AppIcons.FastForward, contentDescription = "Forward 10 seconds")
                    }
                    Spacer(Modifier.weight(1f))
                    onToggleFullscreen?.let { toggleFullscreen ->
                        IconButton(
                            onClick = toggleFullscreen,
                            colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White),
                        ) {
                            Icon(
                                if (isFullscreen) AppIcons.FullscreenExit else AppIcons.Fullscreen,
                                contentDescription = if (isFullscreen) "Exit fullscreen" else "Fullscreen",
                            )
                        }
                    }
                    IconButton(
                        onClick = { player?.setMuted(!playback.muted) },
                        enabled = player != null,
                        colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White),
                    ) {
                        Icon(
                            if (playback.muted) AppIcons.VisibilityOff else AppIcons.Audio,
                            contentDescription = if (playback.muted) "Unmute" else "Mute",
                        )
                    }
                    Slider(
                        value = playback.volume.toFloat().coerceIn(0f, 100f),
                        onValueChange = { player?.setVolume(it.toDouble()) },
                        valueRange = 0f..100f,
                        enabled = player != null,
                        modifier = Modifier.width(120.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.White,
                            inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                            disabledThumbColor = Color.White.copy(alpha = 0.5f),
                            disabledActiveTrackColor = Color.White.copy(alpha = 0.4f),
                            disabledInactiveTrackColor = Color.White.copy(alpha = 0.2f),
                        ),
                    )
                }
            }
        }

        externalMessage?.let { message ->
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 64.dp, start = 24.dp, end = 24.dp),
                shape = RoundedCornerShape(8.dp),
                color = Color.Black.copy(alpha = 0.75f),
                contentColor = Color.White,
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

private fun fitRenderSize(width: Int, height: Int): Pair<Int, Int> {
    if (width <= 0 || height <= 0) return 0 to 0
    val scale = min(1.0, min(MAX_RENDER_WIDTH.toDouble() / width, MAX_RENDER_HEIGHT.toDouble() / height))
    return maxOf(2, (width * scale).toInt()) to maxOf(2, (height * scale).toInt())
}

private fun MpvVideoFrame.toImageBitmap(): ImageBitmap {
    val info = ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.OPAQUE)
    return SkiaImage.makeRaster(info, pixels, stride).toComposeImageBitmap()
}

private fun formatTime(seconds: Double): String {
    if (!seconds.isFinite() || seconds < 0.0) return "0:00"
    val total = seconds.toLong()
    val hours = total / 3_600
    val minutes = (total % 3_600) / 60
    val remaining = total % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, remaining)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, remaining)
    }
}
