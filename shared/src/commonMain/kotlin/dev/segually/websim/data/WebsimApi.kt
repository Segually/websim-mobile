package dev.segually.websim.data

import io.ktor.http.encodeURLParameter
import kotlinx.serialization.json.jsonObject as jsonObj
import dev.segually.websim.auth.AuthManager
import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.coroutines.async

const val FEED_PROJECT_ID = "kh9_z79286jjr053ev06"

class ApiException(val status: Int, message: String) : Exception(message)

/** A page of project cards plus how to ask for the next one. */
class ProjectPage(val items: List<ProjectEntry>, val next: String?)

/** Typed calls to `https://websim.com/api/v1`; every endpoint here was checked against the live API. */
const val BACKEND_PAGE = 500

class WebsimApi(private val auth: AuthManager) {
    val platform get() = auth.platform

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private suspend inline fun <reified T> get(path: String, query: Map<String, String> = emptyMap()): T {
        val r = auth.api(HttpMethod.Get, path, query)
        if (!r.ok) throw ApiException(r.status, "GET $path failed (${r.status})")
        return try { json.decodeFromString<T>(r.body) } catch (e: kotlinx.serialization.SerializationException) {
            Anomalies.report("api", "unexpected response shape: GET $path: ${e.message?.lineSequence()?.firstOrNull()}")
            throw e
        }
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
    /** [sort] is the site's `sort_by`: `best` or `created_at`. */
    suspend fun comments(projectId: String, after: String? = null, sort: String = "best"): CommentsChunk {
        val q = buildMap { put("first", "20"); put("sort_by", sort); put("only_video", "false"); if (after != null) put("after", after) }
        val res = get<CommentsResponse>("/projects/$projectId/comments", q).comments
        return CommentsChunk(res.data.map { it.comment }.filter { !it.deleted }, res.meta.endCursor.takeIf { res.meta.hasNextPage })
    }

    /** `GET /recommended-projects?project_id=&owner=` — what the site's "Next up" panel lists. */
    suspend fun recommended(projectId: String, ownerId: String?): List<ProjectEntry> =
        get<RecommendedResponse>("/recommended-projects", buildMap { put("project_id", projectId); if (ownerId != null) put("owner", ownerId) }).projects.filter { it.project != null }

    /** `GET /projects/:id` — one project (the /v2 path is not under /api/v1: it answers 403 there). */
    suspend fun project(id: String): ProjectEntry = get("/projects/$id")
    /** `GET /users/:user/profile-project`: the project the site runs as a profile's main area (same shape as `/projects/:id`); null when none is set (404). */
    suspend fun profileProject(username: String): ProjectEntry? =
        try { get<ProjectEntry>("/users/${username.encodeURLPathPart()}/profile-project") } catch (e: ApiException) { if (e.status == 404) null else throw e }
    suspend fun projectBySlug(username: String, slug: String): ProjectEntry = get("/users/$username/slugs/$slug")
    /** The signed-in user's access token (refreshed first when it is about to expire); null when signed out. */
    suspend fun accessToken(): String? = auth.accessToken()
    suspend fun siteCookies(): List<Pair<String, String>> = auth.siteCookies()
    /** `PUT` / `DELETE /projects/:id/subscription`: notifications from one project. */
    suspend fun setSubscription(projectId: String, on: Boolean) {
        val r = auth.api(if (on) HttpMethod.Put else HttpMethod.Delete, "/projects/$projectId/subscription")
        if (!r.ok) throw ApiException(r.status, "subscription failed (${r.status})")
    }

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

    suspend fun linkIdentity(provider: dev.segually.websim.auth.AuthProvider): String? = auth.linkIdentity(provider)

    /** Opens a link in the system browser (the desktop host does this; the Android in-app browser is login-only). */
    fun openExternal(url: String) = auth.platform.browser.open(url)

    /** The host's background-notification switch, null where unsupported. */
    val background get() = auth.platform.background

    suspend fun identities(): List<String> = auth.identities()

    /** The Settings integration rows: `GET /openai/status`, `/tiktok/status` → `{connected}`, `/youtube/status` → `{hasAccess}`, `/builder/claude/status` → `{signed_in}`. */
    suspend fun integrationStatus(): Map<String, Boolean> {
        suspend fun flag(path: String, key: String): Boolean = runCatching {
            ((kotlinx.serialization.json.Json.parseToJsonElement(auth.api(HttpMethod.Get, path).body) as? kotlinx.serialization.json.JsonObject)?.get(key) as? kotlinx.serialization.json.JsonPrimitive)?.content == "true"
        }.getOrDefault(false)
        return mapOf("chatgpt" to flag("/openai/status", "connected"), "tiktok" to flag("/tiktok/status", "connected"), "youtube" to flag("/youtube/status", "hasAccess"), "claude" to flag("/builder/claude/status", "signed_in"))
    }

    data class DeviceCode(val userCode: String, val deviceAuthId: String, val verificationUrl: String, val intervalSec: Int)

    /** `POST /openai/login/start` → `{user_code, device_auth_id, verification_url, interval}` (verified live). */
    suspend fun openaiStart(): DeviceCode {
        val r = auth.api(HttpMethod.Post, "/openai/login/start", body = "{}")
        if (r.status !in 200..299) throw ApiException(r.status, "Couldn't start the ChatGPT sign-in")
        val o = kotlinx.serialization.json.Json.parseToJsonElement(r.body) as kotlinx.serialization.json.JsonObject
        fun s(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: ""
        return DeviceCode(s("user_code"), s("device_auth_id"), s("verification_url"), s("interval").toIntOrNull() ?: 5)
    }

    /**
     * Polls `auth.openai.com/api/accounts/deviceauth/token` like the site does, then `POST /openai/login/complete`.
     * Returns the connected email/plan once the user approved the code, null while still pending.
     */
    suspend fun openaiPoll(code: DeviceCode): Pair<String?, String?>? {
        val body = buildJsonObject { put("device_auth_id", code.deviceAuthId); put("user_code", code.userCode) }.toString()
        val r = runCatching { auth.postExternal("https://auth.openai.com/api/accounts/deviceauth/token", body) }.getOrNull() ?: return null
        if (r.status == 403 || r.status == 404 || r.status == 429 || r.status >= 500) return null
        if (r.status !in 200..299) throw ApiException(r.status, "ChatGPT sign-in failed")
        val t = kotlinx.serialization.json.Json.parseToJsonElement(r.body) as kotlinx.serialization.json.JsonObject
        fun s(o: kotlinx.serialization.json.JsonObject, k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content
        val done = auth.api(HttpMethod.Post, "/openai/login/complete", body = buildJsonObject {
            put("user_code", code.userCode); put("authorization_code", s(t, "authorization_code") ?: ""); put("code_verifier", s(t, "code_verifier") ?: "")
        }.toString())
        if (done.status !in 200..299) throw ApiException(done.status, "ChatGPT sign-in failed")
        val o = kotlinx.serialization.json.Json.parseToJsonElement(done.body) as kotlinx.serialization.json.JsonObject
        if (s(o, "status") != "connected") throw ApiException(400, "That code expired — start the sign-in again.")
        return s(o, "email") to s(o, "plan_type")
    }

    /** `POST /builder/claude/sign-out` (endpoint from the site bundle; not exercised live). */
    suspend fun claudeSignOut() {
        val r = auth.api(HttpMethod.Post, "/builder/claude/sign-out", body = "{}")
        if (r.status !in 200..299) throw ApiException(r.status, "Failed to sign out of Claude")
    }

    /** `DELETE /auth/google/unlink` — what the site's YouTube disconnect calls (bundle only; not exercised live). */
    suspend fun youtubeUnlink() {
        val r = auth.api(HttpMethod.Delete, "/auth/google/unlink")
        if (r.status != 200) throw ApiException(r.status, "Failed to disconnect YouTube")
    }

    suspend fun startTikTokConnect(): String? = auth.startTikTokConnect()

    /** `DELETE /auth/tiktok/unlink` (bundle only). */
    suspend fun tiktokUnlink() {
        val r = auth.api(HttpMethod.Delete, "/auth/tiktok/unlink")
        if (!r.ok) throw ApiException(r.status, "Failed to disconnect TikTok")
    }

    suspend fun openaiDisconnect() {
        val r = auth.api(HttpMethod.Post, "/openai/disconnect", body = "{}")
        if (r.status !in 200..299) throw ApiException(r.status, "Failed to disconnect ChatGPT")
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

    /** A poll to attach (`data` in the site's body); [expiresAt] is ISO-8601 or null for "never closes". */
    class PollDraft(val question: String, val options: List<String>, val expiresAt: String?)

    /**
     * `POST /projects/:id/comments` `{content, source, parent_comment_id?, reply_to_id?}` → 201 `{comment}` (verified live).
     * The site's own composers send `source: "comments"`; `"project"` is what a project's own code sends through its
     * `postComment` bridge, and the site labels those "App" ("Posted by the project app on this user's behalf").
     */
    suspend fun postComment(projectId: String, text: String, parentId: String? = null, replyToId: String? = null, source: String = "comments", credits: Int? = null, poll: PollDraft? = null): ApiComment {
        val body = buildJsonObject {
            put("content", text)
            put("source", source)
            if (credits != null && credits >= 10) put("credits", credits)
            if (poll != null) put("data", buildJsonObject {
                put("type", "poll"); put("question", poll.question)
                put("options", kotlinx.serialization.json.JsonArray(poll.options.map { o -> buildJsonObject { put("label", o) } }))
                put("expires_at", poll.expiresAt?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
            })
            if (parentId != null) put("parent_comment_id", parentId)
            if (replyToId != null) put("reply_to_id", replyToId)
        }.toString()
        val r = auth.api(HttpMethod.Post, "/projects/$projectId/comments", body = body)
        if (!r.ok) throw ApiException(r.status, "Couldn't post comment (${r.status})")
        return json.decodeFromString<PostEntry>(r.body).comment
    }

    /**
     * The builder's "Post" (read from the site's own requests): a `project_post` comment pinned to the revision,
     * then `PATCH /projects/:id {posted: true, visibility: "public"}`.
     */
    suspend fun publishProject(projectId: String, text: String, revisionId: String, version: Int) {
        val comment = buildJsonObject {
            put("content", text); put("parent_comment_id", kotlinx.serialization.json.JsonNull); put("source", "comments")
            put("data", buildJsonObject { put("type", "project_post"); put("project_revision_id", revisionId); put("project_id", projectId); put("project_version", version) })
        }.toString()
        val c = auth.api(HttpMethod.Post, "/projects/$projectId/comments", body = comment)
        if (!c.ok) throw ApiException(c.status, "Couldn't post (${c.status})")
        val p = auth.api(HttpMethod.Patch, "/projects/$projectId", body = buildJsonObject { put("posted", true); put("visibility", "public") }.toString())
        if (!p.ok) throw ApiException(p.status, "Couldn't publish (${p.status})")
    }

    /** `DELETE /projects/:id/comments/:cid` → 204 (verified live). */
    suspend fun deleteComment(projectId: String, commentId: String) {
        val r = auth.api(HttpMethod.Delete, "/projects/$projectId/comments/$commentId")
        if (!r.ok) throw ApiException(r.status, "Couldn't delete (${r.status})")
    }

    /** `PATCH /projects/:id/comments/:cid` `{pinned}` → 200 (the project's creator pins; verified live). */
    suspend fun pinComment(projectId: String, commentId: String, pinned: Boolean) {
        val r = auth.api(HttpMethod.Patch, "/projects/$projectId/comments/$commentId", body = buildJsonObject { put("pinned", pinned) }.toString())
        if (!r.ok) throw ApiException(r.status, "Couldn't ${if (pinned) "pin" else "unpin"} (${r.status})")
    }

    /** `POST /reports` `{type:"comment", reason, comment_id}` (from the site's bundle; reasons are the keys of its `W9` table). */
    suspend fun reportComment(commentId: String, reason: String) {
        val r = auth.api(HttpMethod.Post, "/reports", body = buildJsonObject { put("type", "comment"); put("reason", reason); put("comment_id", commentId) }.toString())
        if (!r.ok) throw ApiException(r.status, "Couldn't report (${r.status})")
    }

    suspend fun poll(projectId: String, commentId: String): PollState = get<PollResponse>("/projects/$projectId/comments/$commentId/poll").poll

    /** `PUT /projects/:id/comments/:cid/poll/vote` `{option}` (verified live; also changes an earlier vote). */
    suspend fun votePoll(projectId: String, commentId: String, option: Int): PollState {
        val r = auth.api(HttpMethod.Put, "/projects/$projectId/comments/$commentId/poll/vote", body = buildJsonObject { put("option", option) }.toString())
        if (!r.ok) throw ApiException(r.status, "Couldn't vote (${r.status})")
        return json.decodeFromString<PollResponse>(r.body).poll
    }

    /** `POST /projects/:id/revisions/:v/blobs` (multipart `file`) → `{url, id}`; what the site's comment uploader calls (verified live). */
    suspend fun uploadBlob(projectId: String, version: Int, name: String, mime: String, bytes: ByteArray): String {
        val r = auth.upload("/projects/$projectId/revisions/$version/blobs", name, mime, bytes)
        if (!r.ok) throw ApiException(r.status, "Couldn't upload (${r.status})")
        return ((kotlinx.serialization.json.Json.parseToJsonElement(r.body) as kotlinx.serialization.json.JsonObject)["url"] as kotlinx.serialization.json.JsonPrimitive).content
    }

    /** `GET /api/v2/projects/:id/analytics?v1_compat=true` (what the site's Analytics tab requests; the v1 path answers 403 for everyone). */
    suspend fun projectAnalytics(projectId: String): kotlinx.serialization.json.JsonObject {
        val r = auth.api(HttpMethod.Get, "/projects/$projectId/analytics", query = mapOf("v1_compat" to "true"), version = "v2")
        if (!r.ok) throw ApiException(r.status, if (r.status == 403) "Forbidden" else "Couldn't load analytics (${r.status})")
        return kotlinx.serialization.json.Json.parseToJsonElement(r.body) as kotlinx.serialization.json.JsonObject
    }

    /** `POST /reports` `{type:"project", project_id, reason}` (site bundle, same reason keys as comments). */
    suspend fun reportProject(projectId: String, reason: String) {
        val r = auth.api(HttpMethod.Post, "/reports", body = buildJsonObject { put("type", "project"); put("reason", reason); put("project_id", projectId) }.toString())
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

    /** `POST` (body `{site_id, project_version, isMobile}`) / `DELETE /project/:id/dislike` (204): the card's "Less like this" (site bundle). */
    suspend fun setDisliked(projectId: String, disliked: Boolean, siteId: String?, version: Int?, mobile: Boolean) {
        val body = if (disliked) buildJsonObject { put("site_id", siteId ?: ""); put("project_version", version ?: 0); put("isMobile", mobile) }.toString() else null
        val r = auth.api(if (disliked) HttpMethod.Post else HttpMethod.Delete, "/project/$projectId/dislike", body = body)
        if (!r.ok) throw ApiException(r.status, "Couldn't update dislike (${r.status})")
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
    /** `GET /projects/:id/subscription` → `{subscribed, notifications_capable}` (verified live). */
    suspend fun isSubscribed(projectId: String): Boolean = runCatching {
        val r = auth.api(HttpMethod.Get, "/projects/$projectId/subscription")
        r.ok && ((kotlinx.serialization.json.Json.parseToJsonElement(r.body) as? kotlinx.serialization.json.JsonObject)?.get("subscribed") as? kotlinx.serialization.json.JsonPrimitive)?.content == "true"
    }.getOrDefault(false)

    /** `GET /user/project-subscriptions` → `{subscriptions:[{project_id}], projects:[…]}`: the apps allowed to notify the inbox, with the project when it is still visible. */
    suspend fun projectSubscriptions(): List<Pair<String, ApiProject?>> {
        val r = auth.api(HttpMethod.Get, "/user/project-subscriptions")
        if (!r.ok) throw ApiException(r.status, "Couldn't load subscriptions (${r.status})")
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; isLenient = true }
        val o = json.parseToJsonElement(r.body) as kotlinx.serialization.json.JsonObject
        val projects = (o["projects"] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { runCatching { json.decodeFromJsonElement(ApiProject.serializer(), it) }.getOrNull() }.associateBy { it.id }
        return (o["subscriptions"] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { (it as? kotlinx.serialization.json.JsonObject)?.get("project_id")?.let { id -> (id as? kotlinx.serialization.json.JsonPrimitive)?.content } }.map { it to projects[it] }
    }

    /** `PUT` turns a project's notifications back on, `DELETE` mutes them. */
    suspend fun setSubscribed(projectId: String, on: Boolean) {
        val r = auth.api(if (on) HttpMethod.Put else HttpMethod.Delete, "/projects/$projectId/subscription")
        if (!r.ok) throw ApiException(r.status, "Couldn't update notifications (${r.status})")
    }

    suspend fun muteProject(projectId: String) {
        val r = auth.api(HttpMethod.Delete, "/projects/$projectId/subscription")
        if (!r.ok) throw ApiException(r.status, "Couldn't mute project (${r.status})")
    }

    /** Create (`{}`), open (`projectId`+`version`) or remix (`remix = true`) through `POST /builder/sessions`. */
    /** `POST /projects/:id/inbox-attachments`: stages a file for the agent; the answer (`att_id`, `name`, `mime`, `size`) goes into the prompt's `_meta.attachments`. */
    suspend fun inboxAttachment(projectId: String, name: String, mime: String, bytes: ByteArray): kotlinx.serialization.json.JsonObject {
        val r = auth.postRaw("/projects/${projectId.encodeURLPathPart()}/inbox-attachments", mapOf("x-websim-filename" to name.encodeURLParameter()), mime.ifBlank { "application/octet-stream" }, bytes)
        if (r.status !in 200..299) error(Regex("\"message\"\\s*:\\s*\"([^\"]+)\"").find(r.body)?.groupValues?.get(1) ?: "Upload failed (${r.status})")
        return kotlinx.serialization.json.Json.parseToJsonElement(r.body).jsonObj
    }

    suspend fun builderSession(projectId: String? = null, version: Int? = null, remix: Boolean = false): BuilderInfo {
        val body = buildJsonObject {
            if (projectId != null) {
                put("project_id", projectId); put("project_version", version ?: 1)
                if (remix) put("remix", true) else put("version_picked", true)
            }
        }.toString()
        val r = auth.api(HttpMethod.Post, "/builder/sessions", body = body)
        if (!r.ok) throw ApiException(r.status, "Couldn't start the builder (${r.status})")
        return parseBuilderInfo(r.body)
    }

    /** `GET /projects/:id/revisions`: the History tab, newest first. */
    suspend fun revisions(projectId: String): List<RevisionRow> {
        val r = auth.api(HttpMethod.Get, "/projects/$projectId/revisions")
        if (!r.ok) throw ApiException(r.status, "Couldn't load history (${r.status})")
        return parseRevisions(r.body)
    }

    /** `GET /projects/:id/revisions/:version/assets` → the file paths of a revision. */
    /** A text asset's content: `https://project-assets.websim.com/<bucket_key>` (found in the bundle, verified for index.html). */
    suspend fun assetText(bucketKey: String): String {
        val r = auth.getExternal("https://project-assets.websim.com/$bucketKey")
        if (r.status !in 200..299) throw ApiException(r.status, "Couldn't load the file (${r.status})")
        return r.body
    }

    /** Path to bucket key for every file of a version. */
    /** Byte size per path for a revision's files (the site shows `[N tok]` = ceil(size / 3.5) under text files). */
    suspend fun revisionFileSizes(projectId: String, version: Int): Map<String, Long> {
        val r = auth.api(HttpMethod.Get, "/projects/$projectId/revisions/$version/assets")
        if (!r.ok) return emptyMap()
        val arr = (kotlinx.serialization.json.Json.parseToJsonElement(r.body) as? kotlinx.serialization.json.JsonObject)?.get("assets") as? kotlinx.serialization.json.JsonArray ?: return emptyMap()
        return arr.mapNotNull {
            val o = it as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
            val path = (o["path"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return@mapNotNull null
            val size = (o["size"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toLongOrNull() ?: return@mapNotNull null
            path to size
        }.toMap()
    }

    suspend fun revisionFileKeys(projectId: String, version: Int): List<Pair<String, String>> {
        val r = auth.api(HttpMethod.Get, "/projects/$projectId/revisions/$version/assets")
        if (!r.ok) throw ApiException(r.status, "Couldn't load files (${r.status})")
        val arr = kotlinx.serialization.json.Json.parseToJsonElement(r.body).let { (it as? kotlinx.serialization.json.JsonObject)?.get("assets") } as? kotlinx.serialization.json.JsonArray ?: return emptyList()
        return arr.mapNotNull {
            val o = it as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
            val path = (o["path"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return@mapNotNull null
            val key = (o["bucket_key"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return@mapNotNull null
            path to key
        }
    }

    /**
     * The "Download" menu item: every file of [version] as a stored zip, as the site's `projectZip` builds it. Paths that
     * can't unpack safely (control characters, drive prefix, `..`, empty parts, duplicates) and files that fail to load are
     * left out and listed in `SKIPPED.txt`, like the site. Returns the zip and the skipped count.
     */
    suspend fun projectZip(projectId: String, version: Int, maxBytes: Long = 200L * 1024 * 1024): Pair<ByteArray, Int> {
        val r = auth.api(HttpMethod.Get, "/projects/$projectId/revisions/$version/assets")
        if (!r.ok) throw ApiException(r.status, "Couldn't load files (${r.status})")
        val arr = (kotlinx.serialization.json.Json.parseToJsonElement(r.body) as? kotlinx.serialization.json.JsonObject)?.get("assets") as? kotlinx.serialization.json.JsonArray ?: kotlinx.serialization.json.JsonArray(emptyList())
        val zip = ZipWriter()
        val skipped = ArrayList<Triple<String, Long, String>>()
        val seen = HashSet<String>()
        var total = 0L
        val files = arr.mapNotNull { it as? kotlinx.serialization.json.JsonObject }.sortedBy { (it["path"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: "" }
        for (o in files) {
            val raw = (o["path"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: continue
            val key = (o["bucket_key"] as? kotlinx.serialization.json.JsonPrimitive)?.content
            val size = (o["size"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toLongOrNull() ?: 0L
            val path = raw.replace('\\', '/').trimStart('/')
            val parts = path.split('/')
            val bad = when {
                path.any { it.code < 32 || it.code == 127 } -> "its name has a control character"
                Regex("^[a-zA-Z]:").containsMatchIn(path) -> "its name starts with a drive (like C:)"
                path.isEmpty() || parts.any { it == ".." } -> "its path would unpack outside the folder"
                parts.any { it.isEmpty() || it == "." } -> "its path has an empty or \".\" part"
                path.encodeToByteArray().size > 65535 -> "its name is longer than a zip can hold"
                !seen.add(path) -> "it lands on the same path as another file in the list"
                key == null -> "couldn't be read"
                total + size > maxBytes -> "over the ${oneDecimal(maxBytes / 1024.0 / 1024.0)} MB this download can hold"
                else -> null
            }
            if (bad != null) { skipped += Triple(raw, size, bad); continue }
            val bytes = auth.getBytes("https://project-assets.websim.com/$key")
            if (bytes == null) { skipped += Triple(raw, size, "couldn\u2019t be read"); continue }
            total += bytes.size
            val updated = (o["updated_at"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.let { runCatching { kotlin.time.Instant.parse(it).toEpochMilliseconds() }.getOrNull() }
            zip.add(path, bytes, updated)
        }
        if (zip.count == 0) throw ApiException(0, "No file of this version could be read")
        if (skipped.isNotEmpty()) {
            val text = buildString {
                appendLine("These files of the project are not in this zip:"); appendLine()
                for ((p, sz, why) in skipped) appendLine("$p  (${oneDecimal(sz / 1024.0 / 1024.0)} MB): $why")
            }
            zip.add("SKIPPED.txt", text.encodeToByteArray())
        }
        return zip.toByteArray() to skipped.size
    }

    /** `POST /projects/:id/revisions {parent_version}` → the new draft's version (what the site does before an upload when the revision isn't a draft). */
    suspend fun createDraftRevision(projectId: String, parentVersion: Int): Int {
        val r = auth.api(HttpMethod.Post, "/projects/$projectId/revisions", body = buildJsonObject { put("parent_version", parentVersion) }.toString())
        if (!r.ok) throw ApiException(r.status, "Couldn't start a new revision (${r.status})")
        val rev = (kotlinx.serialization.json.Json.parseToJsonElement(r.body) as kotlinx.serialization.json.JsonObject)["project_revision"] as kotlinx.serialization.json.JsonObject
        return (rev["version"] as kotlinx.serialization.json.JsonPrimitive).content.toInt()
    }

    /** `POST /projects/:id/revisions/:v/assets` (multipart, see [dev.segually.websim.auth.AuthManager.uploadAssets]). */
    suspend fun uploadAssets(projectId: String, version: Int, files: List<Triple<String, String, ByteArray>>) {
        val r = auth.uploadAssets("/projects/$projectId/revisions/$version/assets", files)
        if (!r.ok) throw ApiException(r.status, "Couldn't upload files (${r.status})")
    }

    /**
     * The Assets panel's Create → Image / Voice Line: `POST /inference/run_image_generation` or `run_text_to_speech`, then the generated
     * file's bytes (the bundle fetches the returned `url`). Error text follows the bundle: the server's `error`, else a fixed fallback.
     */
    suspend fun generateAsset(projectId: String, voice: Boolean, prompt: String, transparent: Boolean, referenceUrl: String?, voiceSampleUrl: String?): ByteArray {
        val path = if (voice) "/inference/run_text_to_speech" else "/inference/run_image_generation"
        val body = buildJsonObject {
            put("project_id", projectId)
            if (voice) { put("text", prompt); if (voiceSampleUrl != null) put("voice_sample", voiceSampleUrl) }
            else {
                put("prompt", prompt); put("transparent", transparent)
                if (referenceUrl != null) put("image_inputs", kotlinx.serialization.json.JsonArray(listOf(buildJsonObject { put("url", referenceUrl) })))
            }
        }.toString()
        fun obj(b: String) = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(b) as? kotlinx.serialization.json.JsonObject }.getOrNull()
        fun str(o: kotlinx.serialization.json.JsonObject?, k: String) = (o?.get(k) as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
        var r = auth.api(HttpMethod.Post, path, body = body)
        if (voice) {
            // the site retries a busy TTS service (`tts_busy`) up to 4 times, waiting retry_after_seconds clamped to 1..10
            var i = 0
            while (r.status == 503 && str(obj(r.body), "code") == "tts_busy" && i < 3) {
                val w = (obj(r.body)?.get("retry_after_seconds") as? kotlinx.serialization.json.JsonPrimitive)?.content?.toDoubleOrNull()?.coerceIn(1.0, 10.0) ?: 5.0
                kotlinx.coroutines.delay((w * 1000).toLong()); r = auth.api(HttpMethod.Post, path, body = body); i++
            }
        }
        if (!r.ok) {
            val o = obj(r.body)
            throw ApiException(r.status, when (str(o, "code")) {
                "hourly_limit_anonymous" -> if (voice) null else "Hourly image generation limit reached"
                "daily_limit" -> if (voice) null else "Daily image generation limit reached"
                else -> null
            } ?: str(o, "error") ?: if (voice) "Failed to generate voice" else "Failed to generate image")
        }
        val url = str(obj(r.body), "url") ?: throw ApiException(r.status, "No URL returned from generation")
        return auth.getBytes(url) ?: throw ApiException(0, "Failed to fetch generated file")
    }

    /** `GET /pinned`: the projects pinned to the sidebar. */
    suspend fun pinned(): List<ApiPin> {
        val r = auth.api(HttpMethod.Get, "/pinned")
        if (!r.ok) throw ApiException(r.status, "Couldn't load pinned projects (${r.status})")
        return json.decodeFromString<PinnedResponse>(r.body).pinned
    }

    /** `POST /pinned {project_id, rank}` → the new pin's id. */
    suspend fun pin(projectId: String, rank: String): String {
        val r = auth.api(HttpMethod.Post, "/pinned", body = buildJsonObject { put("project_id", projectId); put("rank", rank) }.toString())
        if (!r.ok) throw ApiException(r.status, "Couldn't pin (${r.status})")
        return ((kotlinx.serialization.json.Json.parseToJsonElement(r.body) as kotlinx.serialization.json.JsonObject)["id"] as kotlinx.serialization.json.JsonPrimitive).content
    }

    /** `PATCH /pinned/:id {rank}`: drag-reorder. */
    suspend fun reorderPin(id: String, rank: String) {
        val r = auth.api(HttpMethod.Patch, "/pinned/$id", body = buildJsonObject { put("rank", rank) }.toString())
        if (!r.ok) throw ApiException(r.status, "Couldn't move (${r.status})")
    }

    /** `DELETE /pinned/:id`. */
    suspend fun unpin(id: String) {
        val r = auth.api(HttpMethod.Delete, "/pinned/$id")
        if (!r.ok) throw ApiException(r.status, "Couldn't unpin (${r.status})")
    }

    /** `DELETE /projects/:id/revisions/:version` (the ⋮ menu's Delete; the site shows it when `can_delete`). */
    suspend fun deleteRevision(projectId: String, version: Int) {
        val r = auth.api(HttpMethod.Delete, "/projects/$projectId/revisions/$version")
        if (!r.ok) throw ApiException(r.status, "Couldn't delete the revision (${r.status})")
    }

    /** `GET /projects/:id/permissions` → the `project_permissions` flags by name (`can_edit`, `can_delete`, …); null when the request fails. */
    suspend fun permissions(projectId: String): Map<String, Boolean>? {
        val r = auth.api(HttpMethod.Get, "/projects/$projectId/permissions")
        if (!r.ok) return null
        val o = kotlinx.serialization.json.Json.parseToJsonElement(r.body) as? kotlinx.serialization.json.JsonObject ?: return null
        val d = (o["data"] as? kotlinx.serialization.json.JsonObject) ?: o
        return d.mapNotNull { (k, v) -> (v as? kotlinx.serialization.json.JsonPrimitive)?.content?.toBooleanStrictOrNull()?.let { k to it } }.toMap()
    }

    /** The project's SQLite backend (`server.js` projects): `POST /projects/:id/backend/query` `{sql, params, mode}`. */
    suspend fun backendQuery(projectId: String, sql: String, params: List<kotlinx.serialization.json.JsonElement> = emptyList()): BackendResult {
        val body = buildJsonObject {
            put("sql", sql)
            put("params", kotlinx.serialization.json.JsonArray(params))
            put("mode", "query")
        }.toString()
        val r = auth.api(HttpMethod.Post, "/projects/$projectId/backend/query", body = body)
        val o = runCatching { Json.parseToJsonElement(r.body) as? kotlinx.serialization.json.JsonObject }.getOrNull()
        if (!r.ok) throw ApiException(r.status, (o?.get("error") ?: o?.get("message"))?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content } ?: "Database error (HTTP ${r.status})")
        val columns = (o?.get("columns") as? kotlinx.serialization.json.JsonArray)?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content } ?: emptyList()
        val rows = (o?.get("results") as? kotlinx.serialization.json.JsonArray)?.mapNotNull { it as? kotlinx.serialization.json.JsonObject } ?: emptyList()
        return BackendResult(columns, rows)
    }

    class BackendTable(val name: String, val schema: String?, val rowCount: Int)
    class BackendResult(val columns: List<String>, val rows: List<kotlinx.serialization.json.JsonObject>, val editable: Boolean = false)

    private fun quoteId(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
    private fun quoteLit(s: String) = "'" + s.replace("'", "''") + "'"
    private fun str(o: kotlinx.serialization.json.JsonObject, k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it !is kotlinx.serialization.json.JsonNull }?.content

    /** The Database tab's table list with row counts (`backend-db-tables` query of the site, same SQL). */
    suspend fun backendTables(projectId: String): List<BackendTable> {
        val t = backendQuery(projectId, "SELECT name, sql FROM sqlite_master WHERE type = 'table' AND name NOT GLOB 'sqlite_*' AND name NOT GLOB '_cf_*' ORDER BY name")
            .rows.mapNotNull { r -> str(r, "name")?.let { it to str(r, "sql") } }
        if (t.isEmpty()) return emptyList()
        val counts = HashMap<String, Int>()
        for (chunk in t.chunked(5)) {
            val sql = chunk.joinToString(" UNION ALL ") { "SELECT ${quoteLit(it.first)} AS name, count(*) AS n FROM ${quoteId(it.first)}" }
            backendQuery(projectId, sql).rows.forEach { r -> str(r, "name")?.let { n -> counts[n] = str(r, "n")?.toDoubleOrNull()?.toInt() ?: 0 } }
        }
        return t.map { BackendTable(it.first, it.second, counts[it.first] ?: 0) }
    }

    /** 500 rows of a table from [offset], with SQLite's `rowid` (as `__rowid__`) so rows can be edited; falls back to read-only for tables without one. */
    suspend fun backendRows(projectId: String, table: String, offset: Int): BackendResult {
        val params = listOf<kotlinx.serialization.json.JsonElement>(kotlinx.serialization.json.JsonPrimitive(BACKEND_PAGE), kotlinx.serialization.json.JsonPrimitive(offset))
        return try {
            val r = backendQuery(projectId, "SELECT rowid AS __rowid__, * FROM ${quoteId(table)} LIMIT ? OFFSET ?", params)
            BackendResult(r.columns, r.rows, editable = true)
        } catch (e: ApiException) {
            backendQuery(projectId, "SELECT * FROM ${quoteId(table)} LIMIT ? OFFSET ?", params)
        }
    }

    suspend fun backendUpdate(projectId: String, table: String, rowid: Long, column: String, value: kotlinx.serialization.json.JsonElement) {
        backendQuery(projectId, "UPDATE ${quoteId(table)} SET ${quoteId(column)} = ? WHERE rowid = ?", listOf(value, kotlinx.serialization.json.JsonPrimitive(rowid)))
    }

    suspend fun backendDelete(projectId: String, table: String, rowids: Collection<Long>) {
        for (chunk in rowids.chunked(100)) backendQuery(projectId, "DELETE FROM ${quoteId(table)} WHERE rowid IN (${chunk.joinToString(", ") { "?" }})", chunk.map { kotlinx.serialization.json.JsonPrimitive(it) })
    }

    /** The site's rule for offering View Data on its own projects: the revision holds a `server.js`. */
    suspend fun hasBackend(projectId: String, version: Int): Boolean =
        revisionFileKeys(projectId, version).any { it.first.removePrefix("/") == "server.js" }

    /**
     * Added and removed line counts of a version, from `GET /projects/:id/revisions/:version/edit-history`
     * (`edits[].diff.hunks[].lines`, counted the way the site does: lines starting with `+` or `-`; verified live).
     */
    suspend fun editStats(projectId: String, version: Int): Pair<Int, Int> {
        val r = auth.api(HttpMethod.Get, "/projects/$projectId/revisions/$version/edit-history")
        if (!r.ok) throw ApiException(r.status, "Couldn't load changes (${r.status})")
        var add = 0; var del = 0
        val edits = (kotlinx.serialization.json.Json.parseToJsonElement(r.body) as? kotlinx.serialization.json.JsonObject)?.get("edits") as? kotlinx.serialization.json.JsonArray ?: return 0 to 0
        for (e in edits) {
            val hunks = ((e as? kotlinx.serialization.json.JsonObject)?.get("diff") as? kotlinx.serialization.json.JsonObject)?.get("hunks") as? kotlinx.serialization.json.JsonArray ?: continue
            for (h in hunks) for (l in ((h as? kotlinx.serialization.json.JsonObject)?.get("lines") as? kotlinx.serialization.json.JsonArray).orEmpty()) {
                val t = (l as? kotlinx.serialization.json.JsonPrimitive)?.content ?: continue
                if (t.startsWith("+")) add++ else if (t.startsWith("-")) del++
            }
        }
        return add to del
    }

    suspend fun revisionFiles(projectId: String, version: Int): List<String> {
        val r = auth.api(HttpMethod.Get, "/projects/$projectId/revisions/$version/assets")
        if (!r.ok) throw ApiException(r.status, "Couldn't load files (${r.status})")
        val arr = kotlinx.serialization.json.Json.parseToJsonElement(r.body).let { (it as? kotlinx.serialization.json.JsonObject)?.get("assets") } as? kotlinx.serialization.json.JsonArray ?: return emptyList()
        return arr.mapNotNull { ((it as? kotlinx.serialization.json.JsonObject)?.get("path") as? kotlinx.serialization.json.JsonPrimitive)?.content }
    }

    /**
     * `PATCH /projects/:id` with one change. `comments_mode` ("open"/"closed") and visibility
     * (`{visibility, posted}`) were read from the site's own requests; the others use the same endpoint.
     */
    suspend fun patchProject(projectId: String, fields: Map<String, Any>) {
        val body = buildJsonObject { fields.forEach { (k, v) -> when (v) { is Boolean -> put(k, v); else -> put(k, v.toString()) } } }.toString()
        val r = auth.api(HttpMethod.Patch, "/projects/$projectId", body = body)
        if (!r.ok) throw ApiException(r.status, "Couldn't save (${r.status})")
    }

    /** `DELETE /projects/:id`. */
    suspend fun deleteProject(projectId: String) {
        val r = auth.api(HttpMethod.Delete, "/projects/$projectId")
        if (!r.ok) throw ApiException(r.status, "Couldn't delete (${r.status})")
    }

    /**
     * The site's `B()` in its History row ("Pin as live version"): a draft is first saved as a version
     * (`PATCH /projects/:id/revisions/:v {draft:false}`), then `PATCH /projects/:id {current_version, auto_set_current}`,
     * where auto_set_current is true when the pinned version is at least the newest saved one (read from the site's bundle).
     */
    suspend fun pinVersion(projectId: String, version: Int, draft: Boolean = false) {
        if (draft) {
            val d = auth.api(HttpMethod.Patch, "/projects/$projectId/revisions/$version", body = buildJsonObject { put("draft", false) }.toString())
            if (d.status == 409) throw ApiException(409, "A newer version was saved after v$version was started. Open v$version and save it to merge them, then make it live.")
            if (!d.ok) throw ApiException(d.status, "Couldn't make v$version live.")
        }
        val newest = runCatching { revisions(projectId).filter { !it.draft }.maxOfOrNull { it.version } }.getOrNull()
        val r = auth.api(HttpMethod.Patch, "/projects/$projectId", body = buildJsonObject {
            put("current_version", version)
            if (newest != null) put("auto_set_current", version >= newest)
        }.toString())
        if (r.status == 409) throw ApiException(409, "v$version was deleted, so it can't go live.")
        if (!r.ok) throw ApiException(r.status, "Couldn't make v$version live.")
    }

    /** "Delete version…": `DELETE /projects/:id/revisions/:version`. */
    suspend fun deleteVersion(projectId: String, version: Int) {
        val r = auth.api(HttpMethod.Delete, "/projects/$projectId/revisions/$version")
        if (!r.ok) throw ApiException(r.status, "Couldn't delete (${r.status})")
    }

    suspend fun websocket(url: String, block: suspend io.ktor.client.plugins.websocket.DefaultClientWebSocketSession.() -> Unit) =
        auth.webSocket(url + (if ('?' in url) "&" else "?") + "client=app-" + kotlin.random.Random.nextInt(100000, 999999), block)

    // ---- Saving a workspace as a revision (the site's manual save, `useLocalFileChanges`), used by the local agent ----

    /** Where a save lands: a draft revision's version and id. */
    class SaveTarget(val version: Int, val id: String)

    private val pushRule = mapOf("x-websim-push-rule" to "1")

    /** One file's bytes by its `bucket_key`. */
    suspend fun projectAsset(key: String): ByteArray = auth.getBytes("https://project-assets.websim.com/$key") ?: throw ApiException(0, "Couldn't read a project file")

    /** Every file of a revision with its bytes (`GET .../assets`, then `project-assets.websim.com/<bucket_key>`). */
    suspend fun revisionFileBytes(projectId: String, version: Int): Map<String, ByteArray> = kotlinx.coroutines.coroutineScope {
        revisionFileKeys(projectId, version).chunked(6).flatMap { batch ->
            batch.map { (path, key) -> async { path to (auth.getBytes("https://project-assets.websim.com/$key") ?: throw ApiException(0, "Couldn't read $path")) } }.map { it.await() }
        }.toMap()
    }

    /** The draft a save lands in: [baseVersion] itself while it is a draft, else a new draft built on it (`POST /projects/:id/revisions {parent_version}`). */
    suspend fun draftFor(projectId: String, baseVersion: Int): SaveTarget {
        revisions(projectId).firstOrNull { it.version == baseVersion && it.draft }?.let { return SaveTarget(it.version, it.id) }
        val r = auth.api(HttpMethod.Post, "/projects/$projectId/revisions", body = buildJsonObject { put("parent_version", baseVersion) }.toString(), extraHeaders = pushRule)
        if (!r.ok) throw ApiException(r.status, "Couldn't start a new revision (${r.status})")
        val rev = kotlinx.serialization.json.Json.parseToJsonElement(r.body).jsonObj["project_revision"]?.jsonObj ?: throw ApiException(0, "Unexpected answer")
        return SaveTarget((rev["version"] as kotlinx.serialization.json.JsonPrimitive).content.toInt(), (rev["id"] as kotlinx.serialization.json.JsonPrimitive).content)
    }

    /** `POST /sites`: records the edit on the draft (what the site calls before a manual save uploads its files); [text] is what History shows for it. */
    suspend fun recordManualEdit(projectId: String, target: SaveTarget, indexHtml: String, text: String) {
        val body = buildJsonObject {
            put("content", indexHtml); put("project_id", projectId); put("project_version", target.version); put("project_revision_id", target.id)
            put("prompt_data_override", buildJsonObject { put("type", "manual-edit"); put("text", text); put("data", kotlinx.serialization.json.JsonNull) })
        }.toString()
        val r = auth.api(HttpMethod.Post, "/sites", body = body)
        if (!r.ok) throw ApiException(r.status, "Couldn't record the change (${r.status})")
    }

    /** Uploads files into a draft; [replacing] are the paths that already exist in it. */
    suspend fun saveFiles(projectId: String, version: Int, files: List<Triple<String, String, ByteArray>>, replacing: Set<String>) {
        for (batch in files.chunked(20)) {
            val r = auth.uploadAssets("/projects/$projectId/revisions/$version/assets", batch, replacing)
            if (!r.ok) throw ApiException(r.status, "Couldn't upload files (${r.status})")
        }
    }

    /** `POST .../edit-assets {operation:{type:"delete", path}}`. */
    suspend fun deleteAsset(projectId: String, version: Int, path: String) {
        val r = auth.api(HttpMethod.Post, "/projects/$projectId/revisions/$version/edit-assets", body = buildJsonObject { put("operation", buildJsonObject { put("type", "delete"); put("path", path) }) }.toString())
        if (!r.ok) throw ApiException(r.status, "Couldn't remove $path (${r.status})")
    }

    /**
     * Saves a draft as a version (`PATCH .../revisions/:v {draft:false}`). When the project moved on meanwhile (`project_moved`) the
     * site catches the draft up with the newer version first; this does the same, and stops with an error when both changed a file.
     * Returns the version that landed and whether it was caught up (so the caller's files may be out of date).
     */
    suspend fun landDraft(projectId: String, version: Int, attempt: Int = 1): Pair<Int, Boolean> {
        val r = auth.api(HttpMethod.Patch, "/projects/$projectId/revisions/$version", body = buildJsonObject { put("draft", false) }.toString(), extraHeaders = pushRule)
        if (r.ok) return version to (attempt > 1)
        val moved = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(r.body).jsonObj["error"]?.jsonObj?.get("code")?.let { (it as kotlinx.serialization.json.JsonPrimitive).content } == "project_moved" }.getOrDefault(false)
        if (!moved || attempt > 3) throw ApiException(r.status, "Couldn't save the revision (${r.status})")
        val c = auth.api(HttpMethod.Post, "/projects/$projectId/revisions/$version/catch-up", body = "{}", extraHeaders = pushRule)
        if (!c.ok) throw ApiException(c.status, "Couldn't catch the revision up (${c.status})")
        val o = kotlinx.serialization.json.Json.parseToJsonElement(c.body).jsonObj
        val overlaps = (o["overlaps"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { (it as? kotlinx.serialization.json.JsonObject)?.get("path")?.let { p -> (p as? kotlinx.serialization.json.JsonPrimitive)?.content } } ?: emptyList()
        val next = (o["version"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull() ?: version
        if (overlaps.isNotEmpty()) throw ApiException(409, "Not saved: someone else also changed ${overlaps.take(3).joinToString(", ")}${if (overlaps.size > 3) " and ${overlaps.size - 3} more" else ""}. Your changes are in draft v$next.")
        return landDraft(projectId, next, attempt + 1)
    }

    /** Whether new versions of the project go live by themselves (`project.auto_set_current`). */
    suspend fun autoSetsCurrent(projectId: String): Boolean {
        val r = auth.api(HttpMethod.Get, "/projects/$projectId")
        if (!r.ok) return false
        return runCatching { (kotlinx.serialization.json.Json.parseToJsonElement(r.body).jsonObj["project"]?.jsonObj?.get("auto_set_current") as? kotlinx.serialization.json.JsonPrimitive)?.content == "true" }.getOrDefault(false)
    }

    /** `PATCH /projects/:id {current_version}`. */
    suspend fun setCurrentVersion(projectId: String, version: Int) {
        val r = auth.api(HttpMethod.Patch, "/projects/$projectId", body = buildJsonObject { put("current_version", version) }.toString())
        if (!r.ok) throw ApiException(r.status, "Couldn't make v$version live (${r.status})")
    }

    /** Asks for a screenshot of a revision (`POST .../screenshots {generate, set_revision_current}`); failure doesn't matter to the save. */
    suspend fun requestScreenshot(projectId: String, version: Int) {
        runCatching { auth.postFields("/projects/$projectId/revisions/$version/screenshots", mapOf("generate" to "true", "set_revision_current" to "true")) }
    }

    /** `GET /user/subscription` — the plan behind the profile menu's "Upgrade/Manage Plan (name)". */
    /** `GET /user/usage` — read by the site for the plan shown in Settings and the menu. */
    suspend fun usage(): UsageResponse = get("/user/usage")

    /** `GET /worlds/access` (the site's own check): 2xx = access, 401/403/404 = none, anything else = unknown (null). */
    suspend fun worldsAccess(): Boolean? {
        val r = auth.api(HttpMethod.Get, "/worlds/access")
        return when { r.ok -> true; r.status == 401 || r.status == 403 || r.status == 404 -> false; else -> null }
    }

    /** The signed-in user's role (`member`, `curator`, `admin`) in each world they belong to (`GET /worlds/list`, `worlds[].my_role`). */
    suspend fun worldRoles(): List<String> {
        val r = auth.api(HttpMethod.Get, "/worlds/list")
        if (!r.ok) return emptyList()
        val worlds = runCatching { json.parseToJsonElement(r.body).jsonObj["worlds"] as? kotlinx.serialization.json.JsonArray }.getOrNull() ?: return emptyList()
        return worlds.mapNotNull { (it as? kotlinx.serialization.json.JsonObject)?.get("my_role")?.let { v -> (v as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { p -> p.isString }?.content } }
    }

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
