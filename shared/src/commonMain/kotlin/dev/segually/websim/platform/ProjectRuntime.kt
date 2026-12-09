package dev.segually.websim.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.ktor.http.decodeURLQueryComponent

/**
 * What a project page runs. The embedded browser (Android WebView, desktop Chromium/JCEF) loads [HOST_URL], which the platform
 * answers itself with [ProjectRuntimeHost.page]: the app's own host for the project (`projecthost.js`), holding the project's
 * `iframe#contentWindow` and answering its `postMessage` bridge. Nothing of the site's own page is used.
 */
class ProjectRunSpec(
    val projectId: String,
    /** A specific revision, or null for the live one. */
    val version: Int?,
    /** The signed-in user's access token (host calls to the API carry it). Empty when signed out. */
    val token: String,
    val dark: Boolean,
    /** Cookies for `websim.com` (the site's session cookie), set by the host page itself before it starts. */
    val cookies: List<Pair<String, String>>,
    /** Things only the app can do, raised by the host: `(verb, json)`. See [ProjectRuntimeHost.NATIVE]. */
    val onNative: (verb: String, json: String) -> Unit,
    /** The host page's HTML (see [ProjectRuntimeHost.page]). */
    val html: String,
    /** Secret of this page load: only the host page holds it, so only the host page can raise native verbs (not the project's frame). */
    val nonce: String = "",
    /** The build session's live preview (sandbox url, reload nonce) shown instead of a saved revision. */
    val preview: PreviewSpec? = null,
)

/** A build session's sandbox preview: [url] is the session's `preview_url`, reloaded for each new [nonce]; uploads go to [projectId]/[projectVersion]. */
data class PreviewSpec(val url: String, val nonce: Int, val projectId: String, val projectVersion: Int, val token: String? = null) {
    fun json() = "{\"url\":${quote(url)},\"token\":${token?.let { quote(it) } ?: "null"},\"nonce\":$nonce,\"projectId\":${quote(projectId)},\"projectVersion\":$projectVersion}"
}

/** Lets the app talk back into the host page (the notification sheet's answer, a refreshed token). */
class ProjectRuntimeControl {
    var evaluate: ((String) -> Unit)? = null
    fun setToken(token: String, cookies: List<Pair<String, String>> = emptyList()) {
        val jar = cookies.joinToString(",", "[", "]") { "[${quote(it.first)},${quote(it.second)}]" }
        evaluate?.invoke("window.__wsSetToken&&window.__wsSetToken(${quote(token)},$jar)")
    }
    /** Shows another revision (null: the latest) in the running host, without recreating the browser. */
    fun reload(version: Int?) { evaluate?.invoke("window.__wsReload&&window.__wsReload(${version ?: "null"})") }
    /** Shows the build session's live preview (reloads for each new [nonce]). */
    fun preview(p: PreviewSpec) { evaluate?.invoke("window.__wsPreview&&window.__wsPreview(${p.json()})") }
    /** The sandbox write of an upload's bytes finished (`error` null) or failed. */
    fun sandboxDone(id: String, error: String?) { evaluate?.invoke("window.__wsSandboxDone&&window.__wsSandboxDone(${quote(id)},${error?.let { quote(it) } ?: "null"})") }
    /** Developer setting "Inset": rounds the project frame corners. */
    fun setInset(on: Boolean) { evaluate?.invoke("window.__wsInset&&window.__wsInset($on)") }
    fun answerNotifications(answer: String) { evaluate?.invoke("window.__wsNotificationAnswer&&window.__wsNotificationAnswer(${quote(answer)})") }
}

/**
 * The desktop runtime is a heavyweight (native) browser surface that paints above Compose, so any Compose overlay that
 * overlaps the player (comment drawer, menus, dialogs) must hide it while open: call [Cover] with `active` from the overlay.
 */
object ProjectOverlay {
    var depth by androidx.compose.runtime.mutableIntStateOf(0)
    val covered: Boolean get() = depth > 0

    @Composable
    fun Cover(active: Boolean = true) {
        if (!active) return
        androidx.compose.runtime.DisposableEffect(Unit) { depth++; onDispose { depth-- } }
    }
}

interface ProjectRuntime {
    /** Shows the project filling [modifier]; reloads when [ProjectRunSpec.projectId]/[version] change and tears the browser down on leaving. */
    @Composable
    fun Render(spec: ProjectRunSpec, control: ProjectRuntimeControl, modifier: Modifier)
}

object ProjectRuntimeHost {
    /** The host page lives at the site's own origin so the project sees the real host origin and a websim Referer. */
    const val HOST_URL = "https://websim.com/__ws_host"
    const val NATIVE = "https://websim.com/__ws_native/"

    /** A fresh secret for one host page load (random UUIDs: secure random on the JVM and Android). */
    @OptIn(kotlin.uuid.ExperimentalUuidApi::class)
    fun newNonce(): String = kotlin.uuid.Uuid.random().toString() + kotlin.uuid.Uuid.random().toString()

    /** Whether [url] is an app-native call at all (right or wrong secret); such a request is never passed on to the network. */
    fun isNative(url: String) = url.startsWith(NATIVE)

    /** `https://websim.com/__ws_native/<nonce>/<verb>?p=<json>` → (verb, json); null for a wrong or missing nonce. */
    fun parseNative(url: String, nonce: String): Pair<String, String>? {
        if (nonce.isEmpty() || !url.startsWith("$NATIVE$nonce/")) return null
        val rest = url.removePrefix("$NATIVE$nonce/")
        val verb = rest.substringBefore('?')
        val p = rest.substringAfter("p=", "").substringBefore('&').let { runCatching { it.decodeURLQueryComponent() }.getOrDefault("") }
        return verb to p.ifEmpty { "{}" }
    }

    fun page(js: String, spec: ProjectRunSpec): String {
        val cfg = "{\"projectId\":${quote(spec.projectId)},\"cookies\":[${spec.cookies.joinToString(",") { "[${quote(it.first)},${quote(it.second)}]" }}],\"version\":${spec.version ?: "null"},\"token\":${quote(spec.token)},\"dark\":${spec.dark},\"nonce\":${quote(spec.nonce)}${spec.preview?.let { ",\"preview\":${it.json()}" } ?: ""}}"
        return "<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
            "<style>html,body{margin:0;height:100%;background:${if (spec.dark) "#171717" else "#f3f4f6"};overflow:hidden}</style></head><body>" +
            "<script>window.__WS=$cfg</script><script>$js</script></body></html>"
    }
}

private fun quote(s: String): String = buildString {
    append('"')
    for (c in s) when (c) {
        '"' -> append("\\\""); '\\' -> append("\\\\"); '\n' -> append("\\n"); '\r' -> append("\\r"); '<' -> append("\\u003c")
        else -> append(c)
    }
    append('"')
}
