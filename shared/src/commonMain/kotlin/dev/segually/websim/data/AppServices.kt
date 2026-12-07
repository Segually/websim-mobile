package dev.segually.websim.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The pieces the screens share: API access, the image cache and the notification count. */
class AppServices(val api: WebsimApi, val images: ImageLoader) {
    var unread by mutableIntStateOf(0)
        private set

    var toast by mutableStateOf<String?>(null)
        private set

    val projectCache = androidx.compose.runtime.mutableStateMapOf<String, ProjectEntry?>()
    val userCache = androidx.compose.runtime.mutableStateMapOf<String, ApiUser?>()
    private val asked = mutableSetOf<String>()

    suspend fun ensureProject(id: String, force: Boolean = false) {
        if (!asked.add("p$id") && !force) return
        projectCache[id] = runCatching { api.project(id) }.getOrNull()
    }

    suspend fun ensureUser(name: String) {
        if (!asked.add("u$name")) return
        userCache[name] = runCatching { api.user(name) }.getOrNull()
    }

    /** Plan name as the site shows it (`product_code`, "free" without a subscription) and when it cancels, if it does. */
    var plan by mutableStateOf<String?>(null)
        private set
    var planCancels by mutableStateOf<String?>(null)
        private set

    suspend fun loadPlan() {
        runCatching { api.usage() }.onSuccess { plan = it.plan ?: "free" }
        runCatching { api.subscription() }.onSuccess { sub ->
            if (plan == null) plan = sub?.productCode ?: "free"
            planCancels = if (sub?.cancelAtPeriodEnd == true) sub.currentPeriodEnd?.let { dev.segually.websim.data.usDate(it) } else null
        }
    }

    /** Opens a project by id (notifications, links); toasts when it can't be loaded. */
    suspend fun openProjectById(id: String) {
        ensureProject(id)
        val e = projectCache[id]
        if (e?.project != null) openProject = e else showToast("This project is unavailable")
    }

    /** The signed-in user's username (set from the account), to tell own projects (Edit) from others (Remix). */
    var me by mutableStateOf<String?>(null)

    /** The builder (project editor) open over everything, if any; set by [startBuilder]. */
    var builder by mutableStateOf<BuilderInfo?>(null)
    var builderStarting by mutableStateOf(false)
        private set

    /** Create a project (no id), edit one (`projectId`) or remix it (`remix`), then open the builder on the result. */
    suspend fun startBuilder(projectId: String? = null, version: Int? = null, remix: Boolean = false) {
        if (builderStarting) return
        builderStarting = true
        runCatching { api.builderSession(projectId, version, remix) }
            .onSuccess { builder = it; openProject = null; openProfile = null }
            .onFailure { showToast(if (remix) "Couldn't remix this project" else "Couldn't start the builder") }
        builderStarting = false
    }

    /** After sign-in: fetch what the sidebar panels and the credits page will show, and their images, before they are opened. */
    suspend fun warmUp() {
        runCatching { api.myProjects(null, "", "all") }.onSuccess { images.prefetchProjects(it.items) }
        runCatching { api.likes(null) }.onSuccess { images.prefetchProjects(it.items) }
        runCatching { api.publicHot(false, 0) }.onSuccess { images.prefetchProjects(it.items) }
    }

    /** The site's logo link ("Go to Home", href "/"): leaves whatever page is open and shows the home feed. */
    fun goHome() {
        openProject = null; openProfile = null; openPage = null; builder = null
    }

    /** The project page currently open over the home screens, if any. */
    var openProject by mutableStateOf<ProjectEntry?>(null)
    /** The project page's pinned sidebar tab (rail buttons); null = sidebar hidden. */
    var projectTab by mutableStateOf<String?>("comments")
    val visitedTabs = androidx.compose.runtime.mutableStateListOf<String>()

    /** Comments deleted this session; every list hides them. */
    val deletedComments = androidx.compose.runtime.mutableStateListOf<String>()

    /** The signed-in user's name and avatar (for Settings). */
    var userName by mutableStateOf<String?>(null)
    var userAvatarBitmap by mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)

    /** Full-screen site page open over everything: "creator" or "plan". */
    var openPage by mutableStateOf<String?>(null)

    /** Username of the profile page open over everything, if any. */
    var openProfile by mutableStateOf<String?>(null)

    /** Opens a profile (usernames, avatars, @mentions); closes the project page so the profile is what shows. */
    fun openProfileOf(username: String?) {
        if (username.isNullOrBlank()) return
        openProject = null
        openProfile = username
    }

    /** The signed-in user's id (null when signed out); used to know which reactions are mine. */
    var userId by mutableStateOf<String?>(null)

    fun showToast(message: String) { toast = message }
    fun dismissToast(message: String) { if (toast == message) toast = null }

    var emoji by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    var emojiCells by mutableStateOf<Map<String, Pair<Int, Int>>>(emptyMap())
        private set

    var recentEmojis by mutableStateOf<List<String>>(emptyList())

    var emojiCategories by mutableStateOf<List<Pair<String, List<String>>>>(emptyList())
        private set

    suspend fun loadEmoji() {
        if (emoji.isEmpty()) runCatching { api.emojiData() }.onSuccess { emoji = it.glyphs; emojiCells = it.cells; emojiCategories = it.categories }
    }

    /** Sum of `reward_amount` over `GET /user/rewards`; the site shows the red dot on Credits only above 10. */
    var claimable by mutableLongStateOf(0L)
        private set
    val hasClaimable: Boolean get() = claimable > 10

    suspend fun refreshRewards() {
        runCatching { api.rewards() }.onSuccess { list -> claimable = list.sumOf { it.rewardAmount } }
    }

    /** Applies the account socket's pushes (what the site's own handler does with them). */
    suspend fun onLive(e: LiveEvent) {
        when (e) {
            is LiveEvent.Notification -> unread = e.unread
            is LiveEvent.CreditsGranted -> refreshRewards()
            is LiveEvent.Balance -> {}
        }
    }

    suspend fun refreshUnread() {
        runCatching { api.notifications().meta.unreadCount }.onSuccess { unread = it }
    }

    /** The site shows nothing at 0 and "99+" past 99. */
    val unreadLabel: String? get() = if (unread <= 0) null else if (unread > 99) "99+" else unread.toString()
}
