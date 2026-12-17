package dev.segually.websim.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** A saved revision as the project's history lists it; [parent] is the revision it was made from. */
class RevisionMeta(val version: Int, val parent: Int?, val draft: Boolean, val prompt: String?)

/** What a local or remote agent session needs from websim: the history, a revision's files, and the calls of the site's manual save. */
interface RevisionStore {
    suspend fun history(projectId: String): List<RevisionMeta>
    /** A revision's files as (path, `bucket_key`); the key names the content, so equal keys are equal bytes. */
    suspend fun fileKeys(projectId: String, version: Int): List<Pair<String, String>>
    suspend fun blob(key: String): ByteArray
    suspend fun draftFor(projectId: String, baseVersion: Int): WebsimApi.SaveTarget
    suspend fun recordManualEdit(projectId: String, target: WebsimApi.SaveTarget, indexHtml: String, text: String)
    suspend fun saveFiles(projectId: String, version: Int, files: List<Triple<String, String, ByteArray>>, replacing: Set<String>)
    suspend fun deleteAsset(projectId: String, version: Int, path: String)
    /** Saves the draft as a version; the version that landed and whether it was caught up with newer changes. */
    suspend fun landDraft(projectId: String, version: Int): Pair<Int, Boolean>
    suspend fun autoSetsCurrent(projectId: String): Boolean
    suspend fun setCurrentVersion(projectId: String, version: Int)
    suspend fun requestScreenshot(projectId: String, version: Int)
}

/** The real thing: websim's API, called with this app's session. */
class WebsimRevisionStore(private val api: WebsimApi) : RevisionStore {
    override suspend fun history(projectId: String) = api.revisions(projectId).map { RevisionMeta(it.version, it.from ?: (it.version - 1).takeIf { v -> v >= 1 }, it.draft, it.prompt) }
    override suspend fun fileKeys(projectId: String, version: Int) = api.revisionFileKeys(projectId, version)
    override suspend fun blob(key: String) = api.projectAsset(key)
    override suspend fun draftFor(projectId: String, baseVersion: Int) = api.draftFor(projectId, baseVersion)
    override suspend fun recordManualEdit(projectId: String, target: WebsimApi.SaveTarget, indexHtml: String, text: String) = api.recordManualEdit(projectId, target, indexHtml, text)
    override suspend fun saveFiles(projectId: String, version: Int, files: List<Triple<String, String, ByteArray>>, replacing: Set<String>) = api.saveFiles(projectId, version, files, replacing)
    override suspend fun deleteAsset(projectId: String, version: Int, path: String) = api.deleteAsset(projectId, version, path)
    override suspend fun landDraft(projectId: String, version: Int) = api.landDraft(projectId, version)
    override suspend fun autoSetsCurrent(projectId: String) = api.autoSetsCurrent(projectId)
    override suspend fun setCurrentVersion(projectId: String, version: Int) = api.setCurrentVersion(projectId, version)
    override suspend fun requestScreenshot(projectId: String, version: Int) = api.requestScreenshot(projectId, version)
}

/**
 * A remote agent server never holds the user's websim session: the calls it needs go back to the app over the builder socket as
 * `{websim:"store_request", id, method, args}` and the app answers `{websim:"store_response", id, ok, result | status + message}`.
 * [RemoteRevisionStore] is the server's end; [serveStoreRequest] is the app's.
 */
@OptIn(ExperimentalEncodingApi::class)
class RemoteRevisionStore : RevisionStore {
    private val lock = Mutex()
    private var send: (suspend (JsonObject) -> Unit)? = null
    private val pending = HashMap<String, CompletableDeferred<JsonObject>>()
    private var next = 0

    /** The app connected (or reconnected): requests go out on [send] from now on. */
    suspend fun bind(send: suspend (JsonObject) -> Unit) = lock.withLock { this.send = send }

