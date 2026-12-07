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
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * `POST /builder/sessions` answer. Verified live:
 * `{}` creates a project, `{project_id, project_version, version_picked: true}` opens one for editing and
 * `{project_id, project_version, remix: true}` remixes it into a new project (`project_id` here is the new one).
 */
data class BuilderInfo(val projectId: String, val version: Int, val wsUrl: String, val previewUrl: String?)

/** One row of `GET /projects/:id/revisions` (`data[].project_revision` + `data[].site.prompt.text`). */
data class RevisionRow(val id: String, val version: Int, val draft: Boolean, val screenshot: String?, val prompt: String?)

sealed interface ChatMsg {
    data class User(val text: String) : ChatMsg
    data class Agent(val text: String) : ChatMsg
    data class Tool(val id: String, val title: String, val status: String) : ChatMsg
    data class Usage(val credits: Int) : ChatMsg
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

    /** A version whose index.html the Assets tab should open (History → View source). */
    var sourceVersion by mutableStateOf<Int?>(null)

    private var sessionId: String? = null
    private var socket: io.ktor.client.plugins.websocket.DefaultClientWebSocketSession? = null
    private var job: Job? = null
    private var reqId = 0
    private var replaying = false
    private var lastCredits = 0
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
    fun send(text: String) {
        val sid = sessionId ?: return
        if (text.isBlank() || busy) return
        messages += ChatMsg.User(text)
        busy = true
        val frame = buildJsonObject {
            put("jsonrpc", "2.0"); put("id", 1 + reqId++)
            put("method", "session/prompt")
            put("params", buildJsonObject {
                put("sessionId", sid)
                put("prompt", buildJsonArray { add(buildJsonObject { put("type", "text"); put("text", text) }) })
                put("_meta", buildJsonObject { put("submissionId", randomId()) })
            })
        }
        scope.launch { socket?.send(Frame.Text(frame.toString())) }
    }

    private suspend fun write(o: JsonObject) { socket?.send(Frame.Text(o.toString())) }

    /** Test hook: sees every raw frame. */
    var onFrame: ((String) -> Unit)? = null

    private suspend fun handle(o: JsonObject) {
        val kind = o["websim"].str()
        when (kind) {
            "session_ready" -> {
                sessionId = o["sessionId"].str(); connected = true
                write(buildJsonObject { put("websim", "turn_autosave"); put("enabled", true); put("promote", true); put("projectId", info.projectId); put("projectVersion", info.version) })
                write(buildJsonObject { put("websim", "runtime_config"); put("hostOrigin", "https://websim.com"); put("projectId", info.projectId); put("id", "req-1") })
                replaying = true
                write(buildJsonObject { put("websim", "replay"); put("id", "req-2") })
            }
            "replay_user" -> o["text"].str()?.let { messages += ChatMsg.User(it) }
            "replay_status" -> replaying = false
            "turn_usage" -> lastCredits = (o["creditsCharged"] as? JsonPrimitive)?.intOrNull ?: 0
            "turn_end" -> {
                busy = false
                if (lastCredits > 0) messages += ChatMsg.Usage(lastCredits)
                lastCredits = 0
            }
            "save_status" -> if (o["phase"].str() == "done") (o["version"] as? JsonPrimitive)?.intOrNull?.let { version = it }
            null -> {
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
            "tool_call", "tool_call_update" -> {
                val id = u["toolCallId"].str() ?: return
                val i = messages.indexOfFirst { it is ChatMsg.Tool && it.id == id }
                val old = messages.getOrNull(i) as? ChatMsg.Tool
                val title = u["title"].str() ?: old?.title ?: "Working"
                val status = u["status"].str() ?: old?.status ?: "pending"
                val tool = ChatMsg.Tool(id, title, status)
                if (i >= 0) messages[i] = tool else messages += tool
            }
        }
    }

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
