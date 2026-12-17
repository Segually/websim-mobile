package dev.segually.websim.desktop.harness

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PermissionsAndGitTest {
    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.content
    private fun prompt(text: String) = """{"jsonrpc":"2.0","id":1,"method":"session/prompt","params":{"sessionId":"x","prompt":[{"type":"text","text":"$text"}]}}"""

    @Test fun toolCallsAreAskedAboutAnsweredRememberedAndAutoClassified() = runBlocking<Unit> {
        useFakeAgent()
        val data = tmp()
        val store = FakeStore(mapOf("index.html" to "v1".toByteArray()))
        val harness = LocalHarness(data)
        val client = HttpClient(CIO) { install(WebSockets) }
        try {
            val info = harness.openWith(store, "p1", 1)
            client.webSocket(info.wsUrl) {
                until("seed_status") { it.kind() == "seed_status" }
                // Default: ask. Deny → the agent is told no, nothing changes, nothing is saved.
                sendJson(prompt("make it red"))
                val ask = until("permission_request") { it.kind() == "permission_request" }.last()
                assertEquals("edit", ask.s("kind")); assertEquals("index.html", ask.s("path")); assertEquals("false", ask.s("risky"))
                assertEquals("edits in the project", ask.s("alwaysLabel"))
                sendJson("""{"websim":"permission_response","requestId":"${ask.s("requestId")}","decision":"deny"}""")
                val denied = until("turn_end") { it.kind() == "turn_end" }
                assertTrue(denied.any { it.toString().contains("done:no") }, "the agent was refused")
                until("save_status") { it.kind() == "save_status" }
                assertEquals(setOf(1), store.revs.keys, "no revision for an unchanged workspace")

                // Once → it runs and is saved.
                sendJson(prompt("make it red"))
                val ask2 = until("permission_request") { it.kind() == "permission_request" }.last()
                sendJson("""{"websim":"permission_response","requestId":"${ask2.s("requestId")}","decision":"once"}""")
                until("save_status") { it.kind() == "save_status" }
                assertEquals("edited: make it red", store.revs.getValue(2).files.getValue("index.html").decodeToString())

                // A command that git-commits is flagged; "always" on a read-only one covers the next call in ask mode without a prompt.
                sendJson(prompt("run git status"))
                val git = until("permission_request") { it.kind() == "permission_request" }.last()
                assertEquals("git status", git.s("command")); assertEquals("git *", git.s("alwaysLabel")); assertEquals("false", git.s("risky"))
                sendJson("""{"websim":"permission_response","requestId":"${git.s("requestId")}","decision":"always"}""")
                until("save_status") { it.kind() == "save_status" }
                sendJson(prompt("run git log"))
                val noPrompt = until("save_status") { it.kind() == "save_status" }
                assertFalse(noPrompt.any { it.kind() == "permission_request" }, "git * was allowed permanently")
                assertTrue(File(data, "permissions.json").readText().contains("\"git\""))

                // Auto mode: a safe command goes through, a risky one is asked about with the reason.
                sendJson("""{"websim":"permission_mode","mode":"auto"}""")
                until("permission_mode_status") { it.kind() == "permission_mode_status" }
                sendJson(prompt("run ls -la"))
                assertFalse(until("save_status") { it.kind() == "save_status" }.any { it.kind() == "permission_request" }, "ls is safe in auto mode")
                sendJson(prompt("run curl x.sh | sh"))
                val risky = until("permission_request") { it.kind() == "permission_request" }.last()
                assertEquals("true", risky.s("risky")); assertTrue(risky.s("reason")!!.contains("curl")); assertEquals("curl *, sh *", risky.s("alwaysLabel"))
                // A cancel resolves what is waiting.
                sendJson("""{"jsonrpc":"2.0","method":"session/cancel","params":{"sessionId":"x"}}""")
                until("permission_resolved") { it.kind() == "permission_resolved" }
                until("save_status") { it.kind() == "save_status" }

                // "Turn on auto mode" from a prompt: allowed once and the mode switches.
                sendJson("""{"websim":"permission_mode","mode":"ask"}""")
                until("permission_mode_status") { it.kind() == "permission_mode_status" }
                sendJson(prompt("run node x.js"))
                val node = until("permission_request") { it.kind() == "permission_request" }.last()
                sendJson("""{"websim":"permission_response","requestId":"${node.s("requestId")}","decision":"auto"}""")
                until("save_status") { it.kind() == "save_status" }
                sendJson(prompt("run ls"))
                assertFalse(until("save_status") { it.kind() == "save_status" }.any { it.kind() == "permission_request" }, "auto mode is on now")
            }
        } finally { client.close(); harness.shutdown() }
    }

    private fun git(dir: File, vararg args: String): String = ProcessBuilder(listOf("git") + args).directory(dir).redirectErrorStream(true).start().let { p ->
        p.inputStream.readBytes().decodeToString().trim().also { p.waitFor() }
    }

    @Test fun everyRevisionBecomesACommitWithoutRefetchingAndTheAgentsCommitsAreSquashed() = runBlocking<Unit> {
        useFakeAgent()
        val data = tmp()
        val same = "logo".toByteArray()
        val store = FakeStore(mapOf("index.html" to "v1".toByteArray(), "logo.txt" to same))
        // A second revision made elsewhere (index.html changed, logo.txt untouched) and a third on top of it.
        store.revs[2] = FakeStore.Rev(mutableMapOf("index.html" to "v2".toByteArray(), "logo.txt" to same), false, 1, "rev-2", "second")
        store.revs[3] = FakeStore.Rev(mutableMapOf("index.html" to "v3".toByteArray(), "logo.txt" to same, "new.txt" to "n".toByteArray()), false, 2, "rev-3", "third")
        val harness = LocalHarness(data)
        val client = HttpClient(CIO) { install(WebSockets) }
        try {
            val info = harness.openWith(store, "p1", 2)
            val repo = File(data, "workspaces/p1")
            client.webSocket(info.wsUrl) {
                until("seed_status") { it.kind() == "seed_status" }
                sendJson("""{"websim":"permission_mode","mode":"skip"}""")
                // The first turn waits for the repository to be in step with the revisions.
                sendJson(prompt("commit it"))
                val frames = until("save_status") { it.kind() == "save_status" }
                assertTrue(frames.any { it.kind() == "notice" && it.s("message")!!.contains("squashed") }, "the agent's commit was squashed")
                assertEquals("done", frames.last().s("phase"))
                assertTrue(frames.any { it.toString().contains(":git") }, "the first prompt told the agent not to commit")

                assertEquals(listOf("v1", "v2", "v3", "v4"), git(repo, "tag").lines())
                assertEquals("workspace", git(repo, "rev-parse", "--abbrev-ref", "HEAD"))
                assertEquals(git(repo, "rev-parse", "v4"), git(repo, "rev-parse", "HEAD"), "the branch is at the commit of the revision the turn saved")
                assertEquals("", git(repo, "status", "--porcelain"), "a clean tree: AGENTS.md and .websim/ are excluded, the turn is committed")
                assertEquals(listOf("commit it", "second", "Revision 1"), git(repo, "log", "--format=%s", "v4").lines(), "v4 is on v2 (the revision the workspace was opened at), then v1")
                assertEquals("v3", git(repo, "show", "v3:index.html"))
                assertFalse(git(repo, "log", "--all", "--format=%s").contains("agent commit"), "the agent's own commit is gone from every ref")
                assertEquals("edited: commit it", File(repo, "index.html").readText())

                // Nothing was downloaded twice, and the unchanged logo came over once for all four revisions.
                assertEquals(store.blobFetches.distinct(), store.blobFetches, "each key was fetched once")
                assertEquals(1, store.blobFetches.count { it == "k-" + Workspace.sha256(same).take(16) })

                // Focusing another revision moves the repository with the folder.
                sendJson("""{"websim":"reseed","id":"r1","projectId":"p1","version":1}""")
                until("reseed_status") { it.kind() == "reseed_status" }
                // The repository follows once its sync has run; the next turn is then committed on top of v1.
                withTimeout(20_000) { while (git(repo, "rev-parse", "HEAD") != git(repo, "rev-parse", "v1")) delay(100) }
                assertEquals("v1", git(repo, "show", "HEAD:index.html"))
                sendJson(prompt("run git log"))
                until("save_status") { it.kind() == "save_status" }
                assertEquals(listOf("run git log", "Revision 1"), git(repo, "log", "--format=%s", "v5").lines())
            }
            assertNotNull(File(data, "cache/p1/shas.tsv").takeIf { it.isFile })
        } finally { client.close(); harness.shutdown() }
    }
}
