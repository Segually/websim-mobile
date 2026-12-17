package dev.segually.websim.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * `POST /builder/sessions` answer. Verified live:
 * `{}` creates a project, `{project_id, project_version, version_picked: true}` opens one for editing and
 * `{project_id, project_version, remix: true}` remixes it into a new project (`project_id` here is the new one).
 */
data class BuilderInfo(val projectId: String, val version: Int, val wsUrl: String, val previewUrl: String?, val previewToken: String? = null, val local: Boolean = false, val remote: Boolean = false)

/** One row of `GET /projects/:id/revisions` (`data[].project_revision` + `data[].site.prompt.text`). */
data class RevisionRow(val id: String, val version: Int, val draft: Boolean, val screenshot: String?, val prompt: String?, val from: Int? = null)

/**
 * A local agent's tool call waiting for an answer (`permission_request`): [command] is what a shell tool would run, [path] the file an edit
 * touches, [risky] and [reason] why the harness's pattern check wouldn't allow it on its own, and [alwaysLabel] what "always allow" would cover.
 */
class PermissionRequest(val id: String, val title: String, val kind: String?, val command: String?, val path: String?, val risky: Boolean, val reason: String?, val alwaysLabel: String?)

class TurnCost(val usd: Double, val model: String?, val totalTokens: Long?, val cachedTokens: Long?, val requests: Int?)

/** The site's `fa`: more decimals for small amounts. */
fun formatUsd(v: Double): String {
    fun fixed(d: Int): String {
        var scale = 1L; repeat(d) { scale *= 10 }
        val n = kotlin.math.round(v * scale).toLong()
        val whole = n / scale; val frac = (n % scale).toString().padStart(d, '0')
        return "$$whole.$frac"
    }
    return when { v < 0.001 -> fixed(6); v < 0.01 -> fixed(4); v < 1 -> fixed(3); else -> fixed(2) }
}

/** The site's `Intl.NumberFormat("en-US", {notation: "compact"})` for values from 1000: 12K, 1.5M. */
fun compactTokens(n: Long): String = when {
    n < 1000 -> "$n"
    n < 1_000_000 -> compactUnit(n / 1000.0, "K")
    n < 1_000_000_000 -> compactUnit(n / 1_000_000.0, "M")
    else -> compactUnit(n / 1_000_000_000.0, "B")
}
private fun compactUnit(v: Double, unit: String): String {
    val r = kotlin.math.round(v * 10) / 10
    return (if (r % 1.0 == 0.0) r.toLong().toString() else r.toString()) + unit
}

sealed interface ChatMsg {
    /** A file sent with a prompt; [image] holds the bytes of images only (the site shows those as 64px thumbnails, other files as name chips). */
    class Attached(val name: String, val image: ByteArray?)
    data class User(val text: String, val files: List<Attached> = emptyList()) : ChatMsg
    data class Agent(val text: String) : ChatMsg
    data class Thought(val text: String) : ChatMsg
    data class Tool(val id: String, val title: String, val status: String, val detail: String = "") : ChatMsg
    /** What a turn cost: credits (the default summary) and, from `turn_usage`, the provider's USD, tokens and requests (the "builder cost debug" view). */
    data class Usage(val credits: Int, val cost: TurnCost? = null) : ChatMsg
    data class Notice(val text: String) : ChatMsg
}

/**
 * The builder chat over the ACP websocket (frames read from the site's own traffic):
 * `session_ready` → we send `turn_autosave`, `runtime_config`, `replay`; prompts go out as the JSON-RPC
 * `session/prompt`; replies stream back as `session/update`; `turn_usage` / `turn_end` / `save_status` close a turn.
 */
class BuilderChat(private val api: WebsimApi, private val scope: CoroutineScope, val info: BuilderInfo) {
    val messages = mutableStateListOf<ChatMsg>()
    var busy by mutableStateOf(false)
        private set
    var connected by mutableStateOf(false)
        private set
    var version by mutableStateOf(info.version)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** The composer takes the keyboard focus once, when the builder opens (not again each time the Build tab is shown). */
    var composerFocused = false

