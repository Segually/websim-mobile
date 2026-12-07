package dev.segually.websim.platform

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay

/** Comment videos through the platform [VideoView]; looped, like the site's `<video loop>`. */
object AndroidVideoSurface : VideoSurface {
    @Composable
    override fun Render(url: String, state: VideoState, modifier: Modifier) {
        val holder = remember(url) { arrayOfNulls<MediaPlayer>(1) }
        var view: VideoView? = null
        AndroidView(modifier = modifier, factory = { ctx: Context ->
            VideoView(ctx).also { v ->
                view = v
                v.setOnPreparedListener { mp ->
                    holder[0] = mp
                    mp.isLooping = true
                    state.duration = mp.duration / 1000f
                    if (mp.videoWidth > 0 && mp.videoHeight > 0) state.aspect = mp.videoWidth.toFloat() / mp.videoHeight
                    mp.setVolume(if (state.muted) 0f else state.volume, if (state.muted) 0f else state.volume)
                    mp.seekTo(1) // show the first frame while paused
                    if (state.playing) v.start()
                }
                v.setOnErrorListener { _, _, _ -> state.failed = true; true }
                v.setVideoURI(Uri.parse(url))
            }
        })
        LaunchedEffect(state.playing) { view?.let { if (state.playing) it.start() else if (it.isPlaying) it.pause() } }
        LaunchedEffect(state.muted, state.volume) { val v = if (state.muted) 0f else state.volume; holder[0]?.setVolume(v, v) }
        LaunchedEffect(state.seekTo) { state.seekTo?.let { view?.seekTo((it * 1000).toInt()); state.seekTo = null } }
        LaunchedEffect(state.playing) { while (state.playing) { view?.let { if (state.seekTo == null) state.position = it.currentPosition / 1000f }; delay(200) } }
        DisposableEffect(url) { onDispose { view?.stopPlayback() } }
    }
}
