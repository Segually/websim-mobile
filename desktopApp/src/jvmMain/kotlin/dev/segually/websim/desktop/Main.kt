package dev.segually.websim.desktop

import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.isCtrlPressed as isKeyCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.isTraySupported
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import dev.segually.websim.App
import dev.segually.websim.auth.AuthManager
import dev.segually.websim.data.LiveEvent
import dev.segually.websim.data.LiveSocket
import dev.segually.websim.platform.BackgroundNotifications
import dev.segually.websim.platform.ExternalBrowser
import dev.segually.websim.platform.PlatformServices
import dev.segually.websim.platform.SessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Linux/desktop host for the shared app. The window starts phone-sized (portrait = the mobile
 * layout); resize it wide for the desktop layout.
 *
 * Session storage: a file in `~/.config/websim-mobile` readable only by the user (not encrypted,
 * unlike the Android keystore). `WEBSIM_SESSION_FILE` points at another file. Sign-in through the
 * provider pages needs the Android WebView flow, so on desktop a session is provided through that
 * file (same JSON the Android app stores).
 */
private class DesktopSessionStore(private val file: File) : SessionStore {
    private val verifierFile = File(file.parentFile, "pkce")

    private fun write(f: File, text: String) {
        f.parentFile.mkdirs()
        if (!f.exists()) {
            runCatching { Files.createFile(f.toPath(), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))) }
        }
        f.writeText(text)
    }

    override fun loadSession(): String? = file.takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() }
    override fun saveSession(json: String) = write(file, json)
    override fun clearSession() { file.delete() }
    override fun loadPkceVerifier(): String? = verifierFile.takeIf { it.exists() }?.readText()
    override fun savePkceVerifier(verifier: String?) { if (verifier == null) verifierFile.delete() else write(verifierFile, verifier) }
}

/** Non-secret settings (the developer settings) as a properties file beside the session file. */
private class FilePreferences(private val file: File) : dev.segually.websim.platform.Preferences {
    private val props = java.util.Properties().also { p -> runCatching { if (file.exists()) file.inputStream().use { p.load(it) } } }
    @Synchronized override fun get(key: String): String? = props.getProperty(key)
    @Synchronized override fun put(key: String, value: String) {
        props.setProperty(key, value)
        runCatching { file.parentFile.mkdirs(); file.outputStream().use { props.store(it, "websim-mobile") } }
    }
}

/** Closing the window hides it to the tray and keeps the notification socket running; stored as a flag file beside the session. */
private class DesktopBackground : BackgroundNotifications {
    private val flag = File(System.getenv("WEBSIM_SESSION_FILE")?.let { File(it).parentFile?.path } ?: "${System.getProperty("user.home")}/.config/websim-mobile", "tray-off")
    var active by mutableStateOf(!flag.exists())
        private set
    override val label = "Keep running in the tray when closed"
    override fun isEnabled() = active
    override fun setEnabled(on: Boolean) {
        active = on
        if (on) flag.delete() else { flag.parentFile.mkdirs(); flag.writeText("off") }
    }
}

private val trayDot = object : Painter() {
    override val intrinsicSize = Size(32f, 32f)
    override fun DrawScope.onDraw() { drawCircle(Color(0xFF3E63DD)); drawCircle(Color.White, radius = size.minDimension / 5) }
}

