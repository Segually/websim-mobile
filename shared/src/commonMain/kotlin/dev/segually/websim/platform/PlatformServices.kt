package dev.segually.websim.platform

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/** Everything the shared code needs from the host platform. Implemented per target. */
interface PlatformServices {
    val sessionStore: SessionStore
    val browser: ExternalBrowser
    fun randomBytes(size: Int): ByteArray
    fun sha256(input: ByteArray): ByteArray
    /** Plays a short remote sound (the notification chime preview). Hosts without audio ignore it. */
    fun playSound(url: String) {}
    /** Delivers notifications while the app is closed or minimised; null where the host can't. */
    val background: BackgroundNotifications? get() = null
    /** True where the login pages can't hand their result back (Linux desktop), so a browser session can be pasted instead. */
    val canImportSession: Boolean get() = false
    /** Opens the system file chooser for an image or video; [onPicked] gets null if cancelled. Hosts without one never call back. */
    fun pickMedia(onPicked: (PickedFile?) -> Unit) { onPicked(null) }
    /** Any file (builder attachments); platforms without a general picker fall back to the media picker. */
    fun pickFile(onPicked: (PickedFile?) -> Unit) = pickMedia(onPicked)
    /** Draws video frames for comment videos; null where the host has no player. */
    val videoSurface: VideoSurface? get() = null
    /** Runs a project in an embedded browser (the project page); null where the host has none, which keeps the screenshot. */
    val projectRuntime: ProjectRuntime? get() = null
    /** Persistent, size-bounded byte store for downloaded images (the app's cache folder); null where there is none. */
    val blobCache: BlobCache? get() = null
    /** Whether the desktop-style (wide) layout shows a Back button; the desktop host never does (it navigates from its rail). The phone-style layout always has one, even in a narrow desktop window. */
    val showsBackButton: Boolean get() = true
    /** Bytes the decoded-image cache may hold; 0 keeps the small phone defaults. Desktop sizes it from its heap so scrolling back never re-decodes a photo. */
    val imageCacheBytes: Long get() = 0L
    /** Small settings that survive restarts (the developer settings); null where there is no place to keep them. */
    val preferences: Preferences? get() = null
    /** Runs the build agent on this machine (Linux and Windows desktop); null elsewhere. */
    val localAgent: dev.segually.websim.data.LocalAgentBackend? get() = null
    /** The embedded browser's own inspector (desktop Chromium); null where the host has none. */
    val devTools: ProjectDevTools? get() = null
    /** Saves a remote file for the user (Android download manager, desktop save dialog). */
    fun download(url: String, fileName: String) {}
    /** Saves bytes the app built (the project zip) to where the user keeps downloads; returns false where that isn't possible. */
    fun saveFile(bytes: ByteArray, fileName: String, mime: String): Boolean = false
}

/** Shared playback state that the Compose controls and a platform [VideoSurface] both read and write. */
class VideoState {
    var playing by androidx.compose.runtime.mutableStateOf(false)
    var muted by androidx.compose.runtime.mutableStateOf(false)
    var volume by androidx.compose.runtime.mutableStateOf(1f)
    var position by androidx.compose.runtime.mutableStateOf(0f)
    var duration by androidx.compose.runtime.mutableStateOf(0f)
    /** width / height once known. */
    var aspect by androidx.compose.runtime.mutableStateOf<Float?>(null)
    var failed by androidx.compose.runtime.mutableStateOf(false)
    /** Set by the controls; the surface applies it and clears it. */
    var seekTo by androidx.compose.runtime.mutableStateOf<Float?>(null)
}

/** Platform video output. Plays [url] looped, following [state] (playing, muted, volume, seekTo) and reporting position/duration/aspect back. */
interface VideoSurface {
    @androidx.compose.runtime.Composable
    fun Render(url: String, state: VideoState, modifier: androidx.compose.ui.Modifier)
}

interface BlobCache {
    fun get(key: String): ByteArray?
    fun put(key: String, bytes: ByteArray)
}

/** Plain key/value storage for non-secret settings. */
interface Preferences {
    fun get(key: String): String?
    fun put(key: String, value: String)
}

/** Opens the inspector of the embedded browser. */
interface ProjectDevTools {
    /** Opens it for the project that is running; false when none is. */
    fun open(): Boolean
}

class PickedFile(val name: String, val mime: String, val bytes: ByteArray)

/** The "keep running in the background" switch (Android foreground service, desktop tray). */
interface BackgroundNotifications {
    /** What the Settings row says the switch does. */
    val label: String
    fun isEnabled(): Boolean
    /** Turns it on or off; may ask for permissions first. */
    fun setEnabled(on: Boolean)
}

/** Shows the provider's sign-in page (an in-app WebView on Android). */
interface ExternalBrowser {
    fun open(url: String)
}

/** Encrypted at-rest storage for the session and the in-flight PKCE verifier. */
interface SessionStore {
    fun loadSession(): String?
    fun saveSession(json: String)
    fun clearSession()
    fun loadPkceVerifier(): String?
    fun savePkceVerifier(verifier: String?)
}
