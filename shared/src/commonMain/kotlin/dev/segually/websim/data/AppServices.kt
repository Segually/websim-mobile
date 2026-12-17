package dev.segually.websim.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/** The pieces the screens share: API access, the image cache and the notification count. */
class AppServices(val api: WebsimApi, val images: ImageLoader) {
    var unread by mutableIntStateOf(0)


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

    /** Whether the signed-in account is site staff (`is_admin`); the Developer page reports it. */
    var isAdmin by mutableStateOf(false)

    /** The signed-in user's username (set from the account), to tell own projects (Edit) from others (Remix). */
    var me by mutableStateOf<String?>(null)

    /** The builder (project editor) open over everything, if any; set by [startBuilder]. */
    var builder by mutableStateOf<BuilderInfo?>(null)
    var builderStarting by mutableStateOf(false)
        private set
    /** A prompt typed while the builder session is still being created; the chat sends it as soon as it is connected. */
    var queuedPrompt by mutableStateOf("")

    /**
     * Where the builder connects for a project: the local agent (developer setting, desktop only) when it is on and the project
     * already exists, otherwise websim's own session.
     */
    suspend fun builderSession(projectId: String?, version: Int?, remix: Boolean = false): BuilderInfo {
        if (DevSettings.remoteAgent && DevSettings.remoteAgentUrl.isNotBlank() && projectId != null && !remix) return RemoteAgentBackend.open(DevSettings.remoteAgentUrl, DevSettings.remoteAgentToken, projectId, version ?: 1)
        val local = api.platform.localAgent
        if (local != null && DevSettings.localAgent && projectId != null && !remix) return local.open(api, projectId, version ?: 1)
        return api.builderSession(projectId, version, remix)
    }

    /** Create a project (no id), edit one (`projectId`) or remix it (`remix`), then open the builder on the result. */
    suspend fun startBuilder(projectId: String? = null, version: Int? = null, remix: Boolean = false) {
        if (builderStarting) return
        builderStarting = true
        kotlinx.coroutines.coroutineScope {
            if (projectId != null) launch { prefetchRevisions(projectId) }
            runCatching { builderSession(projectId, version, remix) }
                .onSuccess { if (builder?.wsUrl != it.wsUrl) closeBuilder(); builder = it; openProject = null; openProfile = null }
                .onFailure { queuedPrompt = ""; showToast(if (remix) "Couldn't remix this project" else "Couldn't start the builder") }
        }
        builderStarting = false
    }

    /**
     * Last answers of the endpoints behind panels and pages (stale-while-revalidate): a screen starts from [peek]
     * and then refreshes through [fetchCached], so opening it never starts from an empty "Loading…".
     */
    private val cache = HashMap<String, Any>()
    @Suppress("UNCHECKED_CAST") fun <T> peek(key: String): T? = cache[key] as? T
    suspend fun <T : Any> fetchCached(key: String, load: suspend () -> T): T? = runCatching { load() }.getOrNull()?.also { cache[key] = it }
    fun drop(key: String) { cache.remove(key) }
    fun putCache(key: String, value: Any) { cache[key] = value }

    /** Version history of a project, fetched ahead of the editor opening. */
    suspend fun prefetchRevisions(projectId: String) { fetchCached("revisions:$projectId") { api.revisions(projectId) } }

    /** Permissions, backend presence, analytics and history of a project, fetched as its page opens (they feed the tools menu, Analytics and the editor). */
    suspend fun prefetchProjectTools(projectId: String, version: Int?, mine: Boolean) = kotlinx.coroutines.coroutineScope {
        val perms = runCatching { api.permissions(projectId) }.getOrNull()?.also { cache["perms:$projectId"] = it }
        if (perms?.get("can_edit") ?: mine) {
            if (version != null) launch { runCatching { api.hasBackend(projectId, version) }.onSuccess { cache["hasBackend:$projectId:$version"] = it } }
            launch { fetchCached("analytics:$projectId") { api.projectAnalytics(projectId) } }
            launch { prefetchRevisions(projectId) }
        }
    }

    /** After sign-in: fetch, in parallel, everything the sidebar panels and pages will ask for, and their images, before they are opened. */
    suspend fun warmUp() = kotlinx.coroutines.coroutineScope {
        val jobs = listOf(
            async { runCatching { api.myProjects(null, "", "all") }.onSuccess { images.prefetchProjects(it.items) } },
            async { runCatching { api.likes(null) }.onSuccess { images.prefetchProjects(it.items) } },
            async { runCatching { api.publicHot(false, 0) }.onSuccess { images.prefetchProjects(it.items) } },
            async { loadPinned() },
            async { fetchCached("balances") { api.balances() } },
            async { fetchCached("rewards") { api.rewards() } },
            async {
                // The panel's rows show the project and the people involved: have both (and their pictures) ready.
                fetchCached("notifications") { api.notifications(null) }?.data?.map { it.notification }?.let { ns ->
                    kotlinx.coroutines.coroutineScope {
                        ns.mapNotNull { it.projectId }.distinct().forEach { id -> launch { ensureProject(id); projectCache[id]?.let { images.prefetchProjects(listOf(it)) } } }
                        ns.flatMap { it.usernames.orEmpty() }.distinct().forEach { u -> launch { ensureUser(u); userCache[u]?.avatarUrl?.let { images.prefetch(images.avatarUrl(it)) } } }
                    }
                }
            },
            async { fetchCached("planData") { api.planData() } },
            async { fetchCached("identities") { api.identities() } },
            async { fetchCached("integrations") { api.integrationStatus() } },
            async { fetchCached("userSettings") { api.userSettings() } },
            async { fetchCached("connectedApps") { api.connectedApps() } },
            async { fetchCached("subscriptions") { api.projectSubscriptions() } },
            async { fetchCached("earnings:all_time") { api.creatorEarnings("all_time") } },
            async { loadEmoji() },
            async { loadPlan() },
        )
        jobs.forEach { it.await() }
    }

