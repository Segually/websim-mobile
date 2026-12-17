package dev.segually.websim.auth

import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.http.Headers
import dev.segually.websim.platform.PlatformServices
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.http.parseQueryString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Clock

/**
 * Supabase Auth (PKCE) against websim's `hello.websim.com`, the same flow the site uses:
 * `signInWithOAuth` for Google / Discord, then a code exchange, then silent refresh.
 *
 * Refresh is single-flight (Supabase rotates refresh tokens and detects reuse), runs ahead of
 * expiry on a timer, and is re-checked against wall-clock time whenever the app returns to the
 * foreground, since timers don't tick while the device sleeps.
 */
class AuthManager(
    val platform: PlatformServices,
    private val scope: CoroutineScope,
    private val http: HttpClient = defaultHttpClient(),
    private val nowSeconds: () -> Long = { Clock.System.now().epochSeconds },
    private val supabaseUrl: String = AuthConfig.SUPABASE_URL,
    private val supabaseKey: String = AuthConfig.SUPABASE_KEY,
    private val apiOrigin: String = AuthConfig.API_ORIGIN,
    private val redirectUri: String = AuthConfig.REDIRECT_URI,
    private val refreshMarginSeconds: Long = AuthConfig.REFRESH_MARGIN_SECONDS,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _state = MutableStateFlow<AuthState>(AuthState.Loading)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    private var session: Session? = null
    private val lock = Mutex()
    private var refreshJob: Job? = null
    @kotlin.concurrent.Volatile private var exchanging = false

    private enum class RefreshResult { Ok, Transient, Terminal }

    /** Restore a stored session (refreshing it if needed). Call once at startup. */
    fun start() {
        scope.launch {
            val stored = platform.sessionStore.loadSession()?.let { runCatching { json.decodeFromString<Session>(it) }.getOrNull() }
            if (stored == null) {
                _state.value = AuthState.SignedOut()
                return@launch
            }
            session = stored
            publishSignedIn(stored, username = null)
            if (stored.expiresAt - nowSeconds() <= refreshMarginSeconds) refresh(force = true)
            if (session != null) {
                scheduleRefresh()
                loadProfile()
            }
        }
    }

    /** Call when the app returns to the foreground. */
    fun onForeground() {
        // Back from the browser without a callback (tab closed, provider cancelled): unstick the login UI.
        val cur = _state.value
        if (session == null && !exchanging && cur is AuthState.SignedOut && cur.inProgress) _state.value = AuthState.SignedOut()
        val s = session ?: return
        scope.launch {
            if (s.expiresAt - nowSeconds() <= refreshMarginSeconds) refresh(force = false)
            scheduleRefresh()
        }
    }

    /** Signs in with a session copied from the browser (see [SessionImport]); refreshes it straight away to validate it. */
    fun importSession(raw: String) {
        scope.launch {
            val s = SessionImport.parse(raw) ?: return@launch fail("That doesn't look like a websim session. Paste the value of the sb-…-auth-token cookie.")
            session = s
            platform.sessionStore.saveSession(json.encodeToString(Session.serializer(), s))
            _state.value = AuthState.SignedOut(inProgress = true)
            if (refresh(force = true) == RefreshResult.Ok) {
                scheduleRefresh()
                loadProfile()
            } else {
                session = null
                platform.sessionStore.clearSession()
                fail("That session has expired. Sign in on websim.com again and copy it fresh.")
            }
        }
    }

    /** Opens the provider's login page in the browser. Completed by [handleRedirect]. */
    fun startLogin(provider: AuthProvider) {
        val verifier = Pkce.newVerifier(platform)
        platform.sessionStore.savePkceVerifier(verifier)
        val url = URLBuilder("$supabaseUrl/auth/v1/authorize").apply {
            parameters.append("provider", provider.id)
            parameters.append("redirect_to", redirectUri)
            parameters.append("code_challenge", Pkce.challenge(verifier, platform))
            parameters.append("code_challenge_method", "s256")
            // The site passes these for both providers.
            parameters.append("access_type", "offline")
            parameters.append("prompt", "consent")
        }.buildString()
        _state.value = AuthState.SignedOut(inProgress = true)
        platform.browser.open(url)
    }

    /**
     * Whether [uri] is where the sign-in ended: the callback itself, or (if the redirect target
     * was rejected and Supabase fell back to the site URL) any websim.com page carrying the result.
     */
    fun isRedirect(uri: String): Boolean {
        val url = runCatching { Url(uri) }.getOrNull() ?: return false
        val origin = Url(redirectUri)
        if (url.host != origin.host) return false
        if (url.encodedPath == TIKTOK_CONNECT_PATH) return url.parameters.contains("code") || url.parameters.contains("error")
        val carriesResult = url.parameters.contains("code") || url.parameters.contains("error") ||
            url.fragment.contains("error")
        return carriesResult && (url.encodedPath.startsWith(origin.encodedPath) || url.encodedPath == "/")
    }

    /** Finish a login from the URL the sign-in WebView was about to load. */
    fun handleRedirect(uri: String) {
        if (!isRedirect(uri)) return
        val url = Url(uri)
        if (url.encodedPath == TIKTOK_CONNECT_PATH) {
            // The site's /auth/connect/tiktok page posts `{code, state}` to /auth/tiktok/callback (read from its bundle).
            val code = url.parameters["code"]; val state = url.parameters["state"]
            if (code != null && state != null) scope.launch {
                api(io.ktor.http.HttpMethod.Post, "/auth/tiktok/callback", body = kotlinx.serialization.json.buildJsonObject {
                    put("code", kotlinx.serialization.json.JsonPrimitive(code)); put("state", kotlinx.serialization.json.JsonPrimitive(state))
                }.toString())
            }
            return
        }
        val params = url.parameters.entries().associate { it.key to it.value.first() } +
            (url.fragment.takeIf { it.isNotEmpty() }?.let { f -> parseQueryString(f).entries().associate { it.key to it.value.first() } } ?: emptyMap())
        val error = params["error_description"] ?: params["error"]
        val code = params["code"]
        if (code != null && error == null) exchanging = true
        scope.launch {
            when {
                error != null -> fail(error)
                code == null -> fail("Sign-in didn't complete.")
                else -> exchange(code)
            }
        }
    }

    /** A valid access token, refreshing first if it is about to expire; null when signed out. */
    suspend fun accessToken(): String? {
        val s = session ?: return null
        if (s.expiresAt - nowSeconds() <= refreshMarginSeconds) {
            if (refresh(force = false) == RefreshResult.Terminal) return null
        }
        return session?.accessToken
    }

    /**
     * The cookies the site itself holds for this session: the Supabase `sb-hello-auth-token` cookie (`base64-` + url-safe base64
     * of the session JSON, split in 3180-character `.0`, `.1` chunks as @supabase/ssr does). A few of the site's own routes
     * (`/_api/agent-capability`, used by the project's AI) only read the cookie, not the bearer token.
     */
    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    suspend fun siteCookies(): List<Pair<String, String>> {
        accessToken()
        val s = session ?: return emptyList()
        val sessionJson = buildJsonObject {
            put("access_token", s.accessToken); put("token_type", "bearer")
            put("expires_in", (s.expiresAt - nowSeconds()).coerceAtLeast(0)); put("expires_at", s.expiresAt)
            put("refresh_token", s.refreshToken)
            put("user", buildJsonObject { put("id", s.userId); s.email?.let { put("email", it) } })
        }.toString()
        val value = "base64-" + kotlin.io.encoding.Base64.UrlSafe.withPadding(kotlin.io.encoding.Base64.PaddingOption.ABSENT).encode(sessionJson.encodeToByteArray())
        val name = "sb-hello-auth-token"
        val chunks = value.chunked(3180)
        return if (chunks.size == 1) listOf(name to value) else chunks.mapIndexed { i, c -> "$name.$i" to c }
    }

    /** Result of an authenticated call to the websim API. */
    class ApiResponse(val status: Int, val body: String) { val ok get() = status in 200..299 }

    /** Calls `/api/v1[path]` with the current bearer token; retries once after a 401 with a forced refresh. */
    /** Opens a websocket (the builder's ACP socket); the URL carries its own token. */
    suspend fun webSocket(url: String, block: suspend DefaultClientWebSocketSession.() -> Unit) {
        http.webSocket(urlString = url, request = { header(HttpHeaders.Origin, "https://websim.com") }, block = block)
    }

    /** [version] picks the API generation: the site's project analytics lives only under `/api/v2`. */
    suspend fun api(method: io.ktor.http.HttpMethod, path: String, query: Map<String, String> = emptyMap(), body: String? = null, version: String = "v1", extraHeaders: Map<String, String> = emptyMap()): ApiResponse {
        suspend fun once(token: String?): ApiResponse {
            val r = http.request("$apiOrigin/api/$version$path") {
                this.method = method
                extraHeaders.forEach { (k, v) -> header(k, v) }
                query.forEach { (k, v) -> parameter(k, v) }
                header(HttpHeaders.Accept, "application/json")
                if (token != null) header(HttpHeaders.Authorization, "Bearer $token")
                if (body != null) { contentType(ContentType.Application.Json); setBody(body) }
            }
            return ApiResponse(r.status.value, r.bodyAsText())
        }
        val label = "${method.value} $path"
        // Anomaly checks (developer setting): only what a healthy API wouldn't do; 404/403 are normal answers the screens handle.
        suspend fun checked(token: String?): ApiResponse {
            val start = kotlin.time.TimeSource.Monotonic.markNow()
            val r = try { once(token) } catch (e: CancellationException) { throw e } catch (e: Throwable) {
                dev.segually.websim.data.Anomalies.report("api", "$label failed before an answer: ${e::class.simpleName}: ${e.message}")
                throw e
            }
            val ms = start.elapsedNow().inWholeMilliseconds
            if (ms > SLOW_API_MS) dev.segually.websim.data.Anomalies.report("api", "slow: $label took ${ms}ms")
            if (r.status >= 500) dev.segually.websim.data.Anomalies.report("api", "server error ${r.status}: $label")
            else if (r.status == 429) dev.segually.websim.data.Anomalies.report("api", "rate limited (429): $label")
            else if (r.ok && r.body.isNotEmpty() && r.body.trimStart().startsWith("<")) dev.segually.websim.data.Anomalies.report("api", "HTML instead of JSON (${r.status}): $label")
            return r
        }
        val first = checked(accessToken())
        if (first.status != 401 || session == null) return first
        refresh(force = true)
        return checked(session?.accessToken).also { if (it.status == 401) dev.segually.websim.data.Anomalies.report("api", "still 401 after a token refresh: $label") }
    }

    /** Raw-body POST (the builder's `inbox-attachments`: the bytes are the body, the file name rides in a header). */
    suspend fun postRaw(path: String, headers: Map<String, String>, contentType: String, bytes: ByteArray): ApiResponse {
        suspend fun once(token: String?): ApiResponse {
            val r = http.post("$apiOrigin/api/v1$path") {
                header(HttpHeaders.Accept, "application/json")
                headers.forEach { (k, v) -> header(k, v) }
                if (token != null) header(HttpHeaders.Authorization, "Bearer $token")
                contentType(runCatching { ContentType.parse(contentType) }.getOrDefault(ContentType.Application.OctetStream))
                setBody(bytes)
            }
            return ApiResponse(r.status.value, r.bodyAsText())
        }
        val first = once(accessToken())
        if (first.status != 401 || session == null) return first
        refresh(force = true)
        return once(session?.accessToken)
    }

    /** Multipart upload with one `file` part (what the site's blob uploader sends). */
    suspend fun upload(path: String, fileName: String, mime: String, bytes: ByteArray): ApiResponse {
        suspend fun once(token: String?): ApiResponse {
            val r = http.submitFormWithBinaryData(
                url = "$apiOrigin/api/v1$path",
                formData = io.ktor.client.request.forms.formData {
                    append("file", bytes, Headers.build {
                        append(HttpHeaders.ContentType, mime)
                        append(HttpHeaders.ContentDisposition, "filename=\"${fileName.replace('"', '_')}\"")
                    })
                },
            ) {
                header(HttpHeaders.Accept, "application/json")
                if (token != null) header(HttpHeaders.Authorization, "Bearer $token")
            }
            return ApiResponse(r.status.value, r.bodyAsText())
        }
        val first = once(accessToken())
        if (first.status != 401 || session == null) return first
        refresh(force = true)
        return once(session?.accessToken)
    }

    /** Multipart POST of the site's asset uploader: a `contents` JSON part (`[{size, path}]`) then one part per file named by its index (verified in the bundle's `AW`). */
    suspend fun uploadAssets(path: String, files: List<Triple<String, String, ByteArray>>, replacing: Set<String> = emptySet()): ApiResponse {
        // `existingAssetPath` marks a file that replaces the revision's file at that path (the site sets it for every file it overwrites).
        val contents = "[" + files.joinToString(",") { (p, _, b) ->
            val q = kotlinx.serialization.json.JsonPrimitive(p)
            "{\"size\":${b.size},\"path\":$q" + (if (p in replacing) ",\"existingAssetPath\":$q" else "") + "}"
        } + "]"
        suspend fun once(token: String?): ApiResponse {
            val r = http.submitFormWithBinaryData(
                url = "$apiOrigin/api/v1$path",
                formData = io.ktor.client.request.forms.formData {
                    append("contents", contents)
                    files.forEachIndexed { i, (p, mime, bytes) ->
                        append("$i", bytes, Headers.build {
                            append(HttpHeaders.ContentType, mime)
                            append(HttpHeaders.ContentDisposition, "filename=\"${p.replace('"', '_')}\"")
                        })
                    }
                },
            ) {
                header(HttpHeaders.Accept, "application/json")
                if (token != null) header(HttpHeaders.Authorization, "Bearer $token")
            }
            return ApiResponse(r.status.value, r.bodyAsText())
        }
        val first = once(accessToken())
        if (first.status != 401 || session == null) return first
        refresh(force = true)
        return once(session?.accessToken)
    }

    /**
     * Links another login provider to the signed-in account (Supabase `GET /auth/v1/user/identities/authorize`, what the
     * site's `linkIdentity` calls; the answer carries the provider URL, verified live). The PKCE code that comes back
     * ends in [handleRedirect] like a login does. Returns an error message, or null once the browser is open.
     */
    suspend fun linkIdentity(provider: AuthProvider): String? {
        val token = accessToken() ?: return "Sign in first"
        val verifier = Pkce.newVerifier(platform)
        val r = http.get("$supabaseUrl/auth/v1/user/identities/authorize") {
            header("apikey", supabaseKey)
            header(HttpHeaders.Authorization, "Bearer $token")
            parameter("provider", provider.id)
            parameter("redirect_to", redirectUri)
            parameter("skip_http_redirect", "true")
            parameter("code_challenge", Pkce.challenge(verifier, platform))
            parameter("code_challenge_method", "s256")
        }
        if (r.status.value !in 200..299) return "Couldn't start linking"
        val url = ((kotlinx.serialization.json.Json.parseToJsonElement(r.bodyAsText()) as? kotlinx.serialization.json.JsonObject)?.get("url") as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return "Couldn't start linking"
        platform.sessionStore.savePkceVerifier(verifier)
        platform.browser.open(url)
        return null
    }

    /** `POST /auth/tiktok/start` → `{authorize_url}` (verified live); opens it, [handleRedirect] finishes at /auth/connect/tiktok. */
    suspend fun startTikTokConnect(): String? {
        val r = api(io.ktor.http.HttpMethod.Post, "/auth/tiktok/start", body = "{}")
        if (r.status !in 200..299) return "Couldn't start the TikTok connection"
        val url = ((kotlinx.serialization.json.Json.parseToJsonElement(r.body) as? kotlinx.serialization.json.JsonObject)?.get("authorize_url") as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return "Couldn't start the TikTok connection"
        platform.browser.open(url)
        return null
    }

    /** Plain GET of a public URL (project asset files). */
    suspend fun getExternal(url: String): ApiResponse {
        val r = http.get(url)
        return ApiResponse(r.status.value, r.bodyAsText())
    }

    /** Plain GET of a public URL as bytes, no size cap (project files for the zip download); null on failure. */
    suspend fun getBytes(url: String): ByteArray? = try {
        val r = http.get(url)
        if (r.status.isSuccess()) r.readRawBytes() else null
    } catch (e: CancellationException) { throw e } catch (e: Throwable) { null }

    /** A plain multipart POST of text fields to `/api/v1[path]` (the site's screenshot request sends `generate` this way). */
    suspend fun postFields(path: String, fields: Map<String, String>): ApiResponse {
        suspend fun once(token: String?): ApiResponse {
            val r = http.submitFormWithBinaryData(
                url = "$apiOrigin/api/v1$path",
                formData = io.ktor.client.request.forms.formData { fields.forEach { (k, v) -> append(k, v) } },
            ) {
                header(HttpHeaders.Accept, "application/json")
                if (token != null) header(HttpHeaders.Authorization, "Bearer $token")
            }
            return ApiResponse(r.status.value, r.bodyAsText())
        }
        val first = once(accessToken())
        if (first.status != 401 || session == null) return first
        refresh(force = true)
        return once(session?.accessToken)
    }

    /** Linked login providers (`GET /auth/v1/user` → `identities[].provider`, what the site's `getUserIdentities` reads). */
    fun playSound(url: String) = platform.playSound(url)

    /** A plain JSON POST to another host (the ChatGPT device-code poll goes straight to auth.openai.com, as on the site). */
    suspend fun postExternal(url: String, body: String): ApiResponse {
        val r = http.request(url) { this.method = io.ktor.http.HttpMethod.Post; contentType(ContentType.Application.Json); setBody(body) }
        return ApiResponse(r.status.value, r.bodyAsText())
    }

    suspend fun identities(): List<String> {
        val token = accessToken() ?: return emptyList()
        val r = http.get("$supabaseUrl/auth/v1/user") {
            header("apikey", supabaseKey)
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        if (r.status.value !in 200..299) return emptyList()
        val root = kotlinx.serialization.json.Json.parseToJsonElement(r.bodyAsText()) as? kotlinx.serialization.json.JsonObject ?: return emptyList()
        return (root["identities"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { ((it as? kotlinx.serialization.json.JsonObject)?.get("provider") as? kotlinx.serialization.json.JsonPrimitive)?.content } ?: emptyList()
    }

    fun signOut() {
        val s = session
        refreshJob?.cancel()
        session = null
        platform.sessionStore.clearSession()
        platform.sessionStore.savePkceVerifier(null)
        _state.value = AuthState.SignedOut()
        if (s != null) scope.launch {
            // Best effort: revoke this session server-side.
            runCatching {
                http.post("$supabaseUrl/auth/v1/logout") {
                    parameter("scope", "local")
                    header("apikey", supabaseKey)
                    header(HttpHeaders.Authorization, "Bearer ${s.accessToken}")
                }
            }
        }
    }

    // ---- internals ----

    private suspend fun exchange(code: String) {
        try { doExchange(code) } finally { exchanging = false }
    }

    private suspend fun doExchange(code: String) {
        val verifier = platform.sessionStore.loadPkceVerifier()
        if (verifier == null) return fail("Sign-in expired. Please try again.")
        val response = try {
            http.post("$supabaseUrl/auth/v1/token") {
                parameter("grant_type", "pkce")
                header("apikey", supabaseKey)
                header(HttpHeaders.Authorization, "Bearer $supabaseKey")
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("auth_code", code); put("code_verifier", verifier) }.toString())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            return fail("Couldn't reach websim. Check your connection and try again.")
        }
        if (!response.status.isSuccess()) return fail(errorMessage(response))
        val tokens = runCatching { json.decodeFromString<TokenResponse>(response.bodyAsText()) }.getOrNull()
            ?: return fail("Unexpected response from websim.")
        platform.sessionStore.savePkceVerifier(null)
        val s = adopt(tokens)
        publishSignedIn(s, username = null)
        scheduleRefresh()
        loadProfile()
    }

    /** Refreshes the session (single-flight). */
    private suspend fun refresh(force: Boolean): RefreshResult = lock.withLock {
        val current = session ?: return RefreshResult.Terminal
        // Someone else may have refreshed while we waited for the lock.
        if (!force && current.expiresAt - nowSeconds() > refreshMarginSeconds) return RefreshResult.Ok
        val response = try {
            http.post("$supabaseUrl/auth/v1/token") {
                parameter("grant_type", "refresh_token")
                header("apikey", supabaseKey)
                header(HttpHeaders.Authorization, "Bearer $supabaseKey")
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("refresh_token", current.refreshToken) }.toString())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            return RefreshResult.Transient
        }
        when {
            response.status.isSuccess() -> {
                val tokens = runCatching { json.decodeFromString<TokenResponse>(response.bodyAsText()) }.getOrNull()
                    ?: return RefreshResult.Transient
                val s = adopt(tokens)
                publishSignedIn(s, username = (state.value as? AuthState.SignedIn)?.user?.username)
                RefreshResult.Ok
            }
            // The refresh token was rejected (revoked, reused, session gone): sign-in is over.
            response.status.value in 400..499 && response.status.value != 429 -> {
                session = null
                platform.sessionStore.clearSession()
                _state.value = AuthState.SignedOut(error = "Your session expired. Please sign in again.")
                RefreshResult.Terminal
            }
            else -> RefreshResult.Transient
        }
    }

    private fun scheduleRefresh() {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            var backoff = 15L
            while (isActive) {
                val s = session ?: return@launch
                val wait = s.expiresAt - nowSeconds() - refreshMarginSeconds
                if (wait > 0) delay(wait * 1000)
                when (refresh(force = false)) {
                    RefreshResult.Ok -> backoff = 15L
                    RefreshResult.Transient -> { delay(backoff * 1000); backoff = minOf(backoff * 2, 300L) }
                    RefreshResult.Terminal -> return@launch
                }
            }
        }
    }

    private fun adopt(t: TokenResponse): Session {
        val s = Session(
            accessToken = t.accessToken,
            refreshToken = t.refreshToken,
            expiresAt = t.expiresAt ?: (nowSeconds() + t.expiresIn),
            userId = t.user?.id ?: session?.userId.orEmpty(),
            email = t.user?.email ?: session?.email,
        )
        session = s
        platform.sessionStore.saveSession(json.encodeToString(Session.serializer(), s))
        return s
    }

    private fun publishSignedIn(s: Session, username: String?) {
        val prev = (_state.value as? AuthState.SignedIn)?.user?.takeIf { it.id == s.userId }
        _state.value = AuthState.SignedIn(AuthUser(s.userId, username, s.email, prev?.avatarUrl, prev?.isAdmin ?: false))
    }

    private suspend fun loadProfile() {
        val token = accessToken() ?: return
        val response: HttpResponse = try {
            http.get("$apiOrigin/api/v1/user") { header(HttpHeaders.Authorization, "Bearer $token") }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            return
        }
        if (!response.status.isSuccess()) return
        val user = runCatching { json.decodeFromString<ProfileResponse>(response.bodyAsText()).user }.getOrNull() ?: return
        val s = session ?: return
        _state.value = AuthState.SignedIn(AuthUser(user.id.ifEmpty { s.userId }, user.username, s.email, user.avatarUrl, user.isAdmin == true))
    }

    /** Downloads a profile image (https only, size-capped). No credentials are attached. */
    suspend fun fetchImage(url: String): ByteArray? {
        if (!url.startsWith("https://")) return null
        return try {
            val r = http.get(url)
            if (!r.status.isSuccess()) null else r.readRawBytes().takeIf { it.size <= 4_000_000 }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            null
        }
    }

    private fun fail(message: String) {
        platform.sessionStore.savePkceVerifier(null)
        _state.value = AuthState.SignedOut(error = message)
    }

    private suspend fun errorMessage(response: HttpResponse): String {
        val e = runCatching { json.decodeFromString<SupabaseError>(response.bodyAsText()) }.getOrNull()
        return e?.errorDescription ?: e?.msg ?: e?.message ?: e?.error ?: "Sign-in failed (${response.status.value})."
    }

    companion object {
        /** A request slower than this is reported as an anomaly (developer setting). */
        const val SLOW_API_MS = 4000L
        private const val TIKTOK_CONNECT_PATH = "/auth/connect/tiktok"
        fun defaultHttpClient() = HttpClient {
            expectSuccess = false
            install(HttpTimeout) { requestTimeoutMillis = 20_000; connectTimeoutMillis = 10_000 }
            install(WebSockets) { pingIntervalMillis = 20_000 }
        }
    }
}
