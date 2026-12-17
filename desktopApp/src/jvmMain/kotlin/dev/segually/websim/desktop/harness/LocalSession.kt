package dev.segually.websim.desktop.harness

import dev.segually.websim.data.ApiException
import dev.segually.websim.data.DevSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.util.Base64

/**
 * One project's local build session. It speaks what the builder chat expects on its socket (the frames websim's own bridge sends:
 * `session_ready`, `session/update`, `turn_end`, `save_status`, `reseed_status`…), drives an ACP agent in the workspace folder and keeps
 * the workspace in step with websim:
 *
 * - seeding: the focused revision's files are downloaded into the folder;
 * - after every turn (and on a `save` frame) the changes are saved as a manual revision, as the site's own manual save does;
 * - `reseed` resets the folder to another revision's files, after any running turn and its save.
 */
class LocalSession(
    val projectId: String,
    private val api: RevisionStore,
    private val scope: CoroutineScope,
    val workspace: Workspace,
    startVersion: Int,
    cacheDir: File = File(workspace.root.parentFile, "cache/$projectId"),
    policy: PermissionPolicy = PermissionPolicy(null),
) {
    private val cache = BlobCache(cacheDir)
    private val gate = PermissionGate(policy, workspace.root) { send(it) }
    private var git: GitRepo? = null
    private var gitTried = false
    private var gitJob: Job? = null
    private val gitMutex = Mutex()
    private var gitNoted = false
    /** What the builder socket's client is sent; set while a client is connected. */
    private var out: (suspend (String) -> Unit)? = null

    private val busyLock = Mutex()
    private var baseVersion = startVersion
    private var baseFiles: Map<String, FileInfo> = emptyMap()
    private var seededOnce = false
    private var agent: AcpAgent? = null
    private var agentSession: String? = null
    private var agentModel: String? = null
    private var agentModels: List<String> = emptyList()
    private var agentError: String? = null
    private var note: String? = null
    private val sessionId = "local-" + java.util.UUID.randomUUID().toString().take(8)

    private suspend fun send(o: JsonObject) { out?.invoke(o.toString()) }

    // ---- connection ----

    /** A client connected. Answers `session_ready` once the workspace holds the revision and the agent is up (or failed to start). */
    suspend fun attach(emit: suspend (String) -> Unit) {
        out = emit
        busyLock.withLock {
            if (!seededOnce) seed(baseVersion)
            ensureAgent()
        }
        send(buildJsonObject {
            put("websim", "session_ready"); put("sessionId", sessionId); put("inboxAttachments", false)
            agentModel?.let { put("modelId", it) }
            put("models", JsonArray(agentModels.map { JsonPrimitive(it) })); put("bridgeVersion", 0)
        })
        agentError?.let { send(buildJsonObject { put("websim", "error"); put("message", it) }) }
        gate.resend()
        send(buildJsonObject { put("websim", "seed_status"); put("phase", "done"); put("projectId", projectId); put("version", baseVersion) })
    }

    /** The connection [emit] belongs to closed; a newer connection that already replaced it keeps the session. */
    fun detach(emit: suspend (String) -> Unit) { if (out === emit) out = null }

    /** One frame from the client. */
    suspend fun handle(o: JsonObject) {
        val kind = (o["websim"] as? JsonPrimitive)?.contentOrNull
        val id = o["id"]
        fun status(name: String, build: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) = buildJsonObject { put("websim", name); if (id != null) put("id", id); build() }
        when (kind) {
            "replay" -> send(status("replay_status") { put("phase", "done") })
            "list_files" -> send(status("list_files_status") {
                put("phase", "done")
                put("files", buildJsonArray { workspace.snapshot(baseFiles.keys).forEach { (p, f) -> add(buildJsonObject { put("path", p); put("size", f.size); put("mtime", f.mtime) }) } })
            })
            "upload" -> {
                val path = (o["path"] as? JsonPrimitive)?.contentOrNull
                val bytes = (o["data"] as? JsonPrimitive)?.contentOrNull?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
                if (path == null || bytes == null || workspace.resolve(path) == null) send(status("upload_status") { put("phase", "error"); put("message", "Couldn't write that file.") })
                else { workspace.write(path, bytes); send(status("upload_status") { put("phase", "done"); put("path", path) }) }
            }
            "save" -> scope.launch { busyLock.withLock { save((o["message"] as? JsonPrimitive)?.contentOrNull ?: "Update") } }
            "reseed" -> scope.launch {
                val v = (o["version"] as? JsonPrimitive)?.intOrNull
                if (v == null) { send(status("reseed_status") { put("phase", "error"); put("message", "No revision given.") }); return@launch }
                // Waits for a running turn (and its save): the workspace is only reset between turns.
                val r = runCatching { busyLock.withLock { if (v != baseVersion) { seed(v); note = "[The workspace was reset to revision $v of the project before this message; earlier changes in this conversation are not in it.]\n\n" } } }
                send(r.fold({ status("reseed_status") { put("phase", "done"); put("version", v) } }, { status("reseed_status") { put("phase", "error"); put("message", it.message ?: "Couldn't load revision $v.") } }))
            }
            "set_model" -> {
                val want = (o["modelId"] as? JsonPrimitive)?.contentOrNull
                val r = runCatching {
                    val a = agent; val sid = agentSession
                    if (want == null || a == null || sid == null) throw AcpException("The agent isn't running.")
                    if (want !in agentModels) throw AcpException("The agent doesn't offer that model.")
                    a.request("session/set_config_option", buildJsonObject { put("sessionId", sid); put("configId", "model"); put("value", want) })
                    agentModel = want
                }
                send(r.fold({ status("set_model_status") { put("phase", "done"); put("modelId", want) } }, { status("set_model_status") { put("phase", "error"); put("message", it.message ?: "Couldn't switch the model.") } }))
            }
            "permission_mode" -> {
                gate.mode = PermissionMode.parse((o["mode"] as? JsonPrimitive)?.contentOrNull)
                send(status("permission_mode_status") { put("phase", "done"); put("mode", gate.mode.name.lowercase()) })
            }
            "permission_response" -> {
                val rid = (o["requestId"] as? JsonPrimitive)?.contentOrNull
                if (rid != null) gate.respond(rid, (o["decision"] as? JsonPrimitive)?.contentOrNull ?: "deny")
            }
            "ping" -> send(buildJsonObject { put("websim", "pong") })
            null -> if ((o["method"] as? JsonPrimitive)?.contentOrNull == "session/prompt") scope.launch { turn(o["id"], o["params"] as? JsonObject ?: JsonObject(emptyMap())) }
                else if ((o["method"] as? JsonPrimitive)?.contentOrNull == "session/cancel") {
                    gate.cancelAll()
                    agentSession?.let { sid -> agent?.notify("session/cancel", buildJsonObject { put("sessionId", sid) }) }
                }
            else -> Unit
        }
    }

    // ---- the agent ----

    /** Starts the agent if it isn't running; a failure is kept in [agentError] (shown in the chat) and retried on the next prompt. */
    private suspend fun ensureAgent() {
        if (agent?.running == true) return
        try { startAgent() } catch (e: Exception) { agentError = e.message ?: "The agent didn't start." }
    }

    private suspend fun startAgent() {
        agentError = null
        val command = splitCommand(DevSettings.localAgentCommand.ifBlank { "opencode acp" })
        val env = parseEnv(DevSettings.localAgentEnv).toMutableMap()
        // opencode only asks about what its config says to ask about (by default nothing). Shell commands, edits and web fetches are asked
        // about, so the app (or auto mode / skip) decides each one; an OPENCODE_PERMISSION of the user's own is left alone.
        if (command.firstOrNull()?.substringAfterLast('/')?.substringAfterLast('\\')?.contains("opencode") == true && "OPENCODE_PERMISSION" !in env)
            env["OPENCODE_PERMISSION"] = """{"bash":"ask","edit":"ask","webfetch":"ask"}"""
        val a = AcpAgent(command, env, workspace.root, scope)
        a.onNotification = { method, params ->
            if (method == "session/update") forward(params["update"] as? JsonObject)
        }
        a.onRequest = { method, params ->
            when (method) {
                // Asks the app (or applies "always allow" / auto mode / skip) before the agent's tool call runs.
                "session/request_permission" -> {
                    val options = (params["options"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()
                    fun option(prefix: String, exact: String) = options.firstOrNull { (it["kind"] as? JsonPrimitive)?.contentOrNull == exact }
                        ?: options.firstOrNull { (it["kind"] as? JsonPrimitive)?.contentOrNull?.startsWith(prefix) == true }
                    // Allowed once even for "always": the permanent choice is ours (the allow-list), not the agent's.
                    val pick = when (gate.decide(ToolCall.from(params["toolCall"] as? JsonObject))) { "once" -> option("allow", "allow_once"); "deny" -> option("reject", "reject_once"); else -> null }
                    if (pick == null) buildJsonObject { put("outcome", buildJsonObject { put("outcome", "cancelled") }) }
                    else buildJsonObject { put("outcome", buildJsonObject { put("outcome", "selected"); put("optionId", pick["optionId"] ?: JsonNull) }) }
                }
                else -> throw AcpException("Unsupported: $method")
            }
        }
        a.onExit = { msg -> if (agent === a) { agent = null; agentSession = null; agentError = msg; scope.launch { send(buildJsonObject { put("websim", "error"); put("message", msg) }) } } }
        a.start()
        val created = a.request("session/new", buildJsonObject { put("cwd", workspace.root.absolutePath); put("mcpServers", JsonArray(emptyList())) })
        agentSession = (created["sessionId"] as? JsonPrimitive)?.contentOrNull ?: throw AcpException("The agent didn't open a session.")
        val select = (created["configOptions"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.firstOrNull { (it["id"] as? JsonPrimitive)?.contentOrNull == "model" }
        agentModel = (select?.get("currentValue") as? JsonPrimitive)?.contentOrNull
        // Options are flat `{value}` entries or groups `{group, options:[{value}]}`.
        fun values(a: JsonArray?): List<String> = a.orEmpty().mapNotNull { it as? JsonObject }.flatMap { o ->
            (o["value"] as? JsonPrimitive)?.contentOrNull?.let { listOf(it) } ?: values(o["options"] as? JsonArray)
        }
        agentModels = values(select?.get("options") as? JsonArray).distinct()
        agent = a
    }

    /** `session/update`s the builder chat draws; the rest (command lists, mode changes) are dropped. */
    private suspend fun forward(update: JsonObject?) {
        val kind = (update?.get("sessionUpdate") as? JsonPrimitive)?.contentOrNull ?: return
        if (kind !in FORWARDED) return
        send(buildJsonObject {
            put("jsonrpc", "2.0"); put("method", "session/update")
            put("params", buildJsonObject { put("sessionId", sessionId); put("update", update) })
        })
    }

    private suspend fun turn(rpcId: JsonElement?, params: JsonObject) {
        val text = ((params["prompt"] as? JsonArray)?.firstOrNull() as? JsonObject)?.get("text")?.let { (it as? JsonPrimitive)?.contentOrNull } ?: ""
        suspend fun fail(message: String) {
            send(buildJsonObject { put("jsonrpc", "2.0"); put("id", rpcId ?: JsonNull); put("error", buildJsonObject { put("code", -32000); put("message", message) }) })
        }
        busyLock.withLock {
            ensureAgent()
            val a = agent?.takeIf { it.running } ?: return fail(agentError ?: "The agent isn't running.")
            gitJob?.join() // the repository is brought up to date with the folder before the agent looks at it
            val prefix = (note.also { note = null } ?: "") + (if (!gitNoted && git != null) GIT_NOTE else "").also { gitNoted = true }
            val stop = try {
                a.request("session/prompt", buildJsonObject {
                    put("sessionId", agentSession ?: "")
                    put("prompt", buildJsonArray { add(buildJsonObject { put("type", "text"); put("text", prefix + text) }) })
                }).get("stopReason")?.let { (it as? JsonPrimitive)?.contentOrNull } ?: "end_turn"
            } catch (e: Exception) { fail(e.message ?: "The agent failed."); save(text.take(500)); return }
            send(buildJsonObject { put("jsonrpc", "2.0"); put("id", rpcId ?: JsonNull); put("result", buildJsonObject { put("stopReason", stop) }) })
            send(buildJsonObject { put("websim", "turn_end") })
            save(text.take(500))
        }
    }

    // ---- the workspace and websim ----

    /** Resets the folder to [version]'s files (fetching only those not already cached) and makes that the baseline later saves are compared against. */
    private suspend fun seed(version: Int) {
        val keys = api.fileKeys(projectId, version)
        fetch(keys.map { it.second })
        workspace.clear()
        val files = keys.associate { (path, key) -> path to cache.read(key)!! }
        files.forEach { (path, bytes) -> workspace.write(path, bytes) }
        baseVersion = version
        baseFiles = files.mapValues { (_, b) -> FileInfo(Workspace.sha256(b), b.size.toLong(), 0L) }
        seededOnce = true
        if (!gitTried) { gitTried = true; git = runCatching { GitRepo.open(workspace.root) }.getOrNull() }
        writeGuide()
        if (git != null) { val prev = gitJob; gitJob = scope.launch { prev?.join(); runCatching { gitSync(version) }.onFailure { System.err.println("websim local: git sync failed: ${it.message}") } } }
    }

    /** Downloads the files behind [keys] that aren't in the cache yet, a few at a time. */
    private suspend fun fetch(keys: List<String>) {
        val missing = keys.distinct().filter { !cache.has(it) }
        for (batch in missing.chunked(6)) coroutineScope { batch.map { k -> async { cache.write(k, api.blob(k)) } }.awaitAll() }
    }

    /**
     * Brings the repository up to date with websim's history: every landed revision that has no `v<N>` tag yet becomes a commit (on its
     * parent revision's commit), built from its file list with blobs taken from the cache, so nothing is read or downloaded twice. Then
     * the `workspace` branch and the index are put at [target], whose files the folder already holds.
     */
    private suspend fun gitSync(target: Int) {
        val g = git ?: return
        gitMutex.withLock {
        g.configure(if ("AGENTS.md" in baseFiles) emptyList() else listOf("AGENTS.md"))
        val history = api.history(projectId).filter { !it.draft }
        val tags = g.tags().toMutableMap()
        val missing = history.filter { it.version !in tags }.sortedBy { it.version }
        if (missing.isNotEmpty()) {
            val listings = missing.chunked(6).flatMap { batch -> coroutineScope { batch.map { m -> async { m.version to api.fileKeys(projectId, m.version) } }.awaitAll() } }.toMap()
            val keys = listings.values.flatten().map { it.second }.distinct()
            fetch(keys)
            val unhashed = keys.filter { cache.blob(it) == null }
            g.hashObjects(unhashed.map { cache.file(it) }).forEachIndexed { i, sha -> cache.setBlob(unhashed[i], sha) }
            for (m in missing) {
                val entries = listings.getValue(m.version).associate { (path, key) -> path to cache.blob(key)!! }
                val commit = g.commitTree(m.parent?.let { tags[it] }, entries, m.prompt?.lineSequence()?.firstOrNull { it.isNotBlank() }?.take(200) ?: "Revision ${m.version}")
                g.setTag(m.version, commit); tags[m.version] = commit
            }
        }
        val at = tags[target] ?: g.commitWorkingTree(null, "Revision $target").also { g.setTag(target, it) }
        g.moveHead(at)
        }
    }

    /** `AGENTS.md` and `.websim/docs/`: what the agent should know about websim projects (kept out of saves). */
    private fun writeGuide() {
        val docs = File(workspace.root, ".websim/docs").apply { mkdirs() }
        for (name in DOCS) LocalSession::class.java.getResourceAsStream("/agent-docs/$name.md")?.use { File(docs, "$name.md").writeBytes(it.readBytes()) }
        if ("AGENTS.md" !in baseFiles) File(workspace.root, "AGENTS.md").writeText(GUIDE + if (git != null) GIT_GUIDE else "")
    }

    /**
     * The site's manual save (`useLocalFileChanges.saveChanges`): a draft built on the base revision, the edit recorded (`POST /sites`),
     * the changed files uploaded and the removed ones deleted, the draft saved as a version, made live when the project auto-promotes,
     * and a screenshot requested. Reports `save_status` either way.
     */
    private suspend fun save(message: String) {
        val g = git
        if (g != null) runCatching { gitMutex.withLock { g.tags()[baseVersion]?.let { expected ->
            if (g.squashAgentCommits(expected)) send(buildJsonObject { put("websim", "notice"); put("message", "The agent made git commits; they were squashed into this turn's changes (the app commits and saves for it).") })
        } } }
        val now = workspace.snapshot(baseFiles.keys)
        val changed = now.filter { (p, f) -> baseFiles[p]?.hash != f.hash }.keys.toList()
        val removed = baseFiles.keys.filter { it !in now }
        if (changed.isEmpty() && removed.isEmpty()) { send(buildJsonObject { put("websim", "save_status"); put("phase", "done"); put("version", baseVersion) }); return }
        try {
            val target = api.draftFor(projectId, baseVersion)
            // As the site does, the edit is recorded while the files upload.
            coroutineScope {
                val record = async { api.recordManualEdit(projectId, target, workspace.read("index.html")?.decodeToString() ?: "", message.ifBlank { "Update" }) }
                if (changed.isNotEmpty()) api.saveFiles(projectId, target.version, changed.mapNotNull { p -> workspace.read(p)?.let { Triple(p, Workspace.mime(p), it) } }, changed.filter { it in baseFiles }.toSet())
                removed.forEach { api.deleteAsset(projectId, target.version, it) }
                record.await()
            }
            val (landed, caughtUp) = api.landDraft(projectId, target.version)
            if (api.autoSetsCurrent(projectId)) api.setCurrentVersion(projectId, landed)
            scope.launch { api.requestScreenshot(projectId, landed) }
            if (g != null) runCatching { gitMutex.withLock {
                val tags = g.tags()
                val c = tags[landed] ?: g.commitWorkingTree(tags[baseVersion], message.lineSequence().firstOrNull { it.isNotBlank() }?.take(200) ?: "Revision $landed").also { g.setTag(landed, it) }
                g.moveHead(c)
            } }
            // Caught up: the landed revision also holds someone else's changes, which the folder lacks.
            if (caughtUp) seed(landed) else { baseVersion = landed; baseFiles = now }
            send(buildJsonObject { put("websim", "save_status"); put("phase", "done"); put("version", landed) })
        } catch (e: Exception) {
            send(buildJsonObject { put("websim", "save_status"); put("phase", "error"); put("message", "Couldn't save to websim: ${if (e is ApiException) e.message else e.message ?: e::class.simpleName}. The changes are still in the workspace.") })
        }
    }

    fun close() { agent?.stop(); agent = null; out = null }

    companion object {
        private val FORWARDED = setOf("agent_message_chunk", "agent_thought_chunk", "tool_call", "tool_call_update", "plan")
        private val DOCS = listOf("agent", "ai-chat", "backend", "comments", "database-legacy", "image-generation", "notifications", "tts")
        private const val GIT_NOTE = "[This folder is a git repository of the project's revisions. Use git only to read history and to undo (git log, git diff v3, git restore --source=v3 -- file). Never commit, push, checkout, reset or otherwise change git history: your changes are committed and saved as a new revision automatically when your turn ends. See AGENTS.md.]\n\n"
        private const val GIT_GUIDE = """
## History (git)

This folder is a git repository of the project's revisions. Each revision is a commit tagged `v<N>` (`git log --oneline --all`,
`git tag`); the `workspace` branch is at the revision this folder was reset to, and your edits are the working tree on top of it.

Use git to read and to undo:

- `git diff v3`, `git show v3:index.html`, `git log -p -- index.html`
- undo one file: `git restore --source=v3 -- path`; undo everything since you started: `git restore --source=HEAD -- .`
  (delete files you created with `rm`, don't use `git clean`)

Never run `git commit`, `push`, `pull`, `fetch`, `checkout`, `switch`, `reset`, `rebase`, `merge`, `stash`, `tag` or `branch`. When your
turn ends your changes are committed and saved to websim as a new revision automatically; anything you commit yourself is squashed away.
"""
        private const val GUIDE = """# This project

A websim project: static files served from the project root (`index.html` is the entry point). Everything in this folder except
`AGENTS.md` and `.websim/` is saved to websim after each turn as a new revision, so keep the project's files here, and don't put
generated or temporary files in it.

Websim's runtime APIs (`websim.agent`, `websim.ai`, comments, notifications, image generation, text to speech, the database and the
`server.js` backend) are documented in `.websim/docs/`. Read the relevant file before using one of them; don't guess at them.

Keep the site working without a build step unless the project already has one. To undo a change, restore the file from the revision
the workspace was reset to, don't try to remember its previous contents.
"""
    }
}