    /** The app's connection [send] belonged to closed; what is still waiting for an answer fails. */
    suspend fun unbind(send: suspend (JsonObject) -> Unit) {
        val waiting = lock.withLock {
            if (this.send !== send) emptyList() else { this.send = null; pending.values.toList().also { pending.clear() } }
        }
        waiting.forEach { it.completeExceptionally(ApiException(0, "The app disconnected.")) }
    }

    /** A `store_response` frame from the app. */
    suspend fun onResponse(frame: JsonObject) {
        val id = (frame["id"] as? JsonPrimitive)?.contentOrNull ?: return
        lock.withLock { pending.remove(id) }?.complete(frame)
    }

    private suspend fun call(method: String, args: JsonObject = JsonObject(emptyMap())): JsonObject {
        val answer = CompletableDeferred<JsonObject>()
        val (out, id) = lock.withLock {
            val o = send ?: throw ApiException(0, "The app isn't connected.")
            val i = "st-${next++}"
            pending[i] = answer
            o to i
        }
        try {
            out(buildJsonObject { put("websim", "store_request"); put("id", id); put("method", method); put("args", args) })
            val r = answer.await()
            if ((r["ok"] as? JsonPrimitive)?.booleanOrNull != true) throw ApiException((r["status"] as? JsonPrimitive)?.intOrNull ?: 0, (r["message"] as? JsonPrimitive)?.contentOrNull ?: "Request failed")
            return r["result"] as? JsonObject ?: JsonObject(emptyMap())
        } finally { lock.withLock { pending.remove(id) } }
    }

    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull ?: ""
    private fun JsonObject.i(k: String) = (this[k] as? JsonPrimitive)?.intOrNull ?: 0

