package dev.segually.websim.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import dev.segually.websim.App
import dev.segually.websim.auth.AuthManager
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

private class DesktopPlatform : PlatformServices {
    private val random = SecureRandom()
    override val sessionStore: SessionStore = DesktopSessionStore(
        File(System.getenv("WEBSIM_SESSION_FILE") ?: "${System.getProperty("user.home")}/.config/websim-mobile/session.json"),
    )
    override val browser = object : ExternalBrowser {
        override fun open(url: String) {
            runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(url)) }
        }
    }
    override fun randomBytes(size: Int): ByteArray = ByteArray(size).also(random::nextBytes)
    override fun sha256(input: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(input)
}

fun main() {
    val auth = AuthManager(DesktopPlatform(), CoroutineScope(SupervisorJob() + Dispatchers.Default))
    auth.start()
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "websim",
            state = rememberWindowState(size = DpSize(412.dp, 915.dp)),
        ) { App(auth) }
    }
}
