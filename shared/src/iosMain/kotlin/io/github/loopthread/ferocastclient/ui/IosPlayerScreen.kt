@file:OptIn(ExperimentalForeignApi::class)

package io.github.loopthread.ferocastclient.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitViewController
import io.github.loopthread.ferocastclient.data.api.ApiException
import io.github.loopthread.ferocastclient.data.api.AppContainer
import io.github.loopthread.ferocastclient.data.model.SubtitleTrackInfo
import io.github.loopthread.ferocastclient.data.model.TorrentStats
import io.github.loopthread.ferocastclient.data.model.ViewedEntry
import io.github.loopthread.ferocastclient.data.model.parseSubtitleTracks
import io.github.loopthread.ferocastclient.ui.shared.AppIcons
import io.github.loopthread.ferocastclient.ui.shared.ExternalLinkDialog
import io.github.loopthread.ferocastclient.ui.shared.ExternalOpenFeedback
import io.github.loopthread.ferocastclient.ui.shared.PlayerStatsOverlay
import io.github.loopthread.ferocastclient.ui.shared.openExternalUrl
import io.github.loopthread.ferocastclient.ui.shared.rememberExternalOpenState
import io.github.loopthread.ferocastclient.util.SubtitleCue
import io.github.loopthread.ferocastclient.util.parseSubtitleCues
import io.github.loopthread.ferocastclient.util.textAt
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.AVPlayerItemStatusFailed
import platform.AVFoundation.AVPlayerItemStatusReadyToPlay
import platform.AVFoundation.currentItem
import platform.AVFoundation.currentTime
import platform.AVFoundation.error
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVFoundation.seekToTime
import platform.AVFoundation.status
import platform.AVKit.AVPlayerViewController
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidEnterBackgroundNotification

private const val MAX_RETRY_ATTEMPTS = 3

