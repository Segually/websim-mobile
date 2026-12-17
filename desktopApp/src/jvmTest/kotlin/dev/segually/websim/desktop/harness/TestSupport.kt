package dev.segually.websim.desktop.harness

import dev.segually.websim.data.DevSettings
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.io.File

internal val testJson = Json { ignoreUnknownKeys = true }

internal fun useFakeAgent() {
    val java = File(System.getProperty("java.home"), "bin/java").path
    val cp = System.getProperty("java.class.path")
    DevSettings.changeLocalAgentCommand("\"$java\" -cp \"$cp\" dev.segually.websim.desktop.harness.FakeAgentKt")
    DevSettings.changeLocalAgentEnv("")
}

internal fun JsonObject.kind() = (this["websim"] as? JsonPrimitive)?.contentOrNull ?: (this["method"] as? JsonPrimitive)?.contentOrNull ?: if (this["result"] != null) "result" else if (this["error"] != null) "error" else "?"

/** Reads frames until one matches; returns every frame read, the match last. */
internal suspend fun DefaultClientWebSocketSession.until(what: String, ms: Long = 30_000, match: (JsonObject) -> Boolean): List<JsonObject> = withTimeout(ms) {
    val seen = ArrayList<JsonObject>()
    for (f in incoming) {
        if (f !is Frame.Text) continue
        val o = testJson.parseToJsonElement(f.readText()).jsonObject
        seen += o
        if (match(o)) return@withTimeout seen
    }
    error("socket closed waiting for $what; saw ${seen.map { it.kind() }}")
}

internal suspend fun DefaultClientWebSocketSession.sendJson(s: String) = send(Frame.Text(s))

internal fun tmp(): File = kotlin.io.path.createTempDirectory("harness-test").toFile()

