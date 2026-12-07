package dev.segually.websim.platform

/** Everything the shared code needs from the host platform. Implemented per target. */
interface PlatformServices {
    val sessionStore: SessionStore
    val browser: ExternalBrowser
    fun randomBytes(size: Int): ByteArray
    fun sha256(input: ByteArray): ByteArray
    /** Plays a short remote sound (the notification chime preview). Hosts without audio ignore it. */
    fun playSound(url: String) {}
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
