package dev.segually.websim.platform

import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import dev.segually.websim.data.Anomalies
import kotlinx.coroutines.delay

/**
 * Comment videos through ExoPlayer on a [TextureView]; looped, like the site's `<video loop>`. A texture is composited with the
 * rest of the UI, so a video inside a scrolling list moves with it; the platform `VideoView` (a SurfaceView) lags the list and
 * flashes while it scrolls. ExoPlayer (rather than the platform MediaPlayer) is what plays the formats and servers that
 * MediaPlayer refuses ("Can't play this video here").
 */
object AndroidVideoSurface : VideoSurface {
    @Composable
    override fun Render(url: String, state: VideoState, modifier: Modifier) {
        val ctx = LocalContext.current
        val player = remember(url) {
            ExoPlayer.Builder(ctx).build().apply {
                setMediaItem(MediaItem.fromUri(url))
                repeatMode = Player.REPEAT_MODE_ONE
                playWhenReady = false
                addListener(object : Player.Listener {
                    override fun onVideoSizeChanged(size: VideoSize) {
                        if (size.width > 0 && size.height > 0) state.aspect = size.width * size.pixelWidthHeightRatio / size.height
                    }
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_READY && duration > 0) state.duration = duration / 1000f
                    }
                    override fun onPlayerError(error: PlaybackException) {
                        Anomalies.report("video", "couldn't play ${url.substringBefore('?')}: ${error.errorCodeName} (${error.cause?.message ?: error.message})")
                        state.failed = true
                    }
                })
                prepare() // the first frame shows while paused
            }
        }
        AndroidView(modifier = modifier, factory = { c -> TextureView(c).also { player.setVideoTextureView(it) } })
        fun volume() { player.volume = if (state.muted) 0f else state.volume }
        LaunchedEffect(player, state.playing) { player.playWhenReady = state.playing }
        LaunchedEffect(player, state.muted, state.volume) { volume() }
        LaunchedEffect(player, state.seekTo) { state.seekTo?.let { s -> player.seekTo((s * 1000).toLong()); state.seekTo = null } }
        LaunchedEffect(player, state.playing) { while (state.playing) { if (state.seekTo == null) state.position = player.currentPosition / 1000f; delay(200) } }
        DisposableEffect(player) { onDispose { player.clearVideoTextureView(null); player.release() } }
    }
}
