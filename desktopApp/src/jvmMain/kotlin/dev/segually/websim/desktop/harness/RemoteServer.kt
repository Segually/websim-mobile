package dev.segually.websim.desktop.harness

import dev.segually.websim.data.RemoteRevisionStore
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * The same agent sessions as the local harness, served to an app on another device. It never holds a websim session: what it needs from
 * websim goes back to the app over the socket ([RemoteRevisionStore]). One port carries everything, so a single tunnel is enough:
 *
 * - `GET /health`
 * - `WS /ws?token=…&project=<id>&version=<n>`: a project's builder socket (the same frames as the local one, plus `store_request`)
 * - `GET /preview/<token>/<project>/…`: the project's workspace; absolute paths in a page (`/app.js`) are resolved through the
 *   `Referer`, which names the project and token
 *
 * The token is the only credential: whoever has it can run the agent on this machine.
 */
class RemoteServer(private val dataDir: File, val token: String, private val host: String = "127.0.0.1", private val port: Int = 8787) {
    private class Entry(val session: LocalSession, val store: RemoteRevisionStore)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val entries = ConcurrentHashMap<String, Entry>()
    private val policy = PermissionPolicy(File(dataDir, "permissions.json"))
    private val json = Json { ignoreUnknownKeys = true }
    private var server: EmbeddedServer<*, *>? = null
    var boundPort = 0
        private set

    private fun tokenOk(given: String?) = given != null && MessageDigest.isEqual(given.toByteArray(), token.toByteArray())
    private fun validProject(id: String?) = id?.takeIf { Regex("[A-Za-z0-9_-]{1,80}").matches(it) }

    suspend fun start() {
        val s = embeddedServer(CIO, host = host, port = port) {
            install(WebSockets)
            routing {
                get("/health") { call.respondText("{\"ok\":true,\"name\":\"websim-agent-server\"}", io.ktor.http.ContentType.Application.Json) }
                webSocket("/ws") {
                    val q = call.request.queryParameters
                    if (!tokenOk(q["token"])) return@webSocket close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "bad token"))
                    val project = validProject(q["project"]) ?: return@webSocket close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "bad project"))
                    val version = q["version"]?.toIntOrNull() ?: 1
                    val entry = entries.getOrPut(project) {
                        val store = RemoteRevisionStore()
                        Entry(LocalSession(project, store, scope, Workspace(File(dataDir, "workspaces/$project")), version, File(dataDir, "cache/$project"), policy), store)
                    }
                    val emit: suspend (String) -> Unit = { outgoing.send(Frame.Text(it)) }
                    val sendFrame: suspend (JsonObject) -> Unit = { emit(it.toString()) }
                    entry.store.bind(sendFrame)
                    // Attaching seeds the workspace through the app (store_request), so it can't wait for the read loop below.
                    val attach = launch {
                        runCatching { entry.session.attach(emit) }.onFailure { e ->
                            if (e !is kotlinx.coroutines.CancellationException) emit(buildJsonObject { put("websim", "error"); put("message", e.message ?: "Couldn't open the project.") }.toString())
                        }
                    }
                    try {
                        for (frame in incoming) {
                            if (frame !is Frame.Text) continue
                            val o = runCatching { json.parseToJsonElement(frame.readText()).jsonObject }.getOrNull() ?: continue
                            if ((o["websim"] as? JsonPrimitive)?.contentOrNull == "store_response") entry.store.onResponse(o) else entry.session.handle(o)
                        }
                    } finally { attach.cancel(); entry.store.unbind(sendFrame); entry.session.detach(emit) }
                }
                get("/preview/{token}/{project}/{path...}") {
                    val p = call.parameters
                    preview(call, p["token"], p["project"], p.getAll("path")?.joinToString("/") ?: "")
                }
                // A previewed page asking for an absolute path (`/app.js`): the Referer says which project's page it is.
                get("/{path...}") {
                    val m = Regex("/preview/([^/]+)/([^/]+)/").find(call.request.headers[HttpHeaders.Referrer] ?: "")
                    if (m == null) call.respond(HttpStatusCode.NotFound)
                    else preview(call, m.groupValues[1], m.groupValues[2], call.parameters.getAll("path")?.joinToString("/") ?: "")
                }
            }
        }
        s.start(wait = false)
        boundPort = s.engine.resolvedConnectors().first().port
        server = s
    }

    private suspend fun preview(call: io.ktor.server.application.ApplicationCall, token: String?, project: String?, path: String) {
        val entry = validProject(project)?.let { entries[it] }
        if (!tokenOk(token) || entry == null) return call.respond(HttpStatusCode.NotFound)
        respondWorkspaceFile(call, entry.session.workspace, path)
    }

    fun shutdown() {
        entries.values.forEach { it.session.close() }
        server?.stop(0, 0)
    }
}