private class DesktopPlatform(override val background: DesktopBackground, override val browser: ExternalBrowser) : PlatformServices {
    override val canImportSession = true
    override val showsBackButton = false
    override val imageCacheBytes: Long = (Runtime.getRuntime().maxMemory() / 4).coerceIn(96L shl 20, 768L shl 20)
    private val random = SecureRandom()
    override val sessionStore: SessionStore = DesktopSessionStore(
        File(System.getenv("WEBSIM_SESSION_FILE") ?: "${System.getProperty("user.home")}/.config/websim-mobile/session.json"),
    )
    override fun randomBytes(size: Int): ByteArray = ByteArray(size).also(random::nextBytes)
    override fun sha256(input: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(input)

    override val preferences: dev.segually.websim.platform.Preferences = FilePreferences(
        File(File(System.getenv("WEBSIM_SESSION_FILE") ?: "${System.getProperty("user.home")}/.config/websim-mobile/session.json").parentFile, "preferences.properties"),
    )
    override val devTools: dev.segually.websim.platform.ProjectDevTools = DesktopDevTools
    override val localAgent: dev.segually.websim.data.LocalAgentBackend? = if (dev.segually.websim.desktop.harness.LocalHarness.supported()) dev.segually.websim.desktop.harness.LocalHarness() else null
    override val blobCache: dev.segually.websim.platform.BlobCache = FileBlobCache(File(System.getenv("XDG_CACHE_HOME") ?: "${System.getProperty("user.home")}/.cache", "websim-mobile/images"))
    override val videoSurface: dev.segually.websim.platform.VideoSurface = DesktopVideoSurface
    override val projectRuntime: dev.segually.websim.platform.ProjectRuntime = DesktopProjectRuntime
    override fun download(url: String, fileName: String) = desktopDownload(url, fileName)
    override fun saveFile(bytes: ByteArray, fileName: String, mime: String): Boolean = desktopSaveFile(bytes, fileName)

    override fun pickFile(onPicked: (dev.segually.websim.platform.PickedFile?) -> Unit) {
        Thread {
            val dialog = java.awt.FileDialog(null as java.awt.Frame?, "Attach a file", java.awt.FileDialog.LOAD)
            dialog.isVisible = true
            val f = dialog.file?.let { File(dialog.directory, it) }
            onPicked(f?.let { dev.segually.websim.platform.PickedFile(it.name, java.net.URLConnection.guessContentTypeFromName(it.name) ?: "application/octet-stream", it.readBytes()) })
        }.start()
    }

    override fun pickMedia(onPicked: (dev.segually.websim.platform.PickedFile?) -> Unit) {
        Thread {
            val dialog = java.awt.FileDialog(null as java.awt.Frame?, "Add image or video", java.awt.FileDialog.LOAD)
            dialog.setFilenameFilter { _, name -> name.lowercase().substringAfterLast('.') in setOf("png", "jpg", "jpeg", "gif", "webp", "mp4", "webm", "mov") }
            dialog.isVisible = true
            val f = dialog.file?.let { File(dialog.directory, it) }
            onPicked(f?.let { dev.segually.websim.platform.PickedFile(it.name, java.net.URLConnection.guessContentTypeFromName(it.name) ?: "application/octet-stream", it.readBytes()) })
        }.start()
    }
}

@OptIn(ExperimentalComposeUiApi::class)
fun main(args: Array<String>) {
    if ("--serve" in args) return runServer(args)
    // Lets Compose content (the back button, menus, toasts) draw over the embedded browser.
    System.setProperty("compose.interop.blending", "true")
    val background = DesktopBackground()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val login = DesktopWebLogin()
    val auth = AuthManager(DesktopPlatform(background, login), scope)
    login.auth = auth
    auth.start()
    application {
        var shown by remember { mutableStateOf(true) }
        var focused by remember { mutableStateOf(true) }
        val trayState = rememberTrayState()
        val useTray = isTraySupported && background.active
        LaunchedEffect(Unit) {
            LiveSocket(auth, scope).start { e ->
                // Only interrupt when the window is hidden or in the background.
                if (e is LiveEvent.Notification && (!shown || !focused) && useTray) trayState.sendNotification(Notification(e.title.ifBlank { "websim" }, e.body.ifBlank { e.title }))
            }
        }
        if (useTray) Tray(icon = trayDot, state = trayState, tooltip = "websim", onAction = { shown = true }, menu = {
            Item("Open websim", onClick = { shown = true })
            Item("Quit", onClick = ::exitApplication)
        })
        Window(
            visible = shown,
            onCloseRequest = { if (useTray) shown = false else exitApplication() },
            title = "websim",
            icon = remember { androidx.compose.ui.graphics.painter.BitmapPainter(androidx.compose.ui.res.useResource("icon.png", ::loadImageBitmapIcon)) },
            state = rememberWindowState(size = DpSize(412.dp, 915.dp)),
        ) {
            focused = LocalWindowInfo.current.isWindowFocused
            // Ctrl + scroll (and Ctrl +/-/0) scales the whole interface, stepping through the same zoom levels as a browser.
            var zoom by remember { mutableStateOf(1f) }
            val steps = remember { listOf(0.5f, 0.67f, 0.75f, 0.8f, 0.9f, 1f, 1.1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f) }
            fun step(dir: Int) { val i = steps.indexOfFirst { it >= zoom - 0.001f }.coerceAtLeast(0); zoom = steps[(i + dir).coerceIn(0, steps.lastIndex)] }
            val base = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(base.density * zoom, base.fontScale)) {
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier
                        .onPreviewKeyEvent { e ->
                            if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && e.isKeyCtrlPressed) when (e.key) {
                                androidx.compose.ui.input.key.Key.Equals, androidx.compose.ui.input.key.Key.Plus, androidx.compose.ui.input.key.Key.NumPadAdd -> { step(1); true }
                                androidx.compose.ui.input.key.Key.Minus, androidx.compose.ui.input.key.Key.NumPadSubtract -> { step(-1); true }
                                androidx.compose.ui.input.key.Key.Zero, androidx.compose.ui.input.key.Key.NumPad0 -> { zoom = 1f; true }
                                else -> false
                            } else false
                        }
                        .onPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Scroll, androidx.compose.ui.input.pointer.PointerEventPass.Initial) { ev ->
                            if (ev.keyboardModifiers.isCtrlPressed) {
                                val dy = ev.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                                if (dy != 0f) { step(if (dy < 0) 1 else -1); ev.changes.forEach { it.consume() } }
                            }
                        },
                ) { App(auth, darkTheme = System.getenv("WEBSIM_THEME")?.let { it == "dark" } ?: androidx.compose.foundation.isSystemInDarkTheme()) }
            }
        }
    }
}

private fun loadImageBitmapIcon(stream: java.io.InputStream) = androidx.compose.ui.res.loadImageBitmap(stream)
