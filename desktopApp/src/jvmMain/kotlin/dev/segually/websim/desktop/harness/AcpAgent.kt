package dev.segually.websim.desktop.harness

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

class AcpException(message: String) : Exception(message)

/**
 * An Agent Client Protocol agent run as a child process: JSON-RPC 2.0, one message per line over stdin/stdout.
 * [onNotification] gets the agent's notifications (`session/update`); [onRequest] answers its requests (`session/request_permission`).
 */
class AcpAgent(
    private val command: List<String>,
    private val env: Map<String, String>,
    private val cwd: File,
    private val scope: CoroutineScope,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private var proc: Process? = null
    private val pending = ConcurrentHashMap<Long, CompletableDeferred<JsonObject>>()
    private var nextId = 1L
    private val stderrTail = StringBuilder()

    var onNotification: suspend (method: String, params: JsonObject) -> Unit = { _, _ -> }
    var onRequest: suspend (method: String, params: JsonObject) -> JsonElement = { m, _ -> throw AcpException("Unsupported: $m") }
    /** Called once when the process ends on its own (crash, killed), with what it printed last. */
    var onExit: (String) -> Unit = {}

    val running get() = proc?.isAlive == true

    /** Starts the process and runs `initialize`. Throws [AcpException] with a readable reason when the agent can't start. */
    suspend fun start(): JsonObject {
        val args = if (System.getProperty("os.name").lowercase().contains("win")) listOf("cmd", "/c") + command else command
        val pb = ProcessBuilder(args).directory(cwd).redirectErrorStream(false)
        pb.environment().putAll(env)
        val p = try { pb.start() } catch (e: IOException) {
            throw AcpException("Couldn't start “${command.joinToString(" ")}”: ${e.message}. Install the agent (for opencode: npm i -g opencode-ai) or change the command in Developer settings.")
        }
        proc = p
        scope.launch(Dispatchers.IO) { runCatching { p.errorStream.bufferedReader().forEachLine { synchronized(stderrTail) { stderrTail.appendLine(it); if (stderrTail.length > 4000) stderrTail.delete(0, stderrTail.length - 3000) } } } }
        scope.launch(Dispatchers.IO) {
            runCatching {
                val reader = p.inputStream.bufferedReader()
                while (true) { val line = reader.readLine() ?: break; if (line.isNotBlank()) handleLine(line) }
            }
            val tail = synchronized(stderrTail) { stderrTail.toString().trim().takeLast(600) }
            val gone = AcpException("The agent stopped${if (tail.isNotEmpty()) ": $tail" else "."}")
            pending.values.forEach { it.completeExceptionally(gone) }
            pending.clear()
            onExit(gone.message ?: "The agent stopped.")
        }
        return request("initialize", buildJsonObject {
            put("protocolVersion", 1)
            // No client file or terminal methods: the agent uses its own tools in the workspace folder.
            put("clientCapabilities", buildJsonObject {})
            put("clientInfo", buildJsonObject { put("name", "websim-mobile"); put("version", "0.3.0") })
        })
    }

    private suspend fun handleLine(line: String) {
        val o = try { json.parseToJsonElement(line).jsonObject } catch (_: Exception) { return }
        val method = (o["method"] as? JsonPrimitive)?.contentOrNull
        val id = o["id"]
        when {
            method != null && id != null && id !is JsonNull -> scope.launch {
                val reply = try { onRequest(method, o["params"] as? JsonObject ?: JsonObject(emptyMap())).let { r -> buildJsonObject { put("jsonrpc", "2.0"); put("id", id); put("result", r) } } }
                catch (e: Exception) { buildJsonObject { put("jsonrpc", "2.0"); put("id", id); put("error", buildJsonObject { put("code", -32601); put("message", e.message ?: "failed") }) } }
                write(reply.toString())
            }
            method != null -> onNotification(method, o["params"] as? JsonObject ?: JsonObject(emptyMap()))
            id != null -> (id as? JsonPrimitive)?.contentOrNull?.toLongOrNull()?.let { pending.remove(it)?.complete(o) }
        }
    }

    /** One request; the agent's `result`, or [AcpException] for its `error`. */
    suspend fun request(method: String, params: JsonObject): JsonObject {
        val id = synchronized(this) { nextId++ }
        val answer = CompletableDeferred<JsonObject>()
        pending[id] = answer
        write(buildJsonObject { put("jsonrpc", "2.0"); put("id", id); put("method", method); put("params", params) }.toString())
        val r = answer.await()
        (r["error"] as? JsonObject)?.let { throw AcpException((it["message"] as? JsonPrimitive)?.contentOrNull ?: "The agent refused the request.") }
        return r["result"] as? JsonObject ?: JsonObject(emptyMap())
    }

    fun notify(method: String, params: JsonObject) {
        write(buildJsonObject { put("jsonrpc", "2.0"); put("method", method); put("params", params) }.toString())
    }

    private fun write(line: String) {
        val p = proc ?: return
        synchronized(this) { runCatching { p.outputStream.write((line + "\n").toByteArray()); p.outputStream.flush() } }
    }

    fun stop() {
        proc?.let { p -> p.descendants().forEach { it.destroy() }; p.destroy() }
        proc = null
    }
}

/** Splits a command line into arguments, keeping quoted parts together. */
fun splitCommand(s: String): List<String> {
    val out = ArrayList<String>(); val cur = StringBuilder(); var quote: Char? = null; var has = false
    for (ch in s) when {
        quote != null -> if (ch == quote) quote = null else cur.append(ch)
        ch == '"' || ch == '\'' -> { quote = ch; has = true }
        ch.isWhitespace() -> if (cur.isNotEmpty() || has) { out += cur.toString(); cur.clear(); has = false }
        else -> cur.append(ch)
    }
    if (cur.isNotEmpty() || has) out += cur.toString()
    return out
}

/** `NAME=value` lines (blank lines and `#` comments skipped). */
fun parseEnv(text: String): Map<String, String> = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") && '=' in it }
    .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim().removeSurrounding("\"").removeSurrounding("'") }