    /** The site's logo link ("Go to Home", href "/"): leaves whatever page is open and shows the home feed. */
    fun goHome() {
        openProject = null; openProfile = null; openPage = null; closeBuilder()
    }

    /** The project page currently open over the home screens, if any. */
    var openProject by mutableStateOf<ProjectEntry?>(null)
    /** While the Build panel is open on the project page, the project's frame shows this live sandbox preview instead of a saved revision. */
    var buildPreview by mutableStateOf<LivePreview?>(null)
    /** The project page's pinned sidebar tab (rail buttons); null = sidebar hidden. */
    var projectTab by mutableStateOf<String?>("comments")
    /** Bumped when the running project reports a comment change, so the open page re-reads its comments. */
    var commentsTick by mutableStateOf(0)
    val visitedTabs = androidx.compose.runtime.mutableStateListOf<String>()

    /** The sidebar's pinned projects (`GET /pinned`), ordered by rank; optimistic like the site's mutations. */
    var pinned by mutableStateOf<List<ApiPin>>(emptyList())
        private set

    suspend fun loadPinned() { runCatching { api.pinned() }.onSuccess { pinned = it.sortedBy { p -> p.rank }; images.prefetchProjects(it.map { p -> p.entry }) } }

    fun pinFor(projectId: String?): ApiPin? = projectId?.let { id -> pinned.firstOrNull { it.project.id == id } }

    /** "Pin": new pins go before the first one (the site's `genPrev` of the first rank). */
    fun pinProject(entry: ProjectEntry) {
        val p = entry.project ?: return
        if (pinFor(p.id) != null) return
        val rank = LexoRank.between(null, pinned.firstOrNull()?.rank)
        val temp = ApiPin("pending-${p.id}", rank, p, entry.revision)
        val before = pinned
        pinned = (pinned + temp).sortedBy { it.rank }
        appScope.launch {
            runCatching { api.pin(p.id, rank) }
                .onSuccess { id -> pinned = pinned.map { if (it.id == temp.id) it.copy(id = id) else it } }
                .onFailure { pinned = before }
        }
    }

    fun unpin(pin: ApiPin) {
        val before = pinned
        pinned = pinned.filter { it.id != pin.id }
        appScope.launch { runCatching { api.unpin(pin.id) }.onFailure { pinned = before } }
    }

    /** Drag-reorder: [pin] goes to [index] of the list; its rank sits between the new neighbours. */
    fun movePin(pin: ApiPin, index: Int) {
        val others = pinned.filter { it.id != pin.id }
        val i = index.coerceIn(0, others.size)
        val rank = LexoRank.between(others.getOrNull(i - 1)?.rank, others.getOrNull(i)?.rank)
        val before = pinned
        pinned = (others + pin.copy(rank = rank)).sortedBy { it.rank }
        appScope.launch { runCatching { api.reorderPin(pin.id, rank) }.onFailure { pinned = before } }
    }

    var profileMenuOpen by mutableStateOf(false)
    var feedbackOpen by mutableStateOf(false)

    /** A scope that lives as long as the app UI (set by App), for work that mutates UI state and must outlive a page. */
    var uiScope: kotlinx.coroutines.CoroutineScope? = null

    private val builderChats = HashMap<String, BuilderChat>()

    /** The agent connection for a builder session: created once and kept connected until the builder is closed, whatever page is shown over it. */
    fun builderChat(info: BuilderInfo): BuilderChat = builderChats.getOrPut(info.wsUrl) {
        BuilderChat(api, uiScope ?: appScope, info).also { it.start() }
    }

    /** Leaves the builder for good: the agent connection is dropped. */
    fun closeBuilder() {
        builder = null
        builderChats.values.forEach { it.stop() }
        builderChats.clear()
    }

    /** Outlives any composable, for requests that must finish after their row leaves the screen. */
    val appScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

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

    /** The toast's optional action button (the site's sonner `action: {label, onClick}`) and check icon (`toast.success`). */
    var toastAction by mutableStateOf<Pair<String, () -> Unit>?>(null)
        private set
    var toastSuccess by mutableStateOf(false)
        private set
    fun showToast(message: String, success: Boolean = false, action: Pair<String, () -> Unit>? = null) { toastAction = action; toastSuccess = success; toast = message }
    fun dismissToast(message: String) { if (toast == message) { toast = null; toastAction = null; toastSuccess = false } }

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

/** The live preview of an open build session: the sandbox's [spec] (reloaded whenever its nonce changes) and the [session] that serves it. */
class LivePreview(val spec: dev.segually.websim.platform.PreviewSpec, val session: BuilderChat)
