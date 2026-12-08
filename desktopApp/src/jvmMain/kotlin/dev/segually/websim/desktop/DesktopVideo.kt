package dev.segually.websim.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import dev.segually.websim.platform.VideoState
import dev.segually.websim.platform.VideoSurface
import javafx.application.Platform
import javafx.embed.swing.JFXPanel
import javafx.scene.Scene
import javafx.scene.layout.StackPane
import javafx.scene.media.Media
import javafx.scene.media.MediaPlayer
import javafx.scene.media.MediaView
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.withPermit
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.awt.Color
import java.io.File
import java.net.URL

/** Comment videos through JavaFX media (H.264/AAC mp4 and friends) shown in a [JFXPanel]. */
object DesktopVideoSurface : VideoSurface {
    @Composable
    override fun Render(url: String, state: VideoState, modifier: Modifier) {
        class Holder { var player: MediaPlayer? = null; var view: MediaView? = null }
        val h = remember(url) { Holder() }
        // A native panel only exists while the video plays. Scrolled past (or paused before it ever played) it is a plain Compose
        // poster, so scrolling never creates, resizes or tears down a heavyweight panel, and menus can draw over it.
        var started by remember(url) { androidx.compose.runtime.mutableStateOf(false) }
        if (state.playing) started = true
        val poster by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(posters[url], url) {
            if (posters[url] == null) value = capturePoster(url, state)?.also { posters[url] = it } else value = posters[url]
        }
        if (!started) {
            androidx.compose.foundation.layout.Box(modifier.background(androidx.compose.ui.graphics.Color.Black)) {
                poster?.let { androidx.compose.foundation.Image(it, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit) }
            }
            return
        }
        // A SwingPanel created while a lazy list is measuring re-enters layout ("performMeasureAndLayout called during measure layout"),
        // so it is mounted one frame after composition instead, outside the layout pass.
        var mounted by remember(url) { androidx.compose.runtime.mutableStateOf(false) }
        LaunchedEffect(url) { androidx.compose.runtime.withFrameNanos { }; mounted = true }
        if (!mounted) { androidx.compose.foundation.layout.Box(modifier.background(androidx.compose.ui.graphics.Color.Black)) { poster?.let { androidx.compose.foundation.Image(it, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit) } }; return }
        // While a menu or dialog is open the native panel steps aside (it paints above Compose); the poster holds its place, playback carries on.
        val covered = dev.segually.websim.platform.ProjectOverlay.covered
        androidx.compose.foundation.layout.Box(modifier) {
        if (covered) poster?.let { androidx.compose.foundation.Image(it, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit) }
        SwingPanel(modifier = if (covered) Modifier.fillMaxSize().offset(x = 100000.dp) else Modifier.fillMaxSize(), background = androidx.compose.ui.graphics.Color.Black, factory = {
            JFXPanel().also { panel ->
                panel.background = Color.BLACK
                Platform.setImplicitExit(false)
                Platform.runLater {
                    runCatching {
                        val player = MediaPlayer(Media(url))
                        player.cycleCount = MediaPlayer.INDEFINITE
                        player.volume = if (state.muted) 0.0 else state.volume.toDouble()
                        val view = MediaView(player).apply { isPreserveRatio = true }
                        val root = StackPane(view).apply { style = "-fx-background-color: black;" }
                        view.fitWidthProperty().bind(root.widthProperty())
                        view.fitHeightProperty().bind(root.heightProperty())
                        player.setOnReady {
                            state.duration = player.totalDuration.toSeconds().toFloat()
                            val w = player.media.width; val hh = player.media.height
                            if (w > 0 && hh > 0) state.aspect = w.toFloat() / hh
                            if (state.playing) player.play() else { player.play(); player.pause() }
                        }
                        player.setOnError { System.err.println("[video] player error: " + player.error); state.failed = true }
                        player.media.setOnError { System.err.println("[video] media error: " + player.media.error); state.failed = true }
                        panel.scene = Scene(root, javafx.scene.paint.Color.BLACK)
                        h.player = player; h.view = view
                    }.onFailure { System.err.println("[video] failed: " + it); state.failed = true }
                }
            }
        })
        }
        LaunchedEffect(state.playing) { Platform.runLater { h.player?.let { if (state.playing) it.play() else it.pause() } } }
        LaunchedEffect(state.muted, state.volume) { val v = if (state.muted) 0.0 else state.volume.toDouble(); Platform.runLater { h.player?.volume = v } }
        LaunchedEffect(state.seekTo) { state.seekTo?.let { s -> Platform.runLater { h.player?.seek(javafx.util.Duration.seconds(s.toDouble())) }; state.seekTo = null } }
        LaunchedEffect(state.playing) { while (state.playing) { h.player?.let { if (state.seekTo == null) state.position = it.currentTime.toSeconds().toFloat() }; delay(200) } }
        DisposableEffect(url) { onDispose { Platform.runLater { h.player?.dispose(); h.player = null } } }
    }
}

