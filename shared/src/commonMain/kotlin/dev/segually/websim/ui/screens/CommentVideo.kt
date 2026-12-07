package dev.segually.websim.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.composables.icons.lucide.Download
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Maximize
import com.composables.icons.lucide.Minimize
import com.composables.icons.lucide.Pause
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Volume2
import com.composables.icons.lucide.VolumeX
import com.composables.icons.lucide.X
import dev.segually.websim.data.AppServices
import dev.segually.websim.platform.VideoState
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.components.tapNoRipple
import kotlinx.coroutines.delay

/** Only one comment video plays at a time (the site's `qJ` atom). */
private object ActiveVideo { var url by mutableStateOf<String?>(null) }

/** The site's `HJ`: looped video, ≤300 high, play/seek/volume/mute/fullscreen along the bottom and download top-right. */
@Composable
internal fun CommentVideo(url: String, services: AppServices) {
    val surface = services.api.platform.videoSurface
    val state = remember(url) { VideoState() }
    var fullscreen by remember { mutableStateOf(false) }
    // Another video started: pause this one.
    if (state.playing && ActiveVideo.url != url) state.playing = false
    if (!fullscreen) Player(url, services, state, surface, false) { fullscreen = true }
    else {
        Box(Modifier.heightIn(max = 300.dp).aspectRatio(state.aspect ?: (9 / 16f), matchHeightConstraintsFirst = true).background(Color.Black))
        Dialog(onDismissRequest = { fullscreen = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.8f)), contentAlignment = Alignment.Center) {
                Player(url, services, state, surface, true) { fullscreen = false }
                Box(Modifier.align(Alignment.TopEnd).padding(16.dp).size(36.dp).clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.5f)).tapNoRipple { fullscreen = false }, contentAlignment = Alignment.Center) { LucideIcon(Lucide.X, 20.dp, Color.White) }
            }
        }
    }
}

/** True while another full-screen layer is drawn over this one: native video panels would show through it. */
val LocalVideoCovered = androidx.compose.runtime.compositionLocalOf { false }

@Composable
private fun Player(url: String, services: AppServices, state: VideoState, surface: dev.segually.websim.platform.VideoSurface?, full: Boolean, onFullscreen: () -> Unit) {
    var hover by remember { mutableStateOf(false) }
    var lastTouch by remember { mutableStateOf(0L) }
    var now by remember { mutableStateOf(0L) }
    LaunchedEffect(lastTouch) { if (lastTouch != 0L) { now = lastTouch; delay(3000); now = lastTouch + 1 } }
    val touched = lastTouch != 0L && now == lastTouch
    val show = !state.playing || hover || touched
    fun toggle() {
        if (state.playing) { state.playing = false; if (ActiveVideo.url == url) ActiveVideo.url = null }
        else { ActiveVideo.url = url; state.muted = false; state.playing = true }
    }
    val ratio = state.aspect ?: (9 / 16f)
    val shape = RoundedCornerShape(if (full) 0.dp else 0.dp)
    Box(
        (if (full) Modifier.fillMaxSize().padding(24.dp) else Modifier.heightIn(max = 300.dp)).aspectRatio(ratio, matchHeightConstraintsFirst = true)
            .clip(shape).background(Color.Black)
            .pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (e.type == PointerEventType.Enter || e.type == PointerEventType.Move) hover = true else if (e.type == PointerEventType.Exit) hover = false } } }
            .pointerInput(Unit) { detectTapGestures { lastTouch = System_now(); toggle() } },
    ) {
        if (LocalVideoCovered.current) Box(Modifier.fillMaxSize())
        else if (surface != null && !state.failed) surface.Render(url, state, Modifier.fillMaxSize())
        else BasicText("Can't play this video here", modifier = Modifier.align(Alignment.Center), style = wsText(13f, 18f, 400, Color.White))
        if (show) {
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                VBtn({ toggle() }) { LucideIcon(if (state.playing) Lucide.Pause else Lucide.Play, 20.dp, Color.White, filled = true) }
                Seek(state, Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    var vol by remember { mutableStateOf(false) }
                    Box(Modifier.pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (e.type == PointerEventType.Enter) vol = true else if (e.type == PointerEventType.Exit) vol = false } } }) {
                        if (vol) Box(Modifier.align(Alignment.TopCenter).offset(y = (-100).dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.5f)).size(width = 40.dp, height = 96.dp), contentAlignment = Alignment.Center) { VolumeBar(state) }
                        VBtn({ state.muted = !state.muted }) { LucideIcon(if (state.muted) Lucide.VolumeX else Lucide.Volume2, 20.dp, Color.White) }
                    }
                }
                VBtn({ lastTouch = System_now(); onFullscreen() }) { LucideIcon(if (full) Lucide.Minimize else Lucide.Maximize, 20.dp, Color.White) }
            }
            Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                VBtn({ services.api.platform.download(url, url.substringBefore('?').substringAfterLast('/').ifBlank { "video.mp4" }.let { if ('.' in it) it else "$it.mp4" }) }) { LucideIcon(Lucide.Download, 20.dp, Color.White) }
            }
        }
    }
}

private fun System_now(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()

@Composable
private fun VBtn(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.5f)).tapNoRipple(onClick).padding(6.dp)) { content() }
}

/** 6dp track, white 90% played / 35% rest (the site's range input). */
@Composable
private fun Seek(state: VideoState, modifier: Modifier) {
    var w by remember { mutableStateOf(1f) }
    fun at(x: Float) { if (state.duration > 0f) { val f = (x / w).coerceIn(0f, 1f); state.position = f * state.duration; state.seekTo = state.position } }
    Box(modifier.height(20.dp).pointerInput(Unit) { detectTapGestures { at(it.x) } }.pointerInput(Unit) { detectDragGestures(onDragStart = { at(it.x) }) { c, _ -> at(c.position.x) } }, contentAlignment = Alignment.CenterStart) {
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.35f)).pointerInput(Unit) { w = size.width.toFloat() }) {
            val f = if (state.duration > 0f) (state.position / state.duration).coerceIn(0f, 1f) else 0f
            Box(Modifier.fillMaxWidth(f).fillMaxSize().background(Color.White.copy(alpha = 0.9f)))
        }
    }
}

@Composable
private fun VolumeBar(state: VideoState) {
    var h by remember { mutableStateOf(1f) }
    fun at(y: Float) { val v = (1f - y / h).coerceIn(0f, 1f); state.volume = v; if (v > 0f) state.muted = false }
    Box(Modifier.width(10.dp).height(80.dp).pointerInput(Unit) { detectTapGestures { at(it.y) } }.pointerInput(Unit) { detectDragGestures(onDragStart = { at(it.y) }) { c, _ -> at(c.position.y) } }, contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.width(6.dp).fillMaxSize().clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.35f)).pointerInput(Unit) { h = size.height.toFloat() }, contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.fillMaxWidth().fillMaxSize(if (state.muted) 0f else state.volume).background(Color.White.copy(alpha = 0.9f)))
        }
    }
}
