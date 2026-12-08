package dev.segually.websim.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.Serializable

/** Shapes of `https://websim.com/api/v1` responses (read from live responses and the site's JS). */
@Serializable
data class ApiUser(
    val id: String = "",
    val username: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("discord_username") val discordUsername: String? = null,
    @SerialName("is_admin") val isAdmin: Boolean = false,
)

@Serializable
data class ApiStats(val views: Long = 0, val likes: Long = 0, val comments: Long = 0)

@Serializable
data class ApiThumbnail(val url: String? = null, @SerialName("moderation_state") val moderationState: String? = null)

@Serializable
data class ApiProject(
    val id: String,
    val title: String? = null,
    val slug: String? = null,
    @SerialName("created_by") val createdBy: ApiUser? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    val stats: ApiStats = ApiStats(),
    val thumbnail: ApiThumbnail? = null,
    val posted: Boolean = false,
    @SerialName("last_posted_version") val lastPostedVersion: Int? = null,
    val description: String? = null,
    @SerialName("generated_description") val generatedDescription: String? = null,
    @SerialName("current_version") val currentVersion: Int? = null,
    val visibility: String? = null,
    @SerialName("comments_mode") val commentsMode: String? = null,
    @SerialName("allow_automatic_improvements") val allowAutomaticImprovements: Boolean = true,
)

/** One card in a feed: `GET /feed/trending` → `feed.data[]`; likes and project lists wrap the same project. */
@Serializable
data class ApiRevision(
    val version: Int? = null,
    @SerialName("current_screenshot_url") val currentScreenshotUrl: String? = null,
)

@Serializable
data class ApiSite(val id: String = "")

/** `GET /pinned` → `pinned[]`: a project pinned to the sidebar, ordered by [rank] (a lexorank string). */
@Serializable
data class ApiPin(
    val id: String,
    val rank: String = "",
    val project: ApiProject,
    @SerialName("project_revision") val revision: ApiRevision? = null,
) { val entry get() = ProjectEntry(project = project, revision = revision) }

@Serializable data class PinnedResponse(val pinned: List<ApiPin> = emptyList())

@Serializable
data class ApiLike(@SerialName("created_at") val createdAt: String? = null)

@Serializable
data class ProjectEntry(
    val like: ApiLike? = null,
    val project: ApiProject? = null,
    @SerialName("project_revision") val revision: ApiRevision? = null,
    val site: ApiSite? = null,
    val cursor: String? = null,
    @SerialName("is_multiplayer") val isMultiplayer: Boolean = false,
)

@Serializable
data class PageMeta(
    @SerialName("has_next_page") val hasNextPage: Boolean = false,
    @SerialName("end_cursor") val endCursor: String? = null,
    val offset: Int = 0,
    val limit: Int = 0,
)

@Serializable data class EntryPage(val data: List<ProjectEntry> = emptyList(), val meta: PageMeta = PageMeta())
@Serializable data class TrendingResponse(val feed: EntryPage = EntryPage())
@Serializable data class LikesResponse(val likes: EntryPage = EntryPage())
@Serializable data class UserProjectsResponse(val projects: EntryPage = EntryPage())

/** Rich text segments used by notifications: text (optionally bold) and links containing text. */
@Serializable
data class Segment(
    val type: String = "text",
    val text: String? = null,
    val bold: Boolean = false,
    val url: String? = null,
    val username: String? = null,
    val id: String? = null,
    val title: String? = null,
    @SerialName("project_id") val projectId: String? = null,
    val content: kotlinx.serialization.json.JsonElement? = null,
    val children: List<Segment> = emptyList(),
)

@Serializable
data class ApiNotification(
    val id: String,
    @SerialName("created_at") val createdAt: String? = null,
    val read: Boolean = false,
    val archived: Boolean = false,
    @SerialName("project_id") val projectId: String? = null,
    val usernames: List<String>? = null,
    val title: List<Segment> = emptyList(),
    val body: List<Segment> = emptyList(),
)

