package dev.segually.websim.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.segually.websim.data.AppServices
import dev.segually.websim.data.ProjectEntry
import dev.segually.websim.platform.ProjectRunSpec
import dev.segually.websim.platform.ProjectRuntimeControl
import dev.segually.websim.platform.ProjectRuntimeHost
import dev.segually.websim.resources.Res
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.components.popIn
import dev.segually.websim.ui.components.tapNoRipple
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.jsonObject

/**
 * The project itself, running: the app's own host (`projecthost.js`) around the project's frame, in an embedded browser. Where
 * the platform has none the screenshot stands in, as before. Things only the app can do come back from the host as
 * `(verb, json)` and are answered here.
 */
@OptIn(org.jetbrains.compose.resources.ExperimentalResourceApi::class)
@Composable
internal fun ProjectPlayer(entry: ProjectEntry, services: AppServices, modifier: Modifier, scale: ContentScale, live: dev.segually.websim.data.LivePreview? = null) {
    val preview = live?.spec
    val runtime = services.api.platform.projectRuntime
    val p = entry.project
    if (runtime == null || p == null) { PlayerThumb(entry, services, modifier, scale); return }
    val dark = WsTheme.colors.dark
    val version = entry.revision?.version?.takeIf { it != p.currentVersion }
    val js by produceState<String?>(null) { value = runCatching { Res.readBytes("files/projecthost.js").decodeToString() }.getOrNull() }
    // A failed token refresh (offline, a hiccup) must not leave the project on its thumbnail: run it signed out rather than not at all.
    val token by produceState<String?>(null, p.id) { value = runCatching { services.api.accessToken().orEmpty() }.getOrDefault("") }
    val cookies by produceState<List<Pair<String, String>>?>(null, p.id) { value = runCatching { services.api.siteCookies() }.getOrDefault(emptyList()) + ("theme" to dev.segually.websim.theme.ThemeChoice.mode) }
    val control = remember(p.id) { ProjectRuntimeControl() }
    val liveRef = androidx.compose.runtime.rememberUpdatedState(live)
    val chunks = remember(p.id) { mutableMapOf<String, Array<String?>>() }
    val uri = LocalUriHandler.current
    val scope = services.appScope
    var ask by remember(p.id) { mutableStateOf<Pair<String, String>?>(null) }
    var hostReady by remember(p.id) { mutableStateOf(false) }
    val onNative = remember(p.id) {
        { verb: String, json: String ->
            val o = runCatching { Json.parseToJsonElement(json).jsonObject }.getOrDefault(JsonObject(emptyMap()))
            fun s(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
            scope.launch {
                when (verb) {
                    "loaded" -> hostReady = true
                    // An upload from the running project while a build session shows: its bytes arrive in pieces and are written into the sandbox.
                    "sandboxChunk" -> {
                        val id = s("id") ?: return@launch; val n = (o["n"] as? JsonPrimitive)?.intOrNull ?: 1; val i = (o["i"] as? JsonPrimitive)?.intOrNull ?: 0
                        val pieces = chunks.getOrPut(id) { arrayOfNulls<String>(n) }
                        pieces[i] = s("data") ?: ""
                        if (pieces.all { it != null }) {
                            chunks.remove(id)
                            val session = liveRef.value?.session
                            val name = s("name") ?: "file"
                            if (session == null) control.sandboxDone(id, "The build session is not connected")
                            else runCatching { session.uploadToSandbox(name, pieces.joinToString(""), (o["size"] as? JsonPrimitive)?.longOrNull ?: 0L) }
                                .onSuccess { session.checkpoint("Upload $name"); control.sandboxDone(id, null) }
                                .onFailure { control.sandboxDone(id, it.message ?: "Upload failed") }
                        }
                    }
                    "gpu" -> println("[websim] WebGL renderer: " + (s("renderer") ?: "unknown"))
                    "open" -> s("url")?.takeIf { it.startsWith("http") }?.let { runCatching { uri.openUri(it) } }
                    "navigate" -> when (s("type")) {
                        "project" -> s("project_id")?.let { services.openProjectById(it) }
                        "slug" -> runCatching { services.api.projectBySlug(s("username") ?: "", s("slug") ?: "") }.getOrNull()?.project?.id?.let { services.openProjectById(it) }
                        "profile" -> services.openProfileOf(s("username"))
                    }
                    "toast", "error" -> (s("error") ?: s("message"))?.let { services.showToast(it) }
                    "login" -> services.showToast("Sign in to do that")
                    "paywall" -> services.showToast("You’re out of credits")
                    "composer" -> services.projectTab = "comments"
                    "comments" -> services.commentsTick++
                    "notifications" -> {
                        val title = s("title") ?: "this project"
                        if ((o["recentlyDeclined"] as? JsonPrimitive)?.booleanOrNull == true) {
                            var acted = false
                            services.showToast("You turned down notifications from $title recently", action = "Turn on" to { acted = true; ask = (s("projectId") ?: p.id) to title })
                            delay(8000)
                            if (!acted) control.answerNotifications("cooldown")
                        } else ask = (s("projectId") ?: p.id) to title
                    }
                }
            }
            Unit
        }
    }
    // The access token is refreshed in the background; the host gets each new one.
    // (an exception here must not end the loop: a long session would then run on an expired token)
    LaunchedEffect(p.id) { while (true) { delay(5 * 60_000L); runCatching { services.api.accessToken()?.let { control.setToken(it, services.api.siteCookies()) } } } }
    val t = token; val code = js; val jar = cookies
    if (t == null || code == null || jar == null) { dev.segually.websim.ui.components.PlayerSkeleton(modifier); return }
    // The browser is created for the version shown first and reused: a later version (History, or the builder's next revision)
    // is handed to the running host, which rebuilds only the project's frame — no new browser, no new host page.
    val spec = remember(p.id, dark, code) {
        val nonce = ProjectRuntimeHost.newNonce()
        val s = ProjectRunSpec(p.id, version, t, dark, jar, onNative, "", nonce, preview)
        ProjectRunSpec(p.id, version, t, dark, jar, onNative, ProjectRuntimeHost.page(code, s), nonce, preview)
    }
    var applied by remember(spec) { mutableStateOf(version) }
    var appliedPreview by remember(spec) { mutableStateOf(preview) }
    // A build session's live preview replaces the revision while it lasts (a new nonce reloads it); without one, the shown revision follows `version`.
    LaunchedEffect(spec, version, preview, hostReady) {
        if (!hostReady) return@LaunchedEffect
        if (preview != appliedPreview) {
            appliedPreview = preview
            if (preview != null) control.preview(preview) else { applied = version; control.reload(version) }
        } else if (preview == null && version != applied) { applied = version; control.reload(version) }
    }
    val inset = dev.segually.websim.data.DevSettings.inset
    LaunchedEffect(hostReady, inset) { if (hostReady) control.setInset(inset) }
    // A placeholder fills the frame until the project's page reports it has loaded (the embedded browser behind it starts blank); a project that never reports isn't hidden forever.
    var gaveUp by remember(p.id) { mutableStateOf(false) }
    LaunchedEffect(p.id) { delay(20_000); gaveUp = true; if (!hostReady) dev.segually.websim.data.Anomalies.report("project", "${p.id} never reported ready after 20s") }
    val openedAt = remember(p.id) { kotlin.time.TimeSource.Monotonic.markNow() }
    LaunchedEffect(hostReady) { if (hostReady) openedAt.elapsedNow().inWholeMilliseconds.let { if (it > 8000 && !gaveUp) dev.segually.websim.data.Anomalies.report("project", "${p.id} took ${it}ms to load") } }
    val showShell = !hostReady && !gaveUp
    if (showShell) dev.segually.websim.platform.ProjectOverlay.Cover()
    Box(modifier) {
        runtime.Render(spec, control, Modifier.matchParentSize())
        if (showShell) dev.segually.websim.ui.components.PlayerSkeleton(Modifier.matchParentSize())
    }
    ask?.let { (pid, title) ->
        val c = WsTheme.colors
        val shape = RoundedCornerShape(12.dp)
        val close = { a: String -> ask = null; control.answerNotifications(a) }
        dev.segually.websim.platform.ProjectOverlay.Cover()
        Dialog(onDismissRequest = { close("declined") }) {
            Column(Modifier.popIn().width(450.dp).clip(shape).background(if (c.dark) Color(0xFF1B1B1D) else Color.White).padding(24.dp)) {
                BasicText("Allow notifications from $title?", style = wsText(18f, 24f, 700, c.titleStrong))
                BasicText("It will be able to send notifications to your websim inbox — the same place as likes, comments, and follows. You can mute it at any time from its notifications, its project page, or Settings.", modifier = Modifier.padding(top = 8.dp), style = wsText(14f, 20f, 400, c.muted))
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp, Alignment.End)) {
                    BasicText("Not now", modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (c.dark) Color(0xFF262626) else Color(0xFFF0F0F3)).tapNoRipple { close("declined") }.padding(horizontal = 14.dp, vertical = 8.dp), style = wsText(14f, 20f, 500, c.text))
                    BasicText("Allow", modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFF3E63DD)).tapNoRipple {
                        scope.launch {
                            runCatching { services.api.setSubscription(pid, true) }
                                .onSuccess { services.showToast("Notifications on for $title", success = true); close("granted") }
                                .onFailure { services.showToast("Could not turn on notifications"); close("error") }
                        }
                    }.padding(horizontal = 14.dp, vertical = 8.dp), style = wsText(14f, 20f, 500, Color.White))
                }
            }
        }
    }
}