    override suspend fun history(projectId: String) = (call("history", buildJsonObject { put("projectId", projectId) })["revisions"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.map {
        RevisionMeta(it.i("version"), (it["parent"] as? JsonPrimitive)?.intOrNull, (it["draft"] as? JsonPrimitive)?.booleanOrNull == true, (it["prompt"] as? JsonPrimitive)?.contentOrNull)
    }
    override suspend fun fileKeys(projectId: String, version: Int) = (call("fileKeys", buildJsonObject { put("projectId", projectId); put("version", version) })["files"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.map { it.s("path") to it.s("key") }
    override suspend fun blob(key: String) = Base64.decode(call("blob", buildJsonObject { put("key", key) }).s("data"))
    override suspend fun draftFor(projectId: String, baseVersion: Int) = call("draftFor", buildJsonObject { put("projectId", projectId); put("baseVersion", baseVersion) }).let { WebsimApi.SaveTarget(it.i("version"), it.s("id")) }
    override suspend fun recordManualEdit(projectId: String, target: WebsimApi.SaveTarget, indexHtml: String, text: String) {
        call("recordManualEdit", buildJsonObject { put("projectId", projectId); put("version", target.version); put("id", target.id); put("indexHtml", indexHtml); put("text", text) })
    }
    override suspend fun saveFiles(projectId: String, version: Int, files: List<Triple<String, String, ByteArray>>, replacing: Set<String>) {
        call("saveFiles", buildJsonObject {
            put("projectId", projectId); put("version", version)
            put("replacing", buildJsonArray { replacing.forEach { add(JsonPrimitive(it)) } })
            put("files", buildJsonArray { files.forEach { (p, m, b) -> add(buildJsonObject { put("path", p); put("mime", m); put("data", Base64.encode(b)) }) } })
        })
    }
    override suspend fun deleteAsset(projectId: String, version: Int, path: String) { call("deleteAsset", buildJsonObject { put("projectId", projectId); put("version", version); put("path", path) }) }
    override suspend fun landDraft(projectId: String, version: Int) = call("landDraft", buildJsonObject { put("projectId", projectId); put("version", version) }).let { it.i("version") to ((it["caughtUp"] as? JsonPrimitive)?.booleanOrNull == true) }
    override suspend fun autoSetsCurrent(projectId: String) = (call("autoSetsCurrent", buildJsonObject { put("projectId", projectId) })["value"] as? JsonPrimitive)?.booleanOrNull == true
    override suspend fun setCurrentVersion(projectId: String, version: Int) { call("setCurrentVersion", buildJsonObject { put("projectId", projectId); put("version", version) }) }
    override suspend fun requestScreenshot(projectId: String, version: Int) { call("requestScreenshot", buildJsonObject { put("projectId", projectId); put("version", version) }) }
}

/** The app's end of [RemoteRevisionStore]: runs a `store_request` frame against [store] (websim's API) and builds the `store_response`. */
@OptIn(ExperimentalEncodingApi::class)
suspend fun serveStoreRequest(store: RevisionStore, frame: JsonObject): JsonObject {
    val id = (frame["id"] as? JsonPrimitive)?.contentOrNull
    val args = frame["args"] as? JsonObject ?: JsonObject(emptyMap())
    fun s(k: String) = (args[k] as? JsonPrimitive)?.contentOrNull ?: ""
    fun i(k: String) = (args[k] as? JsonPrimitive)?.intOrNull ?: 0
    return try {
        val result: JsonObject = when ((frame["method"] as? JsonPrimitive)?.contentOrNull) {
            "history" -> buildJsonObject { put("revisions", buildJsonArray { store.history(s("projectId")).forEach { r -> add(buildJsonObject { put("version", r.version); put("parent", r.parent); put("draft", r.draft); put("prompt", r.prompt) }) } }) }
            "fileKeys" -> buildJsonObject { put("files", buildJsonArray { store.fileKeys(s("projectId"), i("version")).forEach { (p, k) -> add(buildJsonObject { put("path", p); put("key", k) }) } }) }
            "blob" -> buildJsonObject { put("data", Base64.encode(store.blob(s("key")))) }
            "draftFor" -> store.draftFor(s("projectId"), i("baseVersion")).let { buildJsonObject { put("version", it.version); put("id", it.id) } }
            "recordManualEdit" -> { store.recordManualEdit(s("projectId"), WebsimApi.SaveTarget(i("version"), s("id")), s("indexHtml"), s("text")); JsonObject(emptyMap()) }
            "saveFiles" -> {
                val files = (args["files"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.map { o ->
                    Triple((o["path"] as? JsonPrimitive)?.contentOrNull ?: "", (o["mime"] as? JsonPrimitive)?.contentOrNull ?: "application/octet-stream", Base64.decode((o["data"] as? JsonPrimitive)?.contentOrNull ?: ""))
                }
                store.saveFiles(s("projectId"), i("version"), files, (args["replacing"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.toSet())
                JsonObject(emptyMap())
            }
            "deleteAsset" -> { store.deleteAsset(s("projectId"), i("version"), s("path")); JsonObject(emptyMap()) }
            "landDraft" -> store.landDraft(s("projectId"), i("version")).let { (v, caught) -> buildJsonObject { put("version", v); put("caughtUp", caught) } }
            "autoSetsCurrent" -> buildJsonObject { put("value", store.autoSetsCurrent(s("projectId"))) }
            "setCurrentVersion" -> { store.setCurrentVersion(s("projectId"), i("version")); JsonObject(emptyMap()) }
            "requestScreenshot" -> { store.requestScreenshot(s("projectId"), i("version")); JsonObject(emptyMap()) }
            else -> throw ApiException(0, "Unknown request")
        }
        buildJsonObject { put("websim", "store_response"); put("id", id); put("ok", true); put("result", result) }
    } catch (e: ApiException) {
        buildJsonObject { put("websim", "store_response"); put("id", id); put("ok", false); put("status", e.status); put("message", e.message ?: "Request failed") }
    } catch (e: Exception) {
        buildJsonObject { put("websim", "store_response"); put("id", id); put("ok", false); put("status", 0); put("message", e.message ?: e::class.simpleName ?: "Request failed") }
    }
}