    /** A version whose index.html the Assets tab should open (History → View source). */
    var sourceVersion by mutableStateOf<Int?>(null)

    /** `session_ready.inboxAttachments`: whether the agent takes files staged through `inbox-attachments`. */
    var inboxAttachments by mutableStateOf(false)
        private set

    /** `session_ready.modelId` / `models`: the agent in use and the ids this session accepts (empty = the site's credit-billed defaults). */
    var model by mutableStateOf<String?>(null)
        private set
    var availableModels by mutableStateOf<List<String>>(emptyList())
        private set
    private var modelReq: String? = null
    private var modelBefore: String? = null

    /** `{websim:"set_model", modelId}`: shown at once, put back if the bridge refuses. */
    fun setModel(id: String, onFailed: (String) -> Unit = {}) {
        if (id == model) return
        val req = "req-m${randomId().take(6)}"
        modelReq = req; modelBefore = model; model = id
        scope.launch {
            runCatching { write(buildJsonObject { put("websim", "set_model"); put("modelId", id); put("id", req) }) }
                .onFailure { model = modelBefore; modelReq = null; onFailed("Couldn't switch the agent") }
        }
    }

    /**
     * The site's live preview: while a build session is open the project's frame shows the sandbox's own preview (`preview_url`)
     * instead of a saved revision, reloaded (`?r=<nonce>`) whenever the workspace changes: after the runtime is configured, after a
     * finished edit that changed the file list (`list_files`), and when the project is updated from elsewhere.
     */
    var previewNonce by mutableStateOf(0)
        private set
    /** The replay is done and the preview may show (the site's `previewReady`). */
    var previewReady by mutableStateOf(false)
        private set
    /** Workspace changes the session hasn't saved as a revision yet (the site's `revisionState.unsaved`). */
    var unsaved by mutableStateOf(false)
        private set
    /** The site's builder view (`Xo`): the sandbox's preview shows while a turn runs or changes are unsaved, otherwise the saved revision. */
    val takesOver get() = previewReady && (busy || unsaved)
    private var pendingReseed: Int? = null

    /** Local agent: the tool calls waiting for the user's answer. */
    val permissions = mutableStateListOf<PermissionRequest>()
    /** What the local agent is told to do about tool calls: "skip" (developer setting) wins over "ask" / "auto". */
    val permissionMode: String get() = if (DevSettings.localSkipPermissions) "skip" else DevSettings.localPermissionMode

    /** Tells the local agent's harness the current mode (on connect, and whenever it or the developer setting changes). */
    fun syncPermissionMode() {
        if (!info.local) return
        scope.launch { runCatching { write(buildJsonObject { put("websim", "permission_mode"); put("mode", permissionMode) }) } }
    }

    fun setPermissionMode(mode: String) { DevSettings.changeLocalPermissionMode(mode); syncPermissionMode() }

    /** [decision]: "once", "always" (the request's [PermissionRequest.alwaysLabel]), "auto" (allow this one and switch to auto mode) or "deny". */
    fun answerPermission(id: String, decision: String) {
        permissions.removeAll { it.id == id }
        if (decision == "auto") DevSettings.changeLocalPermissionMode("auto")
        scope.launch { runCatching { write(buildJsonObject { put("websim", "permission_response"); put("requestId", id); put("decision", decision) }) } }
    }

    /** The revision the agent's workspace holds (`seed_status` / `save_status` / `reseed_status`); only the local agent reports it. */
    var workspaceVersion by mutableStateOf<Int?>(null)
        private set

    /**
     * Local agent: the workspace follows the revision in focus. `reseed` resets it to [v]'s files (the shim waits for a running turn
     * and its save first); the preview reloads once it is done.
     */
    fun reseed(v: Int) {
        if (!info.local) return
        val held = workspaceVersion
        if (held == null) { pendingReseed = v; return } // not seeded yet: apply once it is
        if (v == held) return
        scope.launch {
            val r = runCatching { control(buildJsonObject { put("websim", "reseed"); put("projectId", info.projectId); put("version", v) }, 180_000) }.getOrNull()
            if (r?.get("phase").str() == "done") { workspaceVersion = v; version = v; unsaved = false; previewNonce++ }
            else messages += ChatMsg.Notice(r?.get("message").str() ?: "Couldn't switch the workspace to v$v.")
        }
    }

