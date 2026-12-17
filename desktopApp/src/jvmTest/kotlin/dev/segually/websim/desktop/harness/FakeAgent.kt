package dev.segually.websim.desktop.harness

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.File

/**
 * A stand-in ACP agent for tests (run as `java -cp … FakeAgentKt`): on a prompt it asks for permission, writes
 * `index.html` as "edited: <prompt>", deletes the file named after "delete ", then reports the edit and ends the turn.
 */
fun main() {
    val json = Json { ignoreUnknownKeys = true }
    var cwd = File(".")
    var next = 100
    fun emit(o: JsonObject) { println(o.toString()); System.out.flush() }
    while (true) {
        val line = readlnOrNull() ?: break
        val o = json.parseToJsonElement(line).jsonObject
        val id = o["id"]
        when ((o["method"] as? JsonPrimitive)?.contentOrNull) {
            "initialize" -> emit(buildJsonObject { put("jsonrpc", "2.0"); put("id", id!!); put("result", buildJsonObject { put("protocolVersion", 1) }) })
            "session/new" -> {
                cwd = File(o["params"]!!.jsonObject["cwd"]!!.let { (it as JsonPrimitive).content })
                emit(buildJsonObject {
                    put("jsonrpc", "2.0"); put("id", id!!)
                    put("result", buildJsonObject {
                        put("sessionId", "fake-1")
                        put("configOptions", buildJsonArray { add(buildJsonObject { put("id", "model"); put("currentValue", "fake/model") }) })
                    })
                })
            }
            "session/prompt" -> {
                val raw = o["params"]!!.jsonObject["prompt"]!!.jsonArray[0].jsonObject["text"]!!.let { (it as JsonPrimitive).content }
                // The git rule the harness prefixes to the first prompt is reported (":git") and kept out of the edited text.
                val gitNote = Regex("^\\[This folder is a git repository[^\\]]*\\]\\n\\n")
                val text = raw.replace(gitNote, "")
                val sawNote = gitNote.containsMatchIn(raw)
                // Ask first, like a real agent; the harness must answer with an allow option.
                val askId = next++
                emit(buildJsonObject {
                    put("jsonrpc", "2.0"); put("id", askId); put("method", "session/request_permission")
                    put("params", buildJsonObject {
                        put("sessionId", "fake-1")
                        put("toolCall", buildJsonObject {
                            put("toolCallId", "t1")
                            val cmd = Regex("^run (.+)").find(text)?.groupValues?.get(1)
                            if (cmd != null) { put("kind", "execute"); put("title", cmd); put("rawInput", buildJsonObject { put("command", cmd) }) }
                            else { put("kind", "edit"); put("title", "Edit index.html"); put("rawInput", buildJsonObject { put("filePath", "index.html") }) }
                        })
                        put("options", buildJsonArray {
                            add(buildJsonObject { put("optionId", "always"); put("name", "Always"); put("kind", "allow_always") })
                            add(buildJsonObject { put("optionId", "once"); put("name", "Once"); put("kind", "allow_once") })
                            add(buildJsonObject { put("optionId", "no"); put("name", "No"); put("kind", "reject_once") })
                        })
                    })
                })
                val answer = json.parseToJsonElement(readlnOrNull() ?: "{}").jsonObject
                val chosen = answer["result"]?.jsonObject?.get("outcome")?.jsonObject?.get("optionId")?.let { (it as JsonPrimitive).content }
                if (chosen == "once") {
                    File(cwd, "index.html").writeText("edited: $text")
                    Regex("delete (\\S+)").find(text)?.let { File(cwd, it.groupValues[1]).delete() }
                    // An agent that ignores the rule against committing.
                    if (text.startsWith("commit")) listOf(listOf("git", "add", "-A"), listOf("git", "commit", "-q", "-m", "agent commit")).forEach { c ->
                        ProcessBuilder(c).directory(cwd).redirectErrorStream(true).start().also { p -> p.inputStream.readBytes(); p.waitFor() }
                    }
                }
                emit(buildJsonObject {
                    put("jsonrpc", "2.0"); put("method", "session/update")
                    put("params", buildJsonObject { put("sessionId", "fake-1"); put("update", buildJsonObject { put("sessionUpdate", "agent_message_chunk"); put("content", buildJsonObject { put("type", "text"); put("text", "done:$chosen" + if (sawNote) ":git" else "") }) }) })
                })
                emit(buildJsonObject {
                    put("jsonrpc", "2.0"); put("method", "session/update")
                    put("params", buildJsonObject { put("sessionId", "fake-1"); put("update", buildJsonObject { put("sessionUpdate", "available_commands_update") }) })
                })
                emit(buildJsonObject { put("jsonrpc", "2.0"); put("id", id!!); put("result", buildJsonObject { put("stopReason", "end_turn") }) })
            }
        }
    }
}
