package dev.segually.websim.platform

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay

/**
 * Comment videos through [MediaPlayer] on a [TextureView]; looped, like the site's `<video loop>`. A texture is composited with the
 * rest of the UI, so a video inside a scrolling list moves with it; the platform `VideoView` (a SurfaceView) lags the list and
 * flashes while it scrolls.
 */
object AndroidVideoSurface : VideoSurface {
    private class Holder { var player: MediaPlayer? = null; var prepared = false; var surface: Surface? = null }

    @Composable
    override fun Render(url: String, state: VideoState, modifier: Modifier) {
        val h = remember(url) { Holder() }
        fun apply() {
            val mp = h.player ?: return
            if (!h.prepared) return
            val v = if (state.muted) 0f else state.volume
            runCatching { mp.setVolume(v, v) }
        }
        AndroidView(modifier = modifier, factory = { ctx: Context ->
            TextureView(ctx).also { tv ->
                tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, hh: Int) {
                        val surface = Surface(st).also { h.surface = it }
                        val mp = MediaPlayer().also { h.player = it }
                        runCatching {
                            mp.setSurface(surface)
                            mp.setDataSource(ctx, Uri.parse(url))
                            mp.isLooping = true
                            mp.setOnPreparedListener { p ->
                                h.prepared = true
                                state.duration = p.duration / 1000f
                                if (p.videoWidth > 0 && p.videoHeight > 0) state.aspect = p.videoWidth.toFloat() / p.videoHeight
                                apply()
                                p.seekTo(1) // show the first frame while paused
                                if (state.playing) p.start()
                            }
                            mp.setOnErrorListener { _, _, _ -> state.failed = true; true }
                            mp.prepareAsync()
                        }.onFailure { state.failed = true }
                    }
                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, hh: Int) {}
                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        h.player?.let { runCatching { it.stop() }; it.release() }; h.player = null; h.prepared = false
                        h.surface?.release(); h.surface = null
                        return true
                    }
                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                }
            }
        })
        LaunchedEffect(state.playing, h.prepared) { h.player?.let { if (h.prepared) { if (state.playing) it.start() else if (it.isPlaying) it.pause() } } }
        LaunchedEffect(state.muted, state.volume) { apply() }
        LaunchedEffect(state.seekTo) { state.seekTo?.let { s -> if (h.prepared) h.player?.seekTo((s * 1000).toInt()); state.seekTo = null } }
        LaunchedEffect(state.playing) { while (state.playing) { h.player?.let { if (h.prepared && state.seekTo == null) state.position = it.currentPosition / 1000f }; delay(200) } }
        DisposableEffect(url) { onDispose { h.player?.let { runCatching { it.stop() }; it.release() }; h.player = null; h.prepared = false } }
    }
}