    private val toolKinds = mutableMapOf<String, String>()
    private var filesSig: String? = null
    private var filesJob: Job? = null
    private var seeded = false
    private var ctlId = 0
    private val pendingControl = mutableMapOf<String, kotlinx.coroutines.CompletableDeferred<JsonObject>>()

    /** A control frame with an `id`, answered by the `*_status` frame carrying the same id. */
    private suspend fun control(frame: JsonObject, timeoutMs: Long): JsonObject? {
        val id = "ctl-${ctlId++}"
        val answer = kotlinx.coroutines.CompletableDeferred<JsonObject>()
        pendingControl[id] = answer
        return try {
            write(JsonObject(frame + ("id" to JsonPrimitive(id))))
            kotlinx.coroutines.withTimeoutOrNull(timeoutMs) { answer.await() }
        } finally { pendingControl.remove(id) }
    }

    /** One second after an edit finished (the site's `oo`): the preview reloads if the sandbox's file list (path, size, mtime) changed. */
    private fun checkFiles() {
        if (filesJob?.isActive == true) return
        filesJob = scope.launch {
            kotlinx.coroutines.delay(1000)
            val r = runCatching { control(buildJsonObject { put("websim", "list_files") }, 30_000) }.getOrNull()
            val files = r?.takeIf { it["phase"].str() == "done" }?.get("files") as? JsonArray
            val sig = files?.joinToString("\n") { f -> val o = f as? JsonObject; "${o?.get("path").str()}\u0000${o?.get("size").str()}\u0000${o?.get("mtime").str()}" }
                ?.lines()?.sorted()?.joinToString("\n")
            if (files == null || sig != filesSig) { filesSig = sig; previewNonce++; unsaved = true }
        }
    }

    /** The site's `client.uploadFile`: writes an upload's bytes (base64) into the sandbox's workspace. */
    suspend fun uploadToSandbox(path: String, base64: String, size: Long) {
        val r = control(buildJsonObject { put("websim", "upload"); put("path", path); put("data", base64); put("size", size) }, 60_000) ?: error("Timed out uploading $path")
        if (r["phase"].str() != "done" || r["path"].str() == null) error(r["message"].str() ?: "Upload failed")
        unsaved = true
    }

    private var checkpointJob: Job? = null
    /** The site's `scheduleSandboxCheckpoint`: two seconds after the last workspace write, a save revision with [message]. */
    fun checkpoint(message: String) {
        checkpointJob?.cancel()
        checkpointJob = scope.launch {
            kotlinx.coroutines.delay(2000)
            runCatching { write(buildJsonObject { put("websim", "save"); put("projectId", info.projectId); put("projectVersion", info.version); put("message", message) }) }
        }
    }

    private var sessionId: String? = null
    private var socket: io.ktor.client.plugins.websocket.DefaultClientWebSocketSession? = null
    private var job: Job? = null
    private var reqId = 0
    private var replaying = false
    private var lastCredits = 0
    private var lastCost: TurnCost? = null
    private val json = Json { ignoreUnknownKeys = true }

    fun start() {
        job = scope.launch {
            runCatching {
                api.websocket(info.wsUrl) {
                    socket = this
                    for (frame in incoming) {
                        val text = when (frame) { is Frame.Text -> frame.readText(); is Frame.Binary -> frame.data.decodeToString(); else -> null } ?: continue
                        onFrame?.invoke(text)
                        // The replay batches several JSON objects into one frame, one per line.
                        text.lineSequence().filter { it.isNotBlank() }.forEach { line -> runCatching { handle(json.parseToJsonElement(line).jsonObject) } }
                    }
                }
            }.onFailure { error = it.message ?: "Connection failed" }
            connected = false; busy = false; socket = null; permissions.clear()
        }
    }

    /** The project's live version, once known (the session answer only carries the version it was opened on). */
    fun adopt(v: Int) { version = v }