@Serializable data class NotificationEntry(val notification: ApiNotification, val cursor: String? = null)
@Serializable data class NotificationMeta(@SerialName("unread_count") val unreadCount: Int = 0, @SerialName("has_next_page") val hasNextPage: Boolean = false, @SerialName("end_cursor") val endCursor: String? = null)
@Serializable data class NotificationPage(val data: List<NotificationEntry> = emptyList(), val meta: NotificationMeta = NotificationMeta())
@Serializable data class NotificationsResponse(val notifications: NotificationPage = NotificationPage())

/** What the site's feed tabs map to (`feed` query values from its bundles). */
enum class FeedTab(val label: String, val desktopFeed: String, val mobileFeed: String, val range: String = "all") {
    Hot("Hot", "hot_ranked", "hot_ranked_mobile"),
    Multiplayer("Multiplayer", "live", "live"),
    New("New", "new", "new"),
    Featured("Featured", "featured_desktop", "featured_mobile"),
    ForYou("For You", "recommended", "recommended"),
    Top("Top", "top", "top", "month"),
}

enum class FeedbackCategory(val wire: String) {
    Bug("Bug"), FeatureRequest("Feature request"), NeedHelp("I need help"), Other("Other feedback")
}

/** The site's thumbnail choice (`y8`): the project thumbnail unless moderation flagged it, else the revision screenshot. */
val ProjectEntry.thumbnailSource: String?
    get() = project?.thumbnail?.takeIf { !it.url.isNullOrEmpty() && it.moderationState != "bad" }?.url ?: revision?.currentScreenshotUrl

/** The site's compact counts: 1.1k, 15k. */
fun compactCount(n: Long): String = when {
    n >= 10_000 -> "${(n / 1000.0).let { kotlin.math.round(it).toLong() }}k"
    n >= 1_000 -> "${(kotlin.math.round(n / 100.0) / 10.0)}k"
    else -> n.toString()
}

/** The project bar's counts (uppercase suffix, two significant digits: 304, 1.9K, 13K, 1.2M). Only 1862 → "1.9K" was checked on the site. */
fun barCount(n: Long): String {
    fun f(v: Double, suffix: String) = (if (v < 10) (kotlin.math.round(v * 10) / 10.0).toString().removeSuffix(".0") else kotlin.math.round(v).toLong().toString()) + suffix
    return when {
        n >= 1_000_000 -> f(n / 1_000_000.0, "M")
        n >= 1_000 -> f(n / 1_000.0, "K")
        else -> n.toString()
    }
}

/** `GET /feed/posts` (the Feed tab): comments surfaced as posts, each tied to a project in `included_projects`. */
@Serializable data class ApiEmoji(val name: String = "")
@Serializable data class ApiReaction(val emoji: ApiEmoji = ApiEmoji(), @SerialName("user_ids") val userIds: List<String> = emptyList())
@Serializable data class ApiPresentation(val type: String? = null, @SerialName("video_url") val videoUrl: String? = null)

@Serializable
data class ApiComment(
    val id: String,
    @SerialName("project_id") val projectId: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    val author: ApiUser? = null,
    val content: kotlinx.serialization.json.JsonElement? = null,
    val reactions: List<ApiReaction> = emptyList(),
    @SerialName("reply_count") val replyCount: Int = 0,
    @SerialName("post_presentation") val presentation: ApiPresentation? = null,
    val deleted: Boolean = false,
    val source: String? = null,
    @SerialName("raw_content") val rawContent: String? = null,
    @SerialName("parent_comment_id") val parentCommentId: String? = null,
    val pinned: Boolean = false,
    @SerialName("pinned_by") val pinnedBy: ApiUser? = null,
    @SerialName("card_data") val cardData: kotlinx.serialization.json.JsonObject? = null,
)

