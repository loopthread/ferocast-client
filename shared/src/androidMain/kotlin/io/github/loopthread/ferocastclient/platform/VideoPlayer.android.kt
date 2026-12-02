package io.github.loopthread.ferocastclient.platform

import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

data class SubtitleTrack(
    val url: String,
    val label: String,
    val language: String? = null,
)

data class SubtitleLoadState(
    val tracks: List<SubtitleTrack> = emptyList(),
    val isReady: Boolean = false,
)

@Composable
fun VideoPlayer(
    url: String,
    modifier: Modifier,
    subtitles: List<SubtitleTrack> = emptyList(),
    subtitlesReady: Boolean = true,
    token: String? = null,
    startPositionMs: Long = 0L,
    onPlayerReady: (Player?) -> Unit = {},
    onPlaybackError: (PlaybackException) -> Unit = {},
    onDisposePosition: (Long) -> Unit = {},
    useController: Boolean = true,
    onControllerVisibilityChanged: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // User intent is distinct from isPlaying: buffering must not turn playback off.
    var playWhenReady by rememberSaveable(url) { mutableStateOf(true) }
    var position by rememberSaveable(url) { mutableLongStateOf(startPositionMs.coerceAtLeast(0L)) }
    var appliedStartPosition by remember(url) { mutableStateOf(false) }

    fun buildMediaItem(): MediaItem = MediaItem.Builder()
        .setUri(url)
        .setSubtitleConfigurations(
            subtitles.map { sub ->
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                    .setMimeType(MimeTypes.TEXT_VTT)
                    .setLabel(sub.label)
                    .setLanguage(sub.language)
                    .build()
            }
        )
        .build()

    // Subtitles arriving from the server never recreate the player. URL/token identity does.
    val player = remember(url, token) {
        val dataSourceFactory = DefaultHttpDataSource.Factory().apply {
            if (!token.isNullOrBlank()) setDefaultRequestProperties(mapOf("Authorization" to "Bearer $token"))
            // The server can take a while to restore a torrent and open a stream before it
            // writes response headers (on-demand downloads, metadata init, stream slots).
            // Media3's 8s default read timeout aborts those requests; the web player has no
            // such deadline, so give the TV the same patience.
            setConnectTimeoutMs(15_000)
            setReadTimeoutMs(45_000)
        }
        val renderersFactory = DefaultRenderersFactory(context).apply {
            setEnableDecoderFallback(true)
        }
        ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
            .apply {
                addListener(object : Player.Listener {
                    override fun onPlayWhenReadyChanged(ready: Boolean, reason: Int) {
                        playWhenReady = ready
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        onPlaybackError(error)
                    }
                })
            }
    }

    LaunchedEffect(player, subtitlesReady, subtitles) {
        if (!subtitlesReady) return@LaunchedEffect
        val resumeAt = if (appliedStartPosition) position else startPositionMs.coerceAtLeast(0L)
        position = resumeAt
        player.setMediaItem(buildMediaItem(), resumeAt)
        player.playWhenReady = playWhenReady
        appliedStartPosition = true
        // Listener is installed before prepare, including synchronous prepare failures.
        player.prepare()
    }

    LaunchedEffect(player, startPositionMs) {
        if (appliedStartPosition && startPositionMs > 0L && player.currentPosition <= 0L) {
            player.seekTo(startPositionMs)
        }
    }

    LaunchedEffect(player) {
        onPlayerReady(player)
        while (true) {
            player.currentPosition.takeIf { it >= 0L }?.let { position = it }
            delay(500)
        }
    }

    DisposableEffect(player, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                player.currentPosition.takeIf { it >= 0L }?.let {
                    position = it
                    onDisposePosition(it)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player.currentPosition.takeIf { it >= 0L }?.let {
                position = it
                onDisposePosition(it)
            }
            playWhenReady = player.playWhenReady
            onPlayerReady(null)
            player.release()
        }
    }

    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                this.player = player
                this.useController = useController
                setShowSubtitleButton(true)
                setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { visibility ->
                    onControllerVisibilityChanged(visibility == View.VISIBLE)
                })
            }
        },
        update = { view ->
            view.player = player
            view.useController = useController
        },
        modifier = modifier,
    )
}