    fun stop() { job?.cancel(); job = null }

    /** Sends a prompt; the user bubble is added locally (the site does the same). */
    fun send(text: String, files: List<dev.segually.websim.platform.PickedFile> = emptyList(), onFailed: (String) -> Unit = {}) {
        val sid = sessionId ?: return
        if ((text.isBlank() && files.isEmpty()) || busy) return
        busy = true; error = null
        scope.launch {
            // Same order as the site: stage every file first, then send the prompt with their descriptors.
            val staged = try { files.map { api.inboxAttachment(info.projectId, it.name, it.mime, it.bytes) } } catch (t: Throwable) {
                busy = false; onFailed("Couldn't upload the file: ${t.message}. Your message wasn't sent."); return@launch
            }
            messages += ChatMsg.User(text, files.map { ChatMsg.Attached(it.name, if (it.mime.startsWith("image/")) it.bytes else null) })
            transmit(sid, text, staged)
        }
    }

    private suspend fun transmit(sid: String, text: String, staged: List<JsonObject>) {
        val frame = buildJsonObject {
            put("jsonrpc", "2.0"); put("id", 1 + reqId++)
            put("method", "session/prompt")
            put("params", buildJsonObject {
                put("sessionId", sid)
                put("prompt", buildJsonArray { add(buildJsonObject { put("type", "text"); put("text", text) }) })
                put("_meta", buildJsonObject { put("submissionId", randomId()); if (staged.isNotEmpty()) put("attachments", buildJsonArray { staged.forEach { add(it) } }) })
            })
        }
        socket?.send(Frame.Text(frame.toString()))
    }

    private suspend fun write(o: JsonObject) { socket?.send(Frame.Text(o.toString())) }

    /** Test hook: sees every raw frame. */
    var onFrame: ((String) -> Unit)? = null

