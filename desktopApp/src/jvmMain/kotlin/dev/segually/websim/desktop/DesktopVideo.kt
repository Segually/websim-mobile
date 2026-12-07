package dev.segually.websim.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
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
import java.awt.Color
import java.io.File
import java.net.URL

/** Comment videos through JavaFX media (H.264/AAC mp4 and friends) shown in a [JFXPanel]. */
object DesktopVideoSurface : VideoSurface {
    @Composable
    override fun Render(url: String, state: VideoState, modifier: Modifier) {
        class Holder { var player: MediaPlayer? = null; var view: MediaView? = null }
        val h = remember(url) { Holder() }
        // A SwingPanel created while a lazy list is measuring re-enters layout ("performMeasureAndLayout called during measure layout"),
        // so it is mounted one frame after composition instead, outside the layout pass.
        var mounted by remember(url) { androidx.compose.runtime.mutableStateOf(false) }
        LaunchedEffect(url) { androidx.compose.runtime.withFrameNanos { }; mounted = true }
        if (!mounted) { androidx.compose.foundation.layout.Box(modifier.background(androidx.compose.ui.graphics.Color.Black)); return }
        SwingPanel(modifier = modifier, background = androidx.compose.ui.graphics.Color.Black, factory = {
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
