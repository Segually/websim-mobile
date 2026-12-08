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
data class BuilderInfo(val projectId: String, val version: Int, val wsUrl: String, val previewUrl: String?)

/** One row of `GET /projects/:id/revisions` (`data[].project_revision` + `data[].site.prompt.text`). */
data class RevisionRow(val id: String, val version: Int, val draft: Boolean, val screenshot: String?, val prompt: String?, val from: Int? = null)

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
            connected = false; busy = false; socket = null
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
        when (kind) {
            "session_ready" -> {
                sessionId = o["sessionId"].str(); connected = true
                inboxAttachments = (o["inboxAttachments"] as? JsonPrimitive)?.booleanOrNull == true
                if (modelReq == null) o["modelId"].str()?.let { model = it }
                availableModels = (o["models"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { it.str() } ?: emptyList()
                write(buildJsonObject { put("websim", "turn_autosave"); put("enabled", true); put("promote", true); put("projectId", info.projectId); put("projectVersion", info.version) })
                write(buildJsonObject { put("websim", "runtime_config"); put("hostOrigin", "https://websim.com"); put("projectId", info.projectId); put("id", "req-1") })
                replaying = true
                write(buildJsonObject { put("websim", "replay"); put("id", "req-2") })
            }
            "replay_user" -> o["text"].str()?.let { messages += ChatMsg.User(it) }
            "replay_status" -> replaying = false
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
            "save_status" -> if (o["phase"].str() == "done") (o["version"] as? JsonPrimitive)?.intOrNull?.let { version = it }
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
    )
}

@Suppress("unused") private val keep: JsonArray? = null
