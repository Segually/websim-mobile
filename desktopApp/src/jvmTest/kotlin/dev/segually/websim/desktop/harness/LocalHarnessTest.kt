package dev.segually.websim.desktop.harness

import dev.segually.websim.data.DevSettings
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class LocalHarnessTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test fun turnSavesAManualRevisionAndReseedResetsTheWorkspace() = runBlocking {
        useFakeAgent()
        val store = FakeStore(mapOf("index.html" to "v1".toByteArray(), "old.txt" to "x".toByteArray()))
        val harness = LocalHarness(tmp())
        val client = HttpClient(CIO) { install(WebSockets) }
        try {
            val info = harness.openWith(store, "p1", 1)
            assertTrue(info.local)
            val preview = info.previewUrl!!
            client.webSocket(info.wsUrl) {
                // session_ready (agent up, model known), then the seed.
                val hello = until("seed_status") { it.kind() == "seed_status" }
                sendJson("""{"websim":"permission_mode","mode":"skip"}""")
                val ready = hello.first { it.kind() == "session_ready" }
                assertEquals("fake/model", (ready["modelId"] as JsonPrimitive).content)
                assertEquals(0, (ready["bridgeVersion"] as JsonPrimitive).content.toInt())
                sendJson("""{"websim":"replay","id":"req-2"}""")
                until("replay_status") { it.kind() == "replay_status" }

                // The folder holds the revision's files plus the agent's guide, which is not part of the project.
                sendJson("""{"websim":"list_files","id":"l1"}""")
                val files = until("list_files_status") { it.kind() == "list_files_status" }.last()["files"]!!.jsonArray.map { (it.jsonObject["path"] as JsonPrimitive).content }.sorted()
                assertEquals(listOf("index.html", "old.txt"), files)
                assertEquals("v1", client.get(preview).bodyAsText())
                assertEquals(404, client.get(preview + "AGENTS.md").status.value)
                assertEquals(404, client.get(preview + ".websim/docs/backend.md").status.value)

                // A turn: the agent edits and deletes; the turn ends, then the workspace is saved as a revision.
                sendJson("""{"jsonrpc":"2.0","id":1,"method":"session/prompt","params":{"sessionId":"x","prompt":[{"type":"text","text":"make it blue delete old.txt"}]}}""")
                val turn = until("save_status") { it.kind() == "save_status" }
                val kinds = turn.map { it.kind() }
                assertEquals(listOf("session/update", "result", "turn_end", "save_status"), kinds, "only drawn updates are forwarded, in order")
                val chunk = turn.first().getValue("params").jsonObject["update"]!!.jsonObject["content"]!!.jsonObject["text"] as JsonPrimitive
                assertEquals("done:once:git", chunk.content, "allow_once (not allow_always) was chosen, and the first prompt carried the git rule")
                assertEquals("end_turn", (turn[1]["result"]!!.jsonObject["stopReason"] as JsonPrimitive).content)
                assertEquals("done", (turn.last()["phase"] as JsonPrimitive).content)
                assertEquals(2, (turn.last()["version"] as JsonPrimitive).content.toInt())

                val v2 = store.revs.getValue(2)
                assertFalse(v2.draft, "saved as a version, not left as a draft")
                assertEquals(setOf("index.html"), v2.files.keys, "AGENTS.md and .websim/ are not saved, old.txt is removed")
                assertEquals("edited: make it blue delete old.txt", v2.files.getValue("index.html").decodeToString())
                assertEquals("make it blue delete old.txt", v2.prompt)
                // As the site does, the edit is recorded while the files upload, so those two may come in either order.
                val log = store.log.filter { !it.startsWith("screenshot") }
                assertEquals("draft v2 from v1", log.first())
                assertEquals(setOf("record v2 'make it blue delete old.txt'", "upload v2 [index.html] replacing [index.html]", "delete v2 old.txt"), log.subList(1, 4).toSet())
                assertEquals(listOf("land v2", "live v2"), log.drop(4))

                // Focusing revision 1 resets the workspace to it.
                sendJson("""{"websim":"reseed","id":"r1","projectId":"p1","version":1}""")
                val re = until("reseed_status") { it.kind() == "reseed_status" }.last()
                assertEquals("done", (re["phase"] as JsonPrimitive).content)
                assertEquals("v1", client.get(preview).bodyAsText())
                sendJson("""{"websim":"list_files","id":"l2"}""")
                val after = until("list_files_status") { it.kind() == "list_files_status" }.last()["files"]!!.jsonArray.map { (it.jsonObject["path"] as JsonPrimitive).content }.sorted()
                assertEquals(listOf("index.html", "old.txt"), after)

                // The next turn builds on revision 1 (a new draft from it), and tells the agent about the reset.
                sendJson("""{"jsonrpc":"2.0","id":2,"method":"session/prompt","params":{"sessionId":"x","prompt":[{"type":"text","text":"again"}]}}""")
                until("save_status") { it.kind() == "save_status" }.last().let { assertEquals(3, (it["version"] as JsonPrimitive).content.toInt()) }
                assertTrue("draft v3 from v1" in store.log)
                assertTrue(store.revs.getValue(3).files.getValue("index.html").decodeToString().contains("[The workspace was reset to revision 1"))
            }
        } finally { client.close(); harness.shutdown() }
    }

    @Test fun aFailedSaveIsReportedAndTheChangesStay() = runBlocking {
        useFakeAgent()
        val store = FakeStore(mapOf("index.html" to "v1".toByteArray())).also { it.failLand = "boom" }
        val harness = LocalHarness(tmp())
        val client = HttpClient(CIO) { install(WebSockets) }
        try {
            val info = harness.openWith(store, "p2", 1)
            client.webSocket(info.wsUrl) {
                until("seed_status") { it.kind() == "seed_status" }
                sendJson("""{"websim":"permission_mode","mode":"skip"}""")
                sendJson("""{"jsonrpc":"2.0","id":1,"method":"session/prompt","params":{"sessionId":"x","prompt":[{"type":"text","text":"change"}]}}""")
                val last = until("save_status") { it.kind() == "save_status" }.last()
                assertEquals("error", (last["phase"] as JsonPrimitive).content)
                assertTrue((last["message"] as JsonPrimitive).content.contains("boom"))
                // Nothing was lost: the next save tries again from the same base and succeeds.
                store.failLand = null
                sendJson("""{"websim":"save","id":"s1","message":"retry"}""")
                val ok = until("save_status") { it.kind() == "save_status" }.last()
                assertEquals("done", (ok["phase"] as JsonPrimitive).content)
            }
        } finally { client.close(); harness.shutdown() }
    }

    @Test fun anAgentThatCantStartIsReportedAndPromptsFail() = runBlocking {
        DevSettings.changeLocalAgentCommand("definitely-not-an-agent-binary")
        val harness = LocalHarness(tmp())
        val client = HttpClient(CIO) { install(WebSockets) }
        try {
            val info = harness.openWith(FakeStore(mapOf("index.html" to "v1".toByteArray())), "p3", 1)
            client.webSocket(info.wsUrl) {
                val hello = until("seed_status") { it.kind() == "seed_status" }
                sendJson("""{"websim":"permission_mode","mode":"skip"}""")
                val err = hello.firstOrNull { it.kind() == "error" }
                assertNotNull(err, "the failure is shown in the chat")
                assertTrue((err["message"] as JsonPrimitive).content.contains("definitely-not-an-agent-binary"))
                sendJson("""{"jsonrpc":"2.0","id":1,"method":"session/prompt","params":{"sessionId":"x","prompt":[{"type":"text","text":"hi"}]}}""")
                val r = until("error") { it.kind() == "error" }.last()
                assertNotNull(r["error"])
            }
        } finally { client.close(); harness.shutdown() }
    }

    /** Against the real opencode (its free default model needs no key). Set HARNESS_OPENCODE to the binary's path to run it. */
    @Test fun realOpencodeEditsAndSaves() = runBlocking {
        val bin = System.getenv("HARNESS_OPENCODE") ?: return@runBlocking
        DevSettings.changeLocalAgentCommand("\"$bin\" acp")
        DevSettings.changeLocalAgentEnv("")
        val store = FakeStore(mapOf("index.html" to "<h1>old</h1>".toByteArray()))
        val harness = LocalHarness(tmp())
        val client = HttpClient(CIO) { install(WebSockets) }
        try {
            val info = harness.openWith(store, "real", 1)
            client.webSocket(info.wsUrl) {
                val hello = until("seed_status") { it.kind() == "seed_status" }
                sendJson("""{"websim":"permission_mode","mode":"skip"}""")
                val ready = hello.first { it.kind() == "session_ready" }
                println("session_ready model: " + ready["modelId"] + " models: " + ready["models"])
                val models = (ready["models"] as kotlinx.serialization.json.JsonArray).map { (it as JsonPrimitive).content }
                assertTrue(models.size > 1, "models listed")
                val other = models.first { it != (ready["modelId"] as JsonPrimitive).content }
                sendJson("""{"websim":"set_model","modelId":"$other","id":"m1"}""")
                println("set_model: " + until("set_model_status") { it.kind() == "set_model_status" }.last())
                sendJson("""{"websim":"set_model","modelId":"${(ready["modelId"] as JsonPrimitive).content}","id":"m2"}""")
                until("set_model_status") { it.kind() == "set_model_status" }
                sendJson("""{"jsonrpc":"2.0","id":1,"method":"session/prompt","params":{"sessionId":"x","prompt":[{"type":"text","text":"Change index.html so it contains only <h1>new</h1>. Do nothing else."}]}}""")
                val frames = until("save_status", 240_000) { it.kind() == "save_status" }
                println("frames: " + frames.map { it.kind() }.groupingBy { it }.eachCount())
                val last = frames.last()
                println("save: $last")
                assertEquals("done", (last["phase"] as JsonPrimitive).content)
                println("v2 index.html: " + store.revs.getValue(2).files["index.html"]?.decodeToString())
                println("v2 files: " + store.revs.getValue(2).files.keys)
                assertTrue(store.revs.getValue(2).files.getValue("index.html").decodeToString().contains("new"))
            }
        } finally { client.close(); harness.shutdown() }
    }

    /** What the real opencode sends when it asks about a tool call, and that the harness's answer is honoured. */
    @Test fun realOpencodeAsksBeforeRunningACommand() = runBlocking<Unit> {
        val bin = System.getenv("HARNESS_OPENCODE") ?: return@runBlocking
        DevSettings.changeLocalAgentCommand("\"$bin\" acp")
        DevSettings.changeLocalAgentEnv("")
        val store = FakeStore(mapOf("index.html" to "<h1>old</h1>".toByteArray()))
        val dir = tmp()
        val harness = LocalHarness(dir)
        val client = HttpClient(CIO) { install(WebSockets) }
        try {
            val info = harness.openWith(store, "real2", 1)
            client.webSocket(info.wsUrl) {
                until("seed_status") { it.kind() == "seed_status" }
                sendJson("""{"jsonrpc":"2.0","id":1,"method":"session/prompt","params":{"sessionId":"x","prompt":[{"type":"text","text":"Use the bash tool to run exactly: touch made-by-bash.txt . Then stop."}]}}""")
                val ask = until("permission_request", 120_000) { it.kind() == "permission_request" }.last()
                println("REAL permission_request: $ask")
                sendJson("""{"websim":"permission_response","requestId":"${(ask["requestId"] as JsonPrimitive).content}","decision":"deny"}""")
                until("save_status", 120_000) { it.kind() == "save_status" }
                println("denied: made-by-bash.txt exists = " + File(dir, "workspaces/real2/made-by-bash.txt").exists())
                sendJson("""{"jsonrpc":"2.0","id":2,"method":"session/prompt","params":{"sessionId":"x","prompt":[{"type":"text","text":"Use the bash tool to run exactly: touch made-by-bash.txt . Then stop."}]}}""")
                val ask2 = until("permission_request", 120_000) { it.kind() == "permission_request" }.last()
                sendJson("""{"websim":"permission_response","requestId":"${(ask2["requestId"] as JsonPrimitive).content}","decision":"once"}""")
                until("save_status", 120_000) { it.kind() == "save_status" }
                println("allowed: made-by-bash.txt exists = " + File(dir, "workspaces/real2/made-by-bash.txt").exists() + "; v2 files " + store.revs[2]?.files?.keys)
            }
        } finally { client.close(); harness.shutdown() }
    }
}
