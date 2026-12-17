package dev.segually.websim.desktop.harness

import dev.segually.websim.data.RemoteAgentBackend
import dev.segually.websim.data.serveStoreRequest
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RemoteServerTest {
    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.content

    @Test fun anAppDrivesAProjectOnTheServerAndTheServerNeverTouchesWebsim() = runBlocking<Unit> {
        useFakeAgent()
        val store = FakeStore(mapOf("index.html" to "<h1>v1</h1><script src=\"/app.js\"></script>".toByteArray(), "app.js" to "console.log(1)".toByteArray()))
        val server = RemoteServer(tmp(), "s3cret", "127.0.0.1", 0)
        server.start()
        val client = HttpClient(CIO) { install(WebSockets); expectSuccess = false }
        try {
            val base = "http://127.0.0.1:${server.boundPort}"
            val info = RemoteAgentBackend.open(base, "s3cret", "p1", 1)
            assertTrue(info.local && info.remote)
            assertTrue(info.wsUrl.startsWith("ws://127.0.0.1:${server.boundPort}/ws?token=s3cret&project=p1"))

            assertEquals(HttpStatusCode.OK, client.get("$base/health").status)

            // A wrong token never gets a session.
            val bad = RemoteAgentBackend.open(base, "nope", "p1", 1)
            var badFrames = 0
            runCatching { client.webSocket(bad.wsUrl) { for (f in incoming) badFrames++ } }
            assertEquals(0, badFrames)

            client.webSocket(info.wsUrl) {
                // The app's side: answers the server's websim calls from its own session (here the fake store).
                suspend fun serve(f: JsonObject) = send(Frame.Text(serveStoreRequest(store, f).toString()))
                val seen = ArrayList<JsonObject>()
                suspend fun readUntil(match: (JsonObject) -> Boolean): List<JsonObject> = withTimeout(30_000) {
                    for (f in incoming) {
                        if (f !is Frame.Text) continue
                        val o = testJson.parseToJsonElement(f.readText()).jsonObject
                        if (o.kind() == "store_request") { serve(o); continue }
                        seen += o
                        if (match(o)) return@withTimeout seen.toList()
                    }
                    error("closed; saw ${seen.map { it.kind() }}")
                }
                val hello = readUntil { it.kind() == "seed_status" }
                assertTrue(hello.any { it.kind() == "session_ready" })
                sendJson("""{"websim":"permission_mode","mode":"skip"}""")

                // The preview is on the same port: by its own path, and for absolute paths through the Referer.
                val page = client.get("${info.previewUrl}")
                assertEquals(HttpStatusCode.OK, page.status)
                assertTrue(page.bodyAsText().contains("<h1>v1</h1>"))
                assertEquals("console.log(1)", client.get("$base/app.js") { header("Referer", info.previewUrl) }.bodyAsText())
                assertEquals(HttpStatusCode.NotFound, client.get("$base/app.js").status, "no referer, no project")
                assertEquals(HttpStatusCode.NotFound, client.get("$base/preview/wrong/p1/index.html").status)
                assertEquals(HttpStatusCode.NotFound, client.get("${info.previewUrl}AGENTS.md").status)

                // A turn: the agent edits, the server saves through the app's websim calls.
                sendJson("""{"jsonrpc":"2.0","id":1,"method":"session/prompt","params":{"sessionId":"x","prompt":[{"type":"text","text":"make it blue"}]}}""")
                val frames = readUntil { it.kind() == "save_status" }
                assertEquals("done", frames.last().s("phase"))
                assertEquals("edited: make it blue", store.revs.getValue(2).files.getValue("index.html").decodeToString())
                assertEquals("make it blue", store.revs.getValue(2).prompt)
                assertEquals(2, store.live)
                assertEquals(setOf("index.html", "app.js"), store.revs.getValue(2).files.keys)
            }
        } finally { client.close(); server.shutdown() }
    }

    @Test fun baseUrlsGetAnAppropriateScheme() {
        assertEquals("https://abc.trycloudflare.com", RemoteAgentBackend.baseUrl(" abc.trycloudflare.com/ "))
        assertEquals("http://192.168.1.5:8787", RemoteAgentBackend.baseUrl("192.168.1.5:8787"))
        assertEquals("http://localhost:8787", RemoteAgentBackend.baseUrl("localhost:8787"))
        assertEquals("https://x.example", RemoteAgentBackend.baseUrl("https://x.example"))
        val info = RemoteAgentBackend.open("https://x.example", "a b", "p", 3)
        assertEquals("wss://x.example/ws?token=a%20b&project=p&version=3", info.wsUrl)
        assertEquals("https://x.example/preview/a%20b/p/", info.previewUrl)
    }
}