/** Save dialog + copy for the download button. */
fun desktopDownload(url: String, fileName: String) {
    Thread {
        val dialog = java.awt.FileDialog(null as java.awt.Frame?, "Save video", java.awt.FileDialog.SAVE)
        dialog.file = fileName
        dialog.isVisible = true
        val target = dialog.file?.let { File(dialog.directory, it) } ?: return@Thread
        runCatching { URL(url).openStream().use { i -> target.outputStream().use { o -> i.copyTo(o) } } }
    }.start()
}

/** Save dialog for bytes the app built (the project zip). Returns once the dialog is answered and the file written. */
fun desktopSaveFile(bytes: ByteArray, fileName: String): Boolean {
    val dialog = java.awt.FileDialog(null as java.awt.Frame?, "Save", java.awt.FileDialog.SAVE)
    dialog.file = fileName
    dialog.isVisible = true
    val target = dialog.file?.let { File(dialog.directory, it) } ?: return false
    return runCatching { target.writeBytes(bytes) }.isSuccess
}


/** First frames already captured, by video URL. */
private val posters = java.util.concurrent.ConcurrentHashMap<String, androidx.compose.ui.graphics.ImageBitmap>()
/** One capture at a time: each spins up a media pipeline. */
private val posterGate = kotlinx.coroutines.sync.Semaphore(1)
private val toolkitReady by lazy {
    // Started here, synchronously: a poster is captured before any JFXPanel exists (the panel's constructor starts it asynchronously).
    try { Platform.startup { } } catch (_: IllegalStateException) { }
    Platform.setImplicitExit(false)
}

/** Decodes the first frame of [url] off-screen (JavaFX media) so the list can show it as a poster; also fills in [VideoState.aspect] and duration. Null when it can't. */
private suspend fun capturePoster(url: String, state: VideoState): androidx.compose.ui.graphics.ImageBitmap? = posterGate.withPermit {
    toolkitReady
    val done = kotlinx.coroutines.CompletableDeferred<java.awt.image.BufferedImage?>()
    Platform.runLater {
        var player: MediaPlayer? = null
        fun finish(img: java.awt.image.BufferedImage?) { runCatching { player?.dispose() }; done.complete(img) }
        runCatching {
            val p = MediaPlayer(Media(url)); player = p
            p.isMute = true
            val view = MediaView(p)
            val root = StackPane(view).apply { style = "-fx-background-color: black;" }
            p.setOnError { System.err.println("[poster] player error: " + p.error); finish(null) }
            p.media.setOnError { System.err.println("[poster] media error: " + p.media.error); finish(null) }
            p.setOnReady {
                val w = p.media.width; val hh = p.media.height
                if (w <= 0 || hh <= 0) { System.err.println("[poster] no size: $w x $hh"); finish(null); return@setOnReady }
                state.aspect = w.toFloat() / hh
                state.duration = p.totalDuration.toSeconds().toFloat()
                // Longest side 640: it is only a poster.
                val k = 640.0 / maxOf(w, hh).coerceAtLeast(1)
                view.fitWidth = w * minOf(1.0, k); view.fitHeight = hh * minOf(1.0, k); view.isPreserveRatio = true
                Scene(root, view.fitWidth, view.fitHeight, javafx.scene.paint.Color.BLACK)
                var shot = false
                p.currentTimeProperty().addListener { _, _, t ->
                    if (!shot && t.toMillis() > 0) {
                        shot = true
                        p.pause()
                        Platform.runLater {
                            val snap = runCatching { javafx.embed.swing.SwingFXUtils.fromFXImage(view.snapshot(null, null), null) }.getOrNull()
                            finish(snap)
                        }
                    }
                }
                p.play()
            }
        }.onFailure { finish(null) }
    }
    val img = kotlinx.coroutines.withTimeoutOrNull(8000) { done.await() } ?: run { System.err.println("[poster] timed out: $url"); return@withPermit null }
    img.toComposeImageBitmap()
}