    private suspend fun handle(o: JsonObject) {
        val kind = o["websim"].str()
        if (kind != null && kind.endsWith("_status")) o["id"].str()?.let { id -> pendingControl[id]?.let { it.complete(o); return } }
        when (kind) {
            "session_ready" -> {
                sessionId = o["sessionId"].str(); connected = true
                inboxAttachments = (o["inboxAttachments"] as? JsonPrimitive)?.booleanOrNull == true
                if (modelReq == null) o["modelId"].str()?.let { model = it }
                availableModels = (o["models"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { it.str() } ?: emptyList()
                write(buildJsonObject { put("websim", "turn_autosave"); put("enabled", true); put("promote", true); put("projectId", info.projectId); put("projectVersion", info.version) })
                // The site configures the preview runtime only on bridges that inject it (bridgeVersion >= 1).
                if (((o["bridgeVersion"] as? JsonPrimitive)?.intOrNull ?: 0) >= 1) write(buildJsonObject { put("websim", "runtime_config"); put("hostOrigin", "https://websim.com"); put("projectId", info.projectId); put("id", "req-1") })
                syncPermissionMode()
                previewReady = true // the host logs in to the preview origin before it loads the frame
                replaying = true
                write(buildJsonObject { put("websim", "replay"); put("id", "req-2") })
            }
            "replay_user" -> o["text"].str()?.let { messages += ChatMsg.User(it) }
            "replay_status" -> replaying = false
            // `staleDocument`: the preview had already loaded before the runtime was configured, so it reloads.
            "runtime_config_status" -> if (o["phase"].str() == "done" && (o["staleDocument"] as? JsonPrimitive)?.booleanOrNull == true) previewNonce++
            // The project was changed elsewhere (another session, the site): this session now has its latest version.
            "project_updated" -> if (o["kept"].let { (it as? JsonPrimitive)?.booleanOrNull } != true) {
                previewNonce++
                (o["version"] as? JsonPrimitive)?.intOrNull?.let { version = it }
            }
            "seed_status" -> if (o["phase"].str() == "done" && o["projectId"].str() == info.projectId) {
                (o["version"] as? JsonPrimitive)?.intOrNull?.let { version = it; workspaceVersion = it }
                if (!seeded) { seeded = true; previewNonce++ }
                pendingReseed?.also { pendingReseed = null }?.let { if (it != workspaceVersion) reseed(it) }
            }
            "turn_usage" -> {
                lastCredits = (o["creditsCharged"] as? JsonPrimitive)?.intOrNull ?: 0
                (o["costUsd"] as? JsonPrimitive)?.doubleOrNull?.let { usd ->
                    fun n(k: String) = (o[k] as? JsonPrimitive)?.longOrNull
                    lastCost = TurnCost(usd, o["model"].str(), n("totalTokens"), n("cachedInputTokens"), n("requestCount")?.toInt())
                }
            }
            "turn_end" -> {
                busy = false
                // With the "builder cost debug" setting the cost row shows even when no credits were charged, as on the site.
                if (lastCredits > 0 || (lastCost != null && DevSettings.builderCostDebug)) messages += ChatMsg.Usage(lastCredits, lastCost)
                lastCredits = 0; lastCost = null
            }
            "set_model_status" -> if (o["id"].str() == modelReq) {
                if (o["phase"].str() == null || o["phase"].str() == "done") { o["modelId"].str()?.let { model = it }; modelReq = null }
                else { model = modelBefore; modelReq = null; error = o["message"].str() ?: "Couldn't switch the agent" }
            }
            "save_status" -> when (o["phase"].str()) {
                "done" -> { unsaved = false; (o["version"] as? JsonPrimitive)?.intOrNull?.let { version = it; workspaceVersion = it } }
                "error" -> messages += ChatMsg.Notice(o["message"].str() ?: "Couldn't save the changes.")
            }
            // A remote agent server asks the app to make a websim call for it (it never holds the session).
            "store_request" -> scope.launch { runCatching { write(serveStoreRequest(WebsimRevisionStore(api), o)) } }
            "permission_request" -> {
                val id = o["requestId"].str() ?: return
                permissions.removeAll { it.id == id }
                permissions += PermissionRequest(
                    id, o["title"].str() ?: "Tool call", o["kind"].str(), o["command"].str(), o["path"].str(),
                    (o["risky"] as? JsonPrimitive)?.booleanOrNull == true, o["reason"].str(), o["alwaysLabel"].str(),
                )
            }
            "permission_resolved" -> o["requestId"].str()?.let { id -> permissions.removeAll { it.id == id } }
            "notice" -> messages += ChatMsg.Notice(o["message"].str() ?: return)
            // The local agent reports what stopped it (not installed, crashed) this way.
            "error" -> { busy = false; messages += ChatMsg.Notice(o["message"].str() ?: "The agent failed.") }
            null -> {
                if (o["id"].str() == modelReq && o["method"] == null) { modelReq = null; if (o["error"] != null) { model = modelBefore; error = o["error"]?.jsonObject?.get("message").str() ?: "Couldn't switch the agent" }; return }
                if (o["method"].str() == "session/update") update(o["params"]?.jsonObject?.get("update")?.jsonObject ?: return)
                else if (o["id"] != null && o["result"] != null) busy = false
                else if (o["error"] != null) { busy = false; error = o["error"]?.jsonObject?.get("message").str() ?: "Request failed" }
            }
        }
    }

    private fun update(u: JsonObject) {
        when (u["sessionUpdate"].str()) {
            "agent_message_chunk" -> {
                val t = u["content"]?.jsonObject?.get("text").str() ?: return
                val last = messages.lastOrNull()
                if (last is ChatMsg.Agent) messages[messages.lastIndex] = last.copy(text = last.text + t) else messages += ChatMsg.Agent(t)
            }
            "agent_thought_chunk" -> {
                val t = u["content"]?.jsonObject?.get("text").str() ?: return
                val last = messages.lastOrNull()
                if (last is ChatMsg.Thought) messages[messages.lastIndex] = last.copy(text = last.text + t) else messages += ChatMsg.Thought(t)
            }
            "tool_call", "tool_call_update" -> {
                val id = u["toolCallId"].str() ?: return
                u["kind"].str()?.let { toolKinds[id] = it }
                // The site: a finished tool that isn't read/search/think/fetch may have changed the workspace.
                if (u["status"].str() == "completed" && !replaying && toolKinds[id] !in listOf("read", "search", "think", "fetch")) checkFiles()
                val i = messages.indexOfFirst { it is ChatMsg.Tool && it.id == id }
                val old = messages.getOrNull(i) as? ChatMsg.Tool
                val title = u["title"].str() ?: old?.title ?: "Working"
                val status = u["status"].str() ?: old?.status ?: "pending"
                val detail = toolDetail(u).ifEmpty { old?.detail ?: "" }
                val tool = ChatMsg.Tool(id, title, status, detail)
                if (i >= 0) messages[i] = tool else messages += tool
            }
        }
    }

    /** What the agent actually did, from the ACP tool-call fields: text content, diffs (path + new text), and the raw input/output. */
    private fun toolDetail(u: JsonObject): String = buildString {
        (u["content"] as? JsonArray)?.forEach { item ->
            val o = item as? JsonObject ?: return@forEach
            when (o["type"].str()) {
                "content" -> o["content"]?.jsonObject?.get("text").str()?.let { appendLine(it) }
                "diff" -> { o["path"].str()?.let { appendLine(it) }; o["newText"].str()?.let { appendLine(it) } }
            }
        }
        if (isEmpty()) u["rawInput"]?.takeIf { it !is kotlinx.serialization.json.JsonNull }?.let { appendLine(it.toString()) }
        u["rawOutput"]?.takeIf { it !is kotlinx.serialization.json.JsonNull }?.let { appendLine(it.toString()) }
    }.trim().take(6000)

    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.contentOrNull
    private fun randomId(): String = List(4) { kotlin.random.Random.nextInt(0, 65536).toString(16).padStart(4, '0') }.joinToString("-")
}

internal fun parseRevisions(body: String): List<RevisionRow> {
    val data = Json.parseToJsonElement(body).jsonObject["revisions"]?.jsonObject?.get("data") as? JsonArray ?: return emptyList()
    return data.mapNotNull { e ->
        val rev = e.jsonObject["project_revision"]?.jsonObject ?: return@mapNotNull null
        val version = (rev["version"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
        RevisionRow(
            id = (rev["id"] as? JsonPrimitive)?.contentOrNull ?: "",
            version = version,
            draft = (rev["draft"] as? JsonPrimitive)?.contentOrNull == "true",
            screenshot = (rev["current_screenshot_url"] as? JsonPrimitive)?.contentOrNull,
            from = (rev["parent_revision_version"] as? JsonPrimitive)?.intOrNull?.takeIf { pv ->
                pv != version - 1 && (rev["parent_revision_project_id"] as? JsonPrimitive)?.contentOrNull.let { it == null || it == (rev["project_id"] as? JsonPrimitive)?.contentOrNull }
            },
            prompt = e.jsonObject["site"]?.jsonObject?.get("prompt")?.jsonObject?.get("text")?.let { (it as? JsonPrimitive)?.contentOrNull },
        )
    }
}

internal fun parseBuilderInfo(body: String): BuilderInfo {
    val o = Json.parseToJsonElement(body).jsonObject
    fun s(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
    return BuilderInfo(
        projectId = s("project_id") ?: error("no project"),
        version = (o["project_version"] as? JsonPrimitive)?.intOrNull ?: 1,
        wsUrl = s("acp_ws_url") ?: error("no socket"),
        previewUrl = s("preview_url"),
        previewToken = s("preview_auth_token"),
    )
}

@Suppress("unused") private val keep: JsonArray? = null

/**
 * Runs the build agent on this machine instead of websim's sandbox: a local server speaks the builder socket's dialect, drives an
 * ACP agent (opencode by default) in a workspace folder, and saves that workspace as a revision after each turn.
 */
interface LocalAgentBackend {
    /** Opens (or returns the running) local session for a project at [version]; the result is what [BuilderChat] connects to. */
    suspend fun open(api: WebsimApi, projectId: String, version: Int): BuilderInfo
}