/** AVPlayer-backed stream playback with authenticated subtitles, resume, and durable checkpoints. */
@Composable
fun IosPlayerScreen(
    container: AppContainer,
    hash: String,
    fileIndex: Int,
    onBack: () -> Unit,
) {
    val api = container.api
    val url = remember(hash, fileIndex) { api.streamUrl(hash, fileIndex) }
    val player = remember(url) { NSURL.URLWithString(url)?.let { AVPlayer(uRL = it) } }
    var stats by remember { mutableStateOf<TorrentStats?>(null) }
    var statsError by remember { mutableStateOf<String?>(null) }
    var error by remember(url) { mutableStateOf<String?>(null) }
    var retryAttempt by remember(url) { mutableIntStateOf(0) }
    var retrying by remember(url) { mutableStateOf(false) }
    var retryPosition by remember(url) { mutableDoubleStateOf(0.0) }
    var pendingSeek by remember(url) { mutableStateOf<Double?>(null) }
    var positionSeconds by remember(url) { mutableDoubleStateOf(0.0) }
    var startPositionMs by remember(hash, fileIndex) { mutableLongStateOf(0L) }
    var resumeReady by remember(hash, fileIndex) { mutableStateOf(false) }
    var playbackStarted by remember(url) { mutableStateOf(false) }
    val externalOpen = rememberExternalOpenState(
        opener = ::openExternalUrl,
        streamUrlMinter = { streamHash, fileId -> api.mintStreamUrl(streamHash, fileId) },
    )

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
        if (selectedTrack == null || tracks.none { it.index == selectedTrack }) selectedTrack = tracks.firstOrNull()?.index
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
    val subtitleText = remember(cues, positionSeconds) { cues.textAt(positionSeconds) }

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
        resumeReady = true
    }

    fun startPlayback(position: Double) {
        val activePlayer = player ?: return
        pendingSeek = position
        error = null
        playbackStarted = true
        NSURL.URLWithString(url)?.let {
            activePlayer.replaceCurrentItemWithPlayerItem(AVPlayerItem(uRL = it))
            activePlayer.play()
        }
    }

    // Preflight through Ktor so an expired stream credential follows the shared 401 path.
    LaunchedEffect(player, resumeReady) {
        if (!resumeReady || player == null) return@LaunchedEffect
        try {
            api.checkStreamAccess(hash, fileIndex)
            startPlayback(startPositionMs / 1_000.0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.status == 401) error = "Your session has expired. Please sign in again."
            else error = e.message
        } catch (_: Exception) {
            error = "Could not open this stream. Check the server connection and retry."
        }
    }

    DisposableEffect(player) {
        UIApplication.sharedApplication.idleTimerDisabled = true
        val notificationCenter = NSNotificationCenter.defaultCenter
        val backgroundObserver = notificationCenter.addObserverForName(
            UIApplicationDidEnterBackgroundNotification,
            null,
            NSOperationQueue.mainQueue,
        ) { _ ->
            player?.let { activePlayer ->
                val seconds = CMTimeGetSeconds(activePlayer.currentTime())
                if (hash.isNotBlank() && seconds.isFinite() && seconds > 0.0) {
                    container.playbackProgress.checkpoint(ViewedEntry(hash, fileIndex, seconds))
                }
            }
        }
        onDispose {
            notificationCenter.removeObserver(backgroundObserver)
            UIApplication.sharedApplication.idleTimerDisabled = false
            player?.let { activePlayer ->
                val seconds = CMTimeGetSeconds(activePlayer.currentTime())
                activePlayer.pause()
                activePlayer.replaceCurrentItemWithPlayerItem(null)
                if (hash.isNotBlank() && seconds.isFinite() && seconds > 0.0) {
                    container.playbackProgress.checkpoint(ViewedEntry(hash, fileIndex, seconds))
                }
            }
        }
    }

    LaunchedEffect(hash) {
        while (hash.isNotEmpty()) {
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

    LaunchedEffect(player) {
        val activePlayer = player ?: return@LaunchedEffect
        var ticks = 0
        while (true) {
            if (playbackStarted) {
                val item = activePlayer.currentItem
                val seconds = CMTimeGetSeconds(activePlayer.currentTime())
                if (seconds.isFinite() && seconds >= 0.0) positionSeconds = seconds
                if (item?.status == AVPlayerItemStatusReadyToPlay) {
                    pendingSeek?.let { seek ->
                        activePlayer.seekToTime(CMTimeMakeWithSeconds(seek, 1_000_000))
                        pendingSeek = null
                    }
                    retryAttempt = 0
                    retrying = false
                    error = null
                } else if (item?.status == AVPlayerItemStatusFailed && !retrying) {
                    retryPosition = if (seconds.isFinite() && seconds > 0.0) seconds else startPositionMs / 1_000.0
                    val streamFailure = runCatching { api.checkStreamAccess(hash, fileIndex) }.exceptionOrNull()
                    if (streamFailure is ApiException && streamFailure.status == 401) {
                        error = "Your session has expired. Please sign in again."
                    } else if (retryAttempt < MAX_RETRY_ATTEMPTS) {
                        retryAttempt++
                        retrying = true
                        delay(2_000)
                        startPlayback(retryPosition)
                        retrying = false
                    } else {
                        error = item.error?.localizedDescription ?: "Playback failed"
                    }
                }
                ticks++
                if (ticks % 40 == 0 && hash.isNotBlank() && seconds.isFinite() && seconds > 0.0) {
                    container.playbackProgress.record(ViewedEntry(hash, fileIndex, seconds))
                }
            }
            delay(250)
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (player != null) {
            UIKitViewController(
                factory = { AVPlayerViewController().also { it.player = player } },
                update = { it.player = player },
                modifier = Modifier.fillMaxSize(),
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(onClick = onBack) {
                Icon(AppIcons.Back, contentDescription = null, tint = Color.White)
                Spacer(Modifier.width(4.dp))
                Text("Back", color = Color.White)
            }
            if (hash.isNotEmpty()) PlayerStatsOverlay(stats = stats, error = statsError)
            if (tracks.isNotEmpty()) {
                val options = listOf<Int?>(null) + tracks.map { it.index }
                TextButton(onClick = {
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

        subtitleText?.let { text ->
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                contentColor = Color.White,
                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 24.dp, vertical = 96.dp),
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

        Column(
            modifier = Modifier.align(Alignment.Center).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (retrying) {
                CircularProgressIndicator(color = Color.White)
                Text(
                    "Retrying playback… (attempt $retryAttempt of $MAX_RETRY_ATTEMPTS)",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            (error ?: if (player == null) "This stream URL is not valid." else null)?.let { message ->
                Icon(
                    imageVector = AppIcons.Error,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(32.dp),
                )
                Text(message, color = Color.White, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                if (player != null) {
                    Button(onClick = {
                        retryAttempt = 0
                        retryPosition = positionSeconds
                        startPlayback(retryPosition)
                    }) {
                        Icon(AppIcons.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Retry")
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(16.dp),
            horizontalAlignment = Alignment.End,
        ) {
            TextButton(onClick = { externalOpen.onStreamRequest(hash, fileIndex) }) {
                Icon(AppIcons.OpenExternal, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Open externally", color = Color.White)
            }
            ExternalOpenFeedback(externalOpen)
        }
    }

    ExternalLinkDialog(externalOpen)
}
