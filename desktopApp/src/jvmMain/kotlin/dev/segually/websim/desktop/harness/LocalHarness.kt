package dev.segually.websim.desktop.harness

import dev.segually.websim.data.BuilderInfo
import dev.segually.websim.data.LocalAgentBackend
import dev.segually.websim.data.WebsimApi
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.defaultForFilePath
import io.ktor.http.withCharset
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/**
 * The local agent backend (Linux and Windows desktop). One loopback server carries every project's builder socket
 * (`ws://127.0.0.1:<port>/ws/<token>`); each project also gets its own loopback server that shows the workspace folder, so the
 * project's frame can preview it at the root of its own origin (absolute paths in a project keep working).
 */
class LocalHarness(private val dataDir: File = defaultDataDir()) : LocalAgentBackend {
    private class Entry(val session: LocalSession, val token: String, val preview: EmbeddedServer<*, *>, val previewPort: Int)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val entries = ConcurrentHashMap<String, Entry>()
    private val byToken = ConcurrentHashMap<String, LocalSession>()
    private var control: EmbeddedServer<*, *>? = null
    private var controlPort = 0
    private val json = Json { ignoreUnknownKeys = true }
    /** The "always allow `x *`" choices, kept across sessions and projects. */
    private val policy = PermissionPolicy(File(dataDir, "permissions.json"))

    // The agents are child processes: they end with the app.
    init { Runtime.getRuntime().addShutdownHook(Thread { runCatching { shutdown() } }) }

    override suspend fun open(api: WebsimApi, projectId: String, version: Int): BuilderInfo = openWith(WebsimRevisionStore(api), projectId, version)

    /** [open] with the revisions coming from [store] (websim's API; a fake in tests). */
    suspend fun openWith(store: RevisionStore, projectId: String, version: Int): BuilderInfo {
        ensureControl()
        val e = entries[projectId] ?: run {
            val session = LocalSession(projectId, store, scope, Workspace(File(dataDir, "workspaces/$projectId")), version, File(dataDir, "cache/$projectId"), policy)
            val token = randomToken()
            val (server, port) = previewServer(session.workspace)
            Entry(session, token, server, port).also { entries[projectId] = it; byToken[token] = session }
        }
        return BuilderInfo(projectId, version, "ws://127.0.0.1:$controlPort/ws/${e.token}", "http://127.0.0.1:${e.previewPort}/", null, local = true)
    }

    private suspend fun ensureControl() {
        if (control != null) return
        val server = embeddedServer(CIO, host = "127.0.0.1", port = 0) {
            install(WebSockets)
            routing {
                webSocket("/ws/{token}") {
                    val session = byToken[call.parameters["token"]] ?: return@webSocket close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "unknown session"))
                    val emit: suspend (String) -> Unit = { text -> outgoing.send(Frame.Text(text)) }
                    try {
                        session.attach(emit)
                        for (frame in incoming) {
                            if (frame !is Frame.Text) continue
                            val o = runCatching { json.parseToJsonElement(frame.readText()).jsonObject }.getOrNull() ?: continue
                            session.handle(o)
                        }
                    } finally { session.detach(emit) }
                }
            }
        }
        server.start(wait = false)
        controlPort = server.engine.resolvedConnectors().first().port
        control = server
    }

    /** A server whose root is the workspace folder (only the project's own files; never the harness's `.websim/`, `.git` or `AGENTS.md`). */
    private suspend fun previewServer(workspace: Workspace): Pair<EmbeddedServer<*, *>, Int> {
        lateinit var self: EmbeddedServer<*, *>
        var port = 0
        self = embeddedServer(CIO, host = "127.0.0.1", port = 0) {
            routing {
                get("/{path...}") {
                    // A page on another site can't read the project through this port by pointing its own name at 127.0.0.1.
                    val host = call.request.headers[HttpHeaders.Host]?.substringBeforeLast(':')
                    if (host != "127.0.0.1" && host != "localhost") return@get call.respond(HttpStatusCode.Forbidden)
                    respondWorkspaceFile(call, workspace, call.parameters.getAll("path")?.joinToString("/") ?: "")
                }
            }
        }
        self.start(wait = false)
        port = self.engine.resolvedConnectors().first().port
        return self to port
    }

    fun shutdown() {
        entries.values.forEach { it.session.close(); it.preview.stop(0, 0) }
        control?.stop(0, 0)
    }

    private fun randomToken(): String = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    companion object {
        /** `$XDG_DATA_HOME/websim-mobile` (Linux) or `%LOCALAPPDATA%\websim-mobile` (Windows). */
        fun defaultDataDir(): File {
            val os = System.getProperty("os.name").lowercase()
            val base = if (os.contains("win")) System.getenv("LOCALAPPDATA") ?: "${System.getProperty("user.home")}\\AppData\\Local"
            else System.getenv("XDG_DATA_HOME") ?: "${System.getProperty("user.home")}/.local/share"
            return File(base, "websim-mobile")
        }

        /** The local agent runs where the agents do: Linux and Windows. */
        fun supported(): Boolean = System.getProperty("os.name").lowercase().let { it.contains("linux") || it.contains("win") }
    }
}

/** Serves one file of a workspace to a preview request (the project's own files only; never the harness's `.websim/`, `.git` or `AGENTS.md`). */
internal suspend fun respondWorkspaceFile(call: io.ktor.server.application.ApplicationCall, workspace: Workspace, rawPath: String) {
    var path = rawPath
    if (path.isEmpty() || path.endsWith("/")) path += "index.html"
    val file = workspace.resolve(path)
    val top = path.substringBefore('/')
    if (file == null || !file.isFile || top in Workspace.SKIP_DIRS || path == "AGENTS.md") return call.respond(HttpStatusCode.NotFound)
    var type = ContentType.defaultForFilePath(file.path)
    if (type.contentType == "text" || type.contentSubtype in setOf("javascript", "json", "xml", "svg+xml")) type = type.withCharset(Charsets.UTF_8)
    call.response.header(HttpHeaders.CacheControl, "no-store")
    call.response.header(HttpHeaders.AccessControlAllowOrigin, "*")
    call.respondBytes(file.readBytes(), type)
}