private fun kotlinx.serialization.json.JsonObject.str(k: String) = (this[k] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
private fun kotlinx.serialization.json.JsonObject.int(k: String) = (this[k] as? kotlinx.serialization.json.JsonPrimitive)?.intOrNull

/** `card_data.type == "tip_comment"`: credits spent and what the recipient got (read from the live payload). */
class TipCard(val creditsSpent: Int, val tipAmount: Int?)
val ApiComment.tip: TipCard? get() = cardData?.takeIf { it.str("type") == "tip_comment" }?.let { TipCard(it.int("credits_spent") ?: 0, it.int("tip_amount")) }

/** `card_data.type == "poll"` with `version: 2` (votes live behind `/poll`); version 1 polls vote with reactions. */
class PollCard(val question: String, val options: List<String>, val emojis: List<String?>, val expiresAt: String?, val v2: Boolean)
val ApiComment.poll: PollCard? get() {
    val d = cardData?.takeIf { it.str("type") == "poll" } ?: return null
    val opts = (d["options"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { it as? kotlinx.serialization.json.JsonObject } ?: return null
    return PollCard(d.str("question") ?: "", opts.map { it.str("label") ?: "" }, opts.map { it.str("emoji") }, d.str("expires_at"), d.int("version") == 2)
}

/** `GET /projects/:id/comments/:cid/poll` → `{poll: {counts|null, total, my_vote|null, closed, as_of}}` (verified live). */
@Serializable data class PollState(
    val counts: List<Int>? = null,
    val total: Int = 0,
    @SerialName("my_vote") val myVote: Int? = null,
    val closed: Boolean = false,
    @SerialName("as_of") val asOf: String? = null,
)
@Serializable data class PollResponse(val poll: PollState)

@Serializable data class PostEntry(val comment: ApiComment)
@Serializable data class PostsResponse(
    val data: List<PostEntry> = emptyList(),
    @SerialName("included_projects") val includedProjects: List<ProjectEntry> = emptyList(),
    val meta: PageMeta = PageMeta(),
)

class PostsPage(val posts: List<ApiComment>, val projects: Map<String, ProjectEntry>, val hasNext: Boolean)

/** `GET /feed/merged` (signed-out hero carousel): `{type: "project", data: <entry>}` items. */
@Serializable data class MergedItem(val type: String = "", val data: ProjectEntry? = null)
@Serializable data class MergedResponse(val data: List<MergedItem> = emptyList())

/** `GET /projects/:id/comments` → `{comments: {data: [{comment}]}}`. */
@Serializable data class CommentsPage(val data: List<PostEntry> = emptyList(), val meta: NotificationMeta = NotificationMeta())
class CommentsChunk(val items: List<ApiComment>, val next: String?)
@Serializable data class UserResponse(val user: ApiUser = ApiUser())
@Serializable data class CommentsResponse(val comments: CommentsPage = CommentsPage())
@Serializable data class LikeResponse(val like: ApiLike? = null)

/** `GET /recommended-projects` → `{projects: [{project, ...}]}` (the "Next up" list). */
@Serializable data class RecommendedResponse(val projects: List<ProjectEntry> = emptyList())

/** `GET /user/subscription` → `{subscription: null | {product_code, cancel_at_period_end, current_period_end}}`. */
@Serializable data class ApiSubscription(
    @SerialName("product_code") val productCode: String? = null,
    @SerialName("cancel_at_period_end") val cancelAtPeriodEnd: Boolean = false,
    @SerialName("current_period_end") val currentPeriodEnd: Long? = null,
)
@Serializable data class SubscriptionResponse(val subscription: ApiSubscription? = null)

/** `GET /user/usage` (the site's `userUsage` query): the effective plan, including gifted/test subscriptions. */
@Serializable data class UsageResponse(
    val subscription: ApiSubscription? = null,
    @SerialName("gift_subscription") val giftSubscription: ApiSubscription? = null,
    @SerialName("test_subscription") val testSubscription: ApiSubscription? = null,
    val usage: UsagePlan? = null,
) {
    /** `usage.plan` is what the site schema names the plan; the subscription objects are the fallback. */
    val plan: String? get() = usage?.plan?.takeIf { it.isNotBlank() } ?: subscription?.productCode ?: giftSubscription?.productCode ?: testSubscription?.productCode
}
@Serializable data class UsagePlan(val plan: String = "", val hasPremiumModelAccess: Boolean? = null)

/** `GET /dashboard/creator-earnings` → `{data:{projects,summary}}`. */
@Serializable data class Earnings(
    val views: Long = 0, val onPlatformEarnings: Long = 0, val offPlatformEarnings: Long = 0, val tipEarnings: Long = 0, val totalEarnings: Long = 0,
)
@Serializable data class EarningsProject(
    val project: ApiProject? = null,
    @SerialName("project_revision") val revision: ApiRevision? = null,
    val earnings: Earnings = Earnings(),
)
@Serializable data class EarningsSummary(
    val totalOnPlatformEarnings: Long = 0, val totalOffPlatformEarnings: Long = 0, val totalTipEarnings: Long = 0, val overallTotalEarnings: Long = 0,
)
@Serializable data class EarningsData(val projects: List<EarningsProject> = emptyList(), val summary: EarningsSummary = EarningsSummary())
@Serializable data class EarningsResponse(val data: EarningsData = EarningsData())

/** `GET /user/subscription/plan-data` (prices; `monthlyAmount` is in cents). */
@Serializable data class PlanPrice(val name: String = "", val monthlyAmount: Long = 0, val productCode: String = "")
@Serializable data class PlanPrices(val month: List<PlanPrice> = emptyList())
@Serializable data class PlanData(val pricesByInterval: PlanPrices = PlanPrices())

/** `GET /user/balances` → `{balances:{credit, subscription_credit}}`. */
@Serializable data class Balances(val credit: Long = 0, @SerialName("subscription_credit") val subscriptionCredit: Long = 0)
@Serializable data class BalancesResponse(val balances: Balances = Balances())

/** One entry of `GET /user/rewards` (`daily_claim`, `tip`, `credit_purchase`, ...). */
@Serializable data class Reward(
    val type: String = "",
    @SerialName("reward_amount") val rewardAmount: Long = 0,
    @SerialName("current_streak") val currentStreak: Int = 0,
    @SerialName("can_claim") val canClaim: Boolean = false,
    @SerialName("next_claim_at") val nextClaimAt: String? = null,
    @SerialName("next_claim_amount") val nextClaimAmount: Long = 0,
)
@Serializable data class RewardsResponse(val rewards: List<Reward> = emptyList())

/** `GET /users/:user/stats`. */
@Serializable data class UserStats(
    @SerialName("total_likes") val totalLikes: Long = 0,
    @SerialName("total_views") val totalViews: Long = 0,
    @SerialName("following_count") val followingCount: Long = 0,
    @SerialName("follower_count") val followerCount: Long = 0,
)
@Serializable data class UserStatsResponse(val stats: UserStats = UserStats())

/** `GET /users/:id/following-users` → `{data:[{following_id}], meta}`. */
@Serializable data class FollowEdge(@SerialName("following_id") val followingId: String = "", @SerialName("follower_id") val followerId: String = "")
@Serializable data class FollowsResponse(val data: List<FollowEdge> = emptyList(), val included: List<ApiUser> = emptyList(), val meta: FollowsMeta = FollowsMeta())
@Serializable data class FollowsMeta(@SerialName("has_next") val hasNext: Boolean = false, @SerialName("end_cursor") val endCursor: String? = null)
@Serializable data class BlockEdge(@SerialName("blocked_id") val blockedId: String = "")
@Serializable data class BlocksResponse(val data: List<BlockEdge> = emptyList())
class UsersPage(val users: List<ApiUser>, val next: String?)

/** `GET|PATCH /user/settings` → `{settings}`; the email flags are null until the user picks (the site treats null as on). */
@Serializable data class UserSettings(
    @SerialName("prompt_sfx") val promptSfx: String? = null,
    @SerialName("sfx_asset_path") val sfxAssetPath: String? = null,
    @SerialName("usage_refresh_emails") val usageRefreshEmails: Boolean? = null,
    @SerialName("remix_emails") val remixEmails: Boolean? = null,
    @SerialName("reply_emails") val replyEmails: Boolean? = null,
)
@Serializable data class UserSettingsResponse(val settings: UserSettings = UserSettings())
@Serializable data class ConnectedApp(val name: String? = null, val id: String? = null)
@Serializable data class ConnectedAppsResponse(val apps: List<ConnectedApp> = emptyList())

/** `GET /assets2/user/liked-assets` → `{data:[...]}`; field names are the ones the site's card reads (`id` is the bucket key). */
@Serializable data class LikedAsset(
    val id: String = "",
    val filename: String? = null,
    @SerialName("content_type") val contentType: String = "",
    @SerialName("liked_at") val likedAt: String? = null,
)
@Serializable data class LikedAssetsResponse(val data: List<LikedAsset> = emptyList())
