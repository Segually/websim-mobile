package dev.segually.websim.data

import dev.segually.websim.auth.AuthManager
import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class ApiException(val status: Int, message: String) : Exception(message)

/** A page of project cards plus how to ask for the next one. */
class ProjectPage(val items: List<ProjectEntry>, val next: String?)

/** Typed calls to `https://websim.com/api/v1`; every endpoint here was checked against the live API. */
class WebsimApi(private val auth: AuthManager) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private suspend inline fun <reified T> get(path: String, query: Map<String, String> = emptyMap()): T {
        val r = auth.api(HttpMethod.Get, path, query)
        if (!r.ok) throw ApiException(r.status, "GET $path failed (${r.status})")
        return json.decodeFromString<T>(r.body)
    }

    /** `GET /feed/trending` — the home tabs. [next] is the offset. */
    suspend fun feed(tab: FeedTab, mobile: Boolean, offset: Int): ProjectPage {
        val res = get<TrendingResponse>(
            "/feed/trending",
            mapOf("limit" to "24", "offset" to "$offset", "feed" to if (mobile) tab.mobileFeed else tab.desktopFeed, "range" to tab.range),
        )
        val items = res.feed.data.filter { it.project != null }
        return ProjectPage(items, if (res.feed.meta.hasNextPage) "${offset + res.feed.data.size}" else null)
    }

    /** `GET /feed/merged?limit=24` — the carousel on the signed-out home (works without a session). */
    suspend fun merged(): List<ProjectEntry> =
        get<MergedResponse>("/feed/merged", mapOf("limit" to "24")).data.filter { it.type == "project" }.mapNotNull { it.data }.filter { it.project != null }

    /** `GET /feed/trending?feed=hot|hot_mobile` — the grid on the signed-out home. */
    suspend fun publicHot(mobile: Boolean, offset: Int): ProjectPage {
        val res = get<TrendingResponse>("/feed/trending", mapOf("limit" to "24", "offset" to "$offset", "feed" to if (mobile) "hot_mobile" else "hot"))
        val items = res.feed.data.filter { it.project != null }
        return ProjectPage(items, if (res.feed.meta.hasNextPage) "${offset + res.feed.data.size}" else null)
    }

    /** `GET /feed/search/best/:search` — the site stops paging when a page comes back empty. */
    suspend fun search(query: String, offset: Int): ProjectPage {
        val res = get<TrendingResponse>("/feed/search/best/${query.encodeURLPathPart()}", mapOf("limit" to "36", "offset" to "$offset"))
        val items = res.feed.data.filter { it.project != null }
        return ProjectPage(items, if (res.feed.data.isNotEmpty()) "${offset + 36}" else null)
    }

    /** `GET /user/likes` (cursor paged). */
    suspend fun likes(after: String?): ProjectPage {
        val q = buildMap { put("first", "20"); if (after != null) put("after", after) }
        val res = get<LikesResponse>("/user/likes", q)
        return ProjectPage(res.likes.data.filter { it.project != null }, res.likes.meta.endCursor.takeIf { res.likes.meta.hasNextPage })
    }

    /** `GET /user/projects` (cursor paged); [filter] is "all", "liked" or "posted" like the panel's tabs. */
    suspend fun myProjects(after: String?, query: String, filter: String): ProjectPage {
        val q = buildMap {
            put("first", "24"); put("sort_by", "updated_at"); put("has_revision", "true")
            if (after != null) put("after", after)
            if (query.isNotBlank()) put("query", query)
            if (filter == "liked") put("liked_by_owner", "true")
            if (filter == "posted") put("posted", "true")
        }
        val res = get<UserProjectsResponse>("/user/projects", q)
        return ProjectPage(res.projects.data.filter { it.project != null }, res.projects.meta.endCursor.takeIf { res.projects.meta.hasNextPage })
    }

    /** `GET /feed/posts?limit=6&offset=&sort=for_you|following|latest` (what the Feed tab requests). */
    suspend fun posts(sort: String, offset: Int): PostsPage {
        val res = get<PostsResponse>("/feed/posts", mapOf("limit" to "6", "offset" to "$offset", "sort" to sort, "include_debug_info" to "false"))
        val projects = res.includedProjects.mapNotNull { e -> e.project?.id?.let { it to e } }.toMap()
        return PostsPage(res.data.map { it.comment }.filter { !it.deleted }, projects, res.meta.hasNextPage)
    }

    /** `GET /emoji-data/15` (emoji-mart data) reduced to shortcode → native glyph. */
    suspend fun emojiGlyphs(): Map<String, String> {
        val root = get<kotlinx.serialization.json.JsonObject>("/emoji-data/15")
        val emojis = root["emojis"] as? kotlinx.serialization.json.JsonObject ?: return emptyMap()
        return buildMap {
            for ((id, v) in emojis) {
                val skins = (v as? kotlinx.serialization.json.JsonObject)?.get("skins") as? kotlinx.serialization.json.JsonArray ?: continue
                val native = ((skins.firstOrNull() as? kotlinx.serialization.json.JsonObject)?.get("native") as? kotlinx.serialization.json.JsonPrimitive)?.content
                if (native != null) put(id, native)
            }
        }
    }

    suspend fun notifications(): NotificationPage = get<NotificationsResponse>("/user/notifications").notifications

    /** `POST /feedback` with the body the site's dialog sends. */
    suspend fun sendFeedback(category: FeedbackCategory, text: String, pageUrl: String) {
        val body = buildJsonObject {
            put("feedback_text", text)
            put("category", category.wire)
            put("page_url", pageUrl)
        }
        val r = auth.api(HttpMethod.Post, "/feedback", body = json.encodeToString(body))
        if (!r.ok) throw ApiException(r.status, "Couldn't send feedback (${r.status})")
    }
}
