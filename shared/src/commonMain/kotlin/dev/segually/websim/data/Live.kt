package dev.segually.websim.data

import dev.segually.websim.auth.AuthManager
import dev.segually.websim.auth.AuthState
import io.ktor.http.encodeURLParameter
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** What the account's live socket pushes (message `type`s read from the site's own handler). */
sealed interface LiveEvent {
    /** `notification:created`; [title] and [body] are the notification's rich text flattened to plain text. */
    data class Notification(val id: String, val title: String, val body: String, val projectId: String?, val unread: Int) : LiveEvent
    /** `balance:updated`. */
    data class Balance(val unit: String, val balance: Long) : LiveEvent
    /** `credits:granted`. */
    data class CreditsGranted(val amount: Long) : LiveEvent
}

/**
 * The account socket the site opens after sign-in: `wss://api.websim.com/parties/session/<user id>` with the
 * access token and `tags=["notifications","balances"]` (a PartySocket; seen with Playwright, message shapes
 * from the site bundle). It reconnects with backoff and re-sends the token when it is refreshed, as the site does.
 */
class LiveSocket(private val auth: AuthManager, private val scope: CoroutineScope) {
    private var job: Job? = null
    private val json = Json { ignoreUnknownKeys = true }

    fun start(onEvent: (LiveEvent) -> Unit) {
        if (job?.isActive == true) return
        job = scope.launch {
            var backoff = 2_000L
            while (isActive) {
                val started = kotlin.time.TimeSource.Monotonic.markNow()
                runCatching { connect(onEvent) }
                val livedMs = started.elapsedNow().inWholeMilliseconds
                backoff = if (livedMs > 30_000) 2_000L else (backoff * 2).coerceAtMost(60_000L)
                delay(backoff)
            }
        }
    }

    fun stop() { job?.cancel(); job = null }

    private suspend fun connect(onEvent: (LiveEvent) -> Unit) {
        val token = auth.accessToken() ?: return
        val uid = (auth.state.value as? AuthState.SignedIn)?.user?.id?.takeIf { it.isNotEmpty() } ?: return
        val pk = List(4) { kotlin.random.Random.nextInt(0, 65536).toString(16).padStart(4, '0') }.joinToString("-")
        val url = "wss://api.websim.com/parties/session/$uid?_pk=$pk&token=${token.encodeURLParameter()}&tags=${"[\"notifications\",\"balances\"]".encodeURLParameter()}"
        auth.webSocket(url) {
            val refresher = launch {
                var last = token
                while (isActive) {
                    delay(60_000)
                    val t = auth.accessToken()
                    if (t != null && t != last) { last = t; send(Frame.Text(buildJsonObject { put("type", "token"); put("data", t) }.toString())) }
                }
            }
            try {
                for (frame in incoming) {
                    val text = (frame as? Frame.Text)?.readText() ?: continue
                    runCatching { parse(json.parseToJsonElement(text).jsonObject) }.getOrNull()?.let(onEvent)
                }
            } finally { refresher.cancel() }
        }
    }

    internal fun parse(o: JsonObject): LiveEvent? {
        val data = o["data"] as? JsonObject ?: return null
        return when ((o["type"] as? JsonPrimitive)?.contentOrNull) {
            "notification:created" -> {
                val n = json.decodeFromJsonElement(ApiNotification.serializer(), data["notification"] ?: return null)
                val titles = projectTitles(data["projects"])
                val unread = ((data["meta"] as? JsonObject)?.get("unread_count") as? JsonPrimitive)?.intOrNull ?: 0
                val body = n.body.plain(titles).trim()
                LiveEvent.Notification(n.id, n.title.plain(titles).trim(), body, n.projectId, unread)
            }
            "balance:updated" -> LiveEvent.Balance((data["unit"] as? JsonPrimitive)?.contentOrNull ?: "credit", (data["balance"] as? JsonPrimitive)?.longOrNull ?: return null)
            "credits:granted" -> LiveEvent.CreditsGranted((data["amount"] as? JsonPrimitive)?.longOrNull ?: return null)
            else -> null
        }
    }

    /** `projects` arrives next to the notification; accepts a list or an id-keyed object. */
    private fun projectTitles(e: JsonElement?): Map<String, String> {
        val out = mutableMapOf<String, String>()
        fun add(o: JsonObject) {
            val id = (o["id"] as? JsonPrimitive)?.contentOrNull ?: return
            ((o["title"] as? JsonPrimitive)?.contentOrNull)?.let { out[id] = it }
        }
        when (e) {
            is JsonArray -> e.forEach { (it as? JsonObject)?.let(::add) }
            is JsonObject -> e.values.forEach { (it as? JsonObject)?.let(::add) }
            else -> {}
        }
        return out
    }
}

/** Notification rich text as plain text, mirroring what the in-app list renders. */
internal fun List<Segment>.plain(projects: Map<String, String>): String = buildString {
    fun add(s: Segment) {
        when (s.type) {
            "user" -> s.username?.let { append(it) }
            "site" -> append(s.title ?: s.id ?: "")
            "project" -> append(s.id?.let { projects[it] }?.takeIf { it.isNotBlank() } ?: "a project")
            "break" -> append(' ')
            "text" -> s.text?.let { append(it) }
            else -> s.children.forEach { add(it) }
        }
    }
    this@plain.forEach { add(it) }
}
