package dev.segually.websim.data

import dev.segually.websim.auth.AuthManager
import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

const val FEED_PROJECT_ID = "kh9_z79286jjr053ev06"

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
    suspend fun feed(tab: FeedTab, mobile: Boolean, offset: Int, range: String = tab.range): ProjectPage {
        val res = get<TrendingResponse>(
            "/feed/trending",
            mapOf("limit" to "24", "offset" to "$offset", "feed" to if (mobile) tab.mobileFeed else tab.desktopFeed, "range" to range),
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
    /** Emoji-mart data: native glyph, sprite-sheet cell and categories per shortcode. */
    class EmojiData(val glyphs: Map<String, String>, val cells: Map<String, Pair<Int, Int>>, val categories: List<Pair<String, List<String>>>)

    suspend fun emojiData(): EmojiData {
        val root = get<kotlinx.serialization.json.JsonObject>("/emoji-data/15")
        val cats = (root["categories"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { c ->
            val o = c as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
            val id = (o["id"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return@mapNotNull null
            id to ((o["emojis"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content } ?: emptyList())
        } ?: emptyList()
        val glyphs = HashMap<String, String>(); val cells = HashMap<String, Pair<Int, Int>>()
        val emojis = root["emojis"] as? kotlinx.serialization.json.JsonObject
        for ((id, v) in emojis ?: kotlinx.serialization.json.JsonObject(emptyMap())) {
            val skin = ((v as? kotlinx.serialization.json.JsonObject)?.get("skins") as? kotlinx.serialization.json.JsonArray)?.firstOrNull() as? kotlinx.serialization.json.JsonObject ?: continue
            (skin["native"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.let { glyphs[id] = it }
            val x = (skin["x"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull()
            val y = (skin["y"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull()
            if (x != null && y != null) cells[id] = x to y
        }
        return EmojiData(glyphs, cells, cats)
    }

    /** `GET /user/recently-used-emojis` → `{emojis:[{emoji,frecency_score}]}`, best first (what "Frequently used" shows). */
    suspend fun recentEmojis(): List<String> {
        val root = get<kotlinx.serialization.json.JsonObject>("/user/recently-used-emojis")
        return (root["emojis"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { e ->
            val o = e as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
            ((o["emoji"] as? kotlinx.serialization.json.JsonPrimitive)?.content) to ((o["frecency_score"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toDoubleOrNull() ?: 0.0)
        }?.sortedByDescending { it.second }?.mapNotNull { it.first } ?: emptyList()
    }

    /** `GET /projects/:id/comments?first=20&sort_by=best&only_video=false[&after=cursor]` — exactly what the site requests. */
    suspend fun comments(projectId: String, after: String? = null): CommentsChunk {
        val q = buildMap { put("first", "20"); put("sort_by", "best"); put("only_video", "false"); if (after != null) put("after", after) }
        val res = get<CommentsResponse>("/projects/$projectId/comments", q).comments
        return CommentsChunk(res.data.map { it.comment }.filter { !it.deleted }, res.meta.endCursor.takeIf { res.meta.hasNextPage })
    }

    /** `GET /recommended-projects?project_id=&owner=` — what the site's "Next up" panel lists. */
    suspend fun recommended(projectId: String, ownerId: String?): List<ProjectEntry> =
        get<RecommendedResponse>("/recommended-projects", buildMap { put("project_id", projectId); if (ownerId != null) put("owner", ownerId) }).projects.filter { it.project != null }

    /** `GET /projects/:id` — one project (the /v2 path is not under /api/v1: it answers 403 there). */
    suspend fun project(id: String): ProjectEntry = get("/projects/$id")

    /** `GET /users/:user` → `{user}` (avatar for a notification's `usernames[0]`). */
    suspend fun user(username: String): ApiUser = get<UserResponse>("/users/${username.encodeURLPathPart()}").user

    /** A Feed-tab post: the site posts a comment with `source: "comments"` on its fixed feed project. */
    /** `GET /dashboard/creator-earnings?period=` (all_time, last_day, last_week, last_month). */
    suspend fun creatorEarnings(period: String): EarningsData = get<EarningsResponse>("/dashboard/creator-earnings", mapOf("period" to period)).data

    suspend fun userSettings(): UserSettings = get<UserSettingsResponse>("/user/settings").settings

    /** `PATCH /user/settings` with a single field (verified live; needs the bearer token, a cookie alone gets 401). */
    suspend fun patchSettings(field: String, value: Boolean?, text: String? = null): UserSettings {
        val body = buildJsonObject { if (text != null) put(field, text) else put(field, value) }.toString()
        val r = auth.api(HttpMethod.Patch, "/user/settings", body = body)
        if (!r.ok) throw ApiException(r.status, "settings failed (${r.status})")
        return json.decodeFromString<UserSettingsResponse>(r.body).settings
    }

    /** `POST /check-username` `{username}` → `{available, valid}` (verified live). */
    suspend fun checkUsername(name: String): Pair<Boolean, Boolean> {
        val r = auth.api(HttpMethod.Post, "/check-username", body = buildJsonObject { put("username", name) }.toString())
        if (!r.ok) throw ApiException(r.status, "check failed (${r.status})")
        val o = kotlinx.serialization.json.Json.parseToJsonElement(r.body) as kotlinx.serialization.json.JsonObject
        fun b(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content == "true"
        return b("valid") to b("available")
    }

    /** `PATCH /user` `{username}` → `{user}` (verified live). */
    suspend fun setUsername(name: String) {
        val r = auth.api(HttpMethod.Patch, "/user", body = buildJsonObject { put("username", name) }.toString())
        if (!r.ok) throw ApiException(r.status, "rename failed (${r.status})")
    }

    /** Chime URL as the site builds it (verified in the browser): `<bucket>.c.websim.com/<file>?v=<version>` from `bucket/version/file`. */
    fun playChime(sfxAssetPath: String) {
        val parts = sfxAssetPath.split('/')
        if (parts.size < 3) return
        auth.playSound("https://${parts[0]}.c.websim.com/${parts.drop(2).joinToString("/")}?v=${parts[1]}")
    }

    suspend fun identities(): List<String> = auth.identities()

    /** The Settings integration rows: `GET /openai/status`, `/tiktok/status` → `{connected}`, `/youtube/status` → `{hasAccess}`, `/builder/claude/status` → `{signed_in}`. */
    suspend fun integrationStatus(): Map<String, Boolean> {
        suspend fun flag(path: String, key: String): Boolean = runCatching {
            ((kotlinx.serialization.json.Json.parseToJsonElement(auth.api(HttpMethod.Get, path).body) as? kotlinx.serialization.json.JsonObject)?.get(key) as? kotlinx.serialization.json.JsonPrimitive)?.content == "true"
        }.getOrDefault(false)
        return mapOf("chatgpt" to flag("/openai/status", "connected"), "tiktok" to flag("/tiktok/status", "connected"), "youtube" to flag("/youtube/status", "hasAccess"), "claude" to flag("/builder/claude/status", "signed_in"))
    }

    suspend fun connectedApps(): List<ConnectedApp> = get<ConnectedAppsResponse>("/user/connected-apps").apps

    /** `GET /assets2/user/liked-assets?limit=20&offset=` (entry fields from the bundle). */
    suspend fun likedAssets(offset: Int): List<LikedAsset> =
        get<LikedAssetsResponse>("/assets2/user/liked-assets", mapOf("limit" to "20", "offset" to "$offset")).data

    /** `POST /assets2/:bucket_key/like` `{action:"like"|"unlike"}` (bundle only). */
    suspend fun likeAsset(bucketKey: String, like: Boolean) {
        val r = auth.api(HttpMethod.Post, "/assets2/$bucketKey/like", body = buildJsonObject { put("action", if (like) "like" else "unlike") }.toString())
        if (!r.ok) throw ApiException(r.status, "asset like failed (${r.status})")
    }

    suspend fun balances(): Balances = get<BalancesResponse>("/user/balances").balances
    suspend fun rewards(): List<Reward> = get<RewardsResponse>("/user/rewards").rewards

    /** `POST /user/rewards/claim` `{type}` → `{rewards:[...]}` (verified live with `daily_claim`). */
    suspend fun claimReward(type: String): List<Reward> {
        val r = auth.api(HttpMethod.Post, "/user/rewards/claim", body = buildJsonObject { put("type", type) }.toString())
        if (!r.ok) throw ApiException(r.status, "Couldn't claim (${r.status})")
        return json.decodeFromString<RewardsResponse>(r.body).rewards
    }

    suspend fun planData(): PlanData = get("/user/subscription/plan-data")

    /** `GET /users/:user/stats` (followers, following, views). */
    suspend fun userStats(username: String): UserStats = get<UserStatsResponse>("/users/${username.encodeURLPathPart()}/stats").stats

    /** `GET /users/:user/projects` (the profile's Projects tab; cursor paged, 28 at a time). */
    suspend fun userProjects(username: String, after: String?): ProjectPage {
        val q = buildMap { put("has_site", "true"); put("posted", "true"); put("first", "28"); put("sort_by", "updated_at"); if (after != null) put("after", after) }
        val res = get<UserProjectsResponse>("/users/${username.encodeURLPathPart()}/projects", q)
        return ProjectPage(res.projects.data.filter { it.project != null }, res.projects.meta.endCursor.takeIf { res.projects.meta.hasNextPage })
    }

    /** `GET /users/:user/likes` (the profile's Likes tab). */
    suspend fun userLikes(username: String, after: String?): ProjectPage {
        val q = buildMap { put("first", "20"); if (after != null) put("after", after) }
        val res = get<LikesResponse>("/users/${username.encodeURLPathPart()}/likes", q)
        return ProjectPage(res.likes.data.filter { it.project != null }, res.likes.meta.endCursor.takeIf { res.likes.meta.hasNextPage })
    }

    /** `GET /feed/posts?sort=user&username=` (the profile's Posts tab). */
    suspend fun userPosts(username: String, offset: Int): PostsPage {
        val res = get<PostsResponse>("/feed/posts", mapOf("limit" to "6", "offset" to "$offset", "sort" to "user", "username" to username, "include_debug_info" to "false"))
        val projects = res.includedProjects.mapNotNull { e -> e.project?.id?.let { it to e } }.toMap()
        return PostsPage(res.data.map { it.comment }.filter { !it.deleted }, projects, res.meta.hasNextPage)
    }

    /** Ids the signed-in user follows (`GET /users/:me/following-users`, the first 100 like the site's panel). */
    suspend fun followingIds(userId: String): Set<String> =
        get<FollowsResponse>("/users/$userId/following-users", mapOf("first" to "100")).data.map { it.followingId }.toSet()

    /** `GET /users/:id/follower-users|following-users?first=100&include=[...]` — the lists the counts open (`included` holds the users). */
    suspend fun followList(userId: String, followers: Boolean, after: String?): UsersPage {
        val q = buildMap {
            put("first", "100"); put("include", if (followers) "[\"follower\"]" else "[\"following\"]")
            if (after != null) put("after", after)
        }
        val res = get<FollowsResponse>("/users/$userId/${if (followers) "follower-users" else "following-users"}", q)
        val order = res.data.map { if (followers) it.followerId else it.followingId }
        val byId = res.included.associateBy { it.id }
        return UsersPage(order.mapNotNull { byId[it] }, res.meta.endCursor.takeIf { res.meta.hasNext })
    }

    /** `POST|DELETE /users/:me/following-users/:target` → 201 / 204 (verified live). */
    suspend fun setFollowing(me: String, target: String, follow: Boolean) {
        val r = auth.api(if (follow) HttpMethod.Post else HttpMethod.Delete, "/users/$me/following-users/$target", emptyMap(), null)
        if (!r.ok) throw ApiException(r.status, "follow failed (${r.status})")
    }

    /** `GET /users/:me/blocked-users` → `{data:[{blocker_id, blocked_id, created_at}]}` (verified live). */
    suspend fun blockedIds(me: String): Set<String> =
        get<BlocksResponse>("/users/$me/blocked-users", mapOf("first" to "100")).data.map { it.blockedId }.toSet()

    /** `POST|DELETE /users/:me/blocked-users/:target` → 201 / 204 (verified live). */
    suspend fun setBlocked(me: String, target: String, block: Boolean) {
        val r = auth.api(if (block) HttpMethod.Post else HttpMethod.Delete, "/users/$me/blocked-users/$target", emptyMap(), null)
        if (!r.ok) throw ApiException(r.status, "block failed (${r.status})")
    }

    suspend fun postFeed(text: String): ApiComment = postComment(FEED_PROJECT_ID, text, source = "comments")

    /** `POST /projects/:id/comments` `{content, source:"project", parent_comment_id?, reply_to_id?}` → 201 `{comment}` (verified live). */
    suspend fun postComment(projectId: String, text: String, parentId: String? = null, replyToId: String? = null, source: String = "project"): ApiComment {
        val body = buildJsonObject {
            put("content", text)
            put("source", source)
            if (parentId != null) put("parent_comment_id", parentId)
            if (replyToId != null) put("reply_to_id", replyToId)
        }.toString()
        val r = auth.api(HttpMethod.Post, "/projects/$projectId/comments", body = body)
        if (!r.ok) throw ApiException(r.status, "Couldn't post comment (${r.status})")
        return json.decodeFromString<PostEntry>(r.body).comment
    }

    /** `DELETE /projects/:id/comments/:cid` → 204 (verified live). */
    suspend fun deleteComment(projectId: String, commentId: String) {
        val r = auth.api(HttpMethod.Delete, "/projects/$projectId/comments/$commentId")
        if (!r.ok) throw ApiException(r.status, "Couldn't delete (${r.status})")
    }

    /** `POST /reports` `{type:"comment", reason, comment_id}` (from the site's bundle; reasons are the keys of its `W9` table). */
    suspend fun reportComment(commentId: String, reason: String) {
        val r = auth.api(HttpMethod.Post, "/reports", body = buildJsonObject { put("type", "comment"); put("reason", reason); put("comment_id", commentId) }.toString())
        if (!r.ok) throw ApiException(r.status, "Couldn't report (${r.status})")
    }

    /** `POST` / `DELETE /projects/:id/comments/:cid/reactions` `{emoji}` (verified live with "heart"). */
    suspend fun react(projectId: String, commentId: String, emoji: String, add: Boolean) {
        val r = auth.api(if (add) HttpMethod.Post else HttpMethod.Delete, "/projects/$projectId/comments/$commentId/reactions", body = buildJsonObject { put("emoji", emoji) }.toString())
        if (!r.ok) throw ApiException(r.status, "Couldn't react (${r.status})")
    }

    /** `GET /projects/:id/comments/:cid/replies?last=20` — the site reverses the page, so oldest first. */
    suspend fun replies(projectId: String, commentId: String): List<ApiComment> =
        get<CommentsResponse>("/projects/$projectId/comments/$commentId/replies", mapOf("last" to "20")).comments.data.map { it.comment }.filter { !it.deleted }.reversed()

    /** `GET /project/:id/like` → `{like: null | {...}}`. */
    suspend fun isLiked(projectId: String): Boolean = get<LikeResponse>("/project/$projectId/like").like != null

    /** `POST` (body `{site_id, project_version, isMobile}`) / `DELETE /project/:id/like`. */
    suspend fun setLiked(projectId: String, liked: Boolean, siteId: String?, version: Int?, mobile: Boolean) {
        // The site's POST body (verified live: without it the API answers 500).
        val body = if (liked) buildJsonObject {
            put("site_id", siteId ?: "")
            put("project_version", version ?: 0)
            put("isMobile", mobile)
        }.toString() else null
        val r = auth.api(if (liked) HttpMethod.Post else HttpMethod.Delete, "/project/$projectId/like", body = body)
        if (!r.ok) throw ApiException(r.status, "Couldn't update like (${r.status})")
    }

    /** `PUT /user/notifications` `{read: true}` — the site fires it when the notifications panel mounts with unread items. */
    suspend fun markAllRead() {
        val r = auth.api(HttpMethod.Put, "/user/notifications", body = """{"read":true}""")
        if (!r.ok) throw ApiException(r.status, "Couldn't mark notifications read (${r.status})")
    }

    /** `PATCH /user/notifications/:id` `{read: true}` (read from the site's bundle). */
    suspend fun markRead(id: String) {
        val r = auth.api(HttpMethod.Patch, "/user/notifications/$id", body = """{"read":true}""")
        if (!r.ok) throw ApiException(r.status, "Couldn't mark read (${r.status})")
    }

    /** "Mute this project" on a project notification: `DELETE /projects/:id/subscription` (`PUT` re-subscribes). */
    suspend fun muteProject(projectId: String) {
        val r = auth.api(HttpMethod.Delete, "/projects/$projectId/subscription")
        if (!r.ok) throw ApiException(r.status, "Couldn't mute project (${r.status})")
    }

    /** `GET /user/subscription` — the plan behind the profile menu's "Upgrade/Manage Plan (name)". */
    suspend fun subscription(): ApiSubscription? = get<SubscriptionResponse>("/user/subscription").subscription

    suspend fun notifications(after: String? = null): NotificationPage =
        get<NotificationsResponse>("/user/notifications", if (after != null) mapOf("after" to after) else emptyMap()).notifications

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
