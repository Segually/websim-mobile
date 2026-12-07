package dev.segually.websim.platform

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
}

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
