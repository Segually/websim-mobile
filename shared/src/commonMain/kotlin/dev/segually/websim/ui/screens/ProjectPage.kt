package dev.segually.websim.ui.screens

import dev.segually.websim.ui.components.popIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.ChevronUp
import com.composables.icons.lucide.ChartNoAxesColumn
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.Bell
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.EllipsisVertical
import com.composables.icons.lucide.Ellipsis
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Heart
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Clock
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.MessageSquare
import com.composables.icons.lucide.Send
import com.composables.icons.lucide.TrendingUp
import com.composables.icons.lucide.X
import dev.segually.websim.data.ApiComment
import dev.segually.websim.data.ApiProject
import dev.segually.websim.data.tip
import dev.segually.websim.data.poll
import dev.segually.websim.data.barCount
import dev.segually.websim.data.ApiEmoji
import dev.segually.websim.data.ApiReaction
import dev.segually.websim.data.AppServices
import dev.segually.websim.data.ProjectEntry
import dev.segually.websim.data.parseInstant
import dev.segually.websim.data.rememberImage
import dev.segually.websim.data.thumbnailSource
import dev.segually.websim.data.timeAgo
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.components.UserAvatarImage
import dev.segually.websim.ui.components.Wordmark
import dev.segually.websim.ui.components.tapNoRipple
import kotlinx.coroutines.launch

/** Like state of one project: loaded from `GET /project/:id/like`, toggled with `POST`/`DELETE`, optimistic. */
private class LikeState(private val services: AppServices, private val entry: ProjectEntry, private val mobile: Boolean, base: Long) {
    var liked by mutableStateOf(false)
    var count by mutableStateOf(base)
    var loaded by mutableStateOf(false)

    suspend fun load() { runCatching { services.api.isLiked(entry.project!!.id) }.onSuccess { liked = it; loaded = true } }

    suspend fun toggle() {
        val next = !liked
        liked = next; count += if (next) 1 else -1
        runCatching { services.api.setLiked(entry.project!!.id, next, entry.site?.id, entry.revision?.version ?: entry.project.currentVersion, mobile) }.onFailure {
            liked = !next; count += if (next) -1 else 1
            services.showToast("Couldn't update like")
        }
    }
}

/** Comments of one project plus lazily loaded replies; reactions and posts are optimistic where the API allows. */
internal class CommentThread(private val services: AppServices, private val projectId: String, private val source: String = "project") {
    var items by mutableStateOf<List<ApiComment>?>(null)
    val replies = mutableStateMapOf<String, List<ApiComment>>()
    /** Comments whose replies are open (the site's `repliesExpanded`); [replies] is the fetched cache behind them. */
    val expanded = androidx.compose.runtime.mutableStateListOf<String>()
    private val bg = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
    var posting by mutableStateOf(false)
    /** The project creator's user id, for the "Creator" badge. */
    var creatorId: String? = null
    /** `best` or `created_at`; see [defaultSort]. */
    var sort by mutableStateOf("created_at")

    suspend fun changeSort(next: String) {
        if (next == sort) return
        sort = next; items = null; cursor = null; hasMore = false; replies.clear(); expanded.clear(); loading = false
        more()
    }

    private var cursor: String? = null
    var hasMore by mutableStateOf(false)
    var loading by mutableStateOf(false); private set

    suspend fun load() = more()

    /** A comment changed elsewhere (the project posted one, or the event stream reported it): re-read the first page in place. */
    suspend fun refresh() {
        if (loading || items == null) return
        val r = runCatching { services.api.comments(projectId, null, sort) }.getOrNull() ?: return
        val old = items.orEmpty()
        // Pages already scrolled in stay after the fresh first page; with only a first page loaded the cursor restarts from it.
        val tail = if (old.size > r.items.size) old.filter { o -> r.items.none { it.id == o.id } } else emptyList()
        items = r.items + tail
        if (tail.isEmpty()) { cursor = r.next; hasMore = r.next != null }
        r.items.forEach { c -> replies.remove(c.id) }
        prefetchReplies(r.items)
    }

    suspend fun more() {
        if (loading || (items != null && !hasMore)) return
        loading = true
        val r = runCatching { services.api.comments(projectId, cursor, sort) }.getOrNull()
        if (r != null) { r.items.forEach { c -> services.images.prefetch(c.author?.avatarUrl?.let { services.images.avatarUrl(it) }) }; items = items.orEmpty() + r.items.filter { n -> items.orEmpty().none { it.id == n.id } }; cursor = r.next; hasMore = r.next != null }
        else if (items == null) items = emptyList()
        r?.let { prefetchReplies(it.items) }
        loading = false
    }

    /** Replies of every listed comment are fetched right away, in parallel, so opening them later shows them at once. */
    private fun prefetchReplies(list: List<ApiComment>) = list.filter { it.replyCount > 0 && replies[it.id] == null }.forEach { c ->
        bg.launch { runCatching { services.api.replies(projectId, c.id) }.onSuccess { if (replies[c.id] == null) replies[c.id] = it } }
    }

    suspend fun showReplies(id: String) {
        if (id in expanded) { expanded.remove(id); return }
        if (replies[id] == null) runCatching { services.api.replies(projectId, id) }.onSuccess { replies[id] = it }.onFailure { services.showToast("Couldn't load replies"); return }
        expanded.add(id)
    }

    var version: Int = 1
    var tipTarget: String = "the project creator"
    /** What the composer needs for uploads and tips; replies tip the comment's author. */
    fun extras(services: AppServices, replyTo: ApiComment? = null, poll: Boolean = replyTo == null, tip: Boolean = true): ComposerExtras? =
        if (source != "project") null else ComposerExtras(projectId, version, replyTo?.author?.username?.let { "@$it" } ?: tipTarget, poll, services, showTip = tip)

    suspend fun post(text: String, parentId: String? = null, credits: Int = 0, poll: dev.segually.websim.data.WebsimApi.PollDraft? = null): Boolean {
        if (services.userId == null) { services.showToast("Log in to comment"); return false }
        posting = true
        val ok = runCatching { services.api.postComment(projectId, text.trim(), parentId, parentId, "comments", credits.takeIf { it >= 10 }, poll) }.onSuccess { c ->
            if (parentId == null) items = listOf(c) + items.orEmpty()
            else { replies[parentId] = replies[parentId].orEmpty() + c; if (parentId !in expanded) expanded.add(parentId); items = items?.map { if (it.id == parentId) it.copy(replyCount = it.replyCount + 1) else it } }
        }.onFailure { services.showToast("Couldn't post comment") }.isSuccess
        posting = false
        return ok
    }

    /** The project creator pins or unpins a comment (`PATCH {pinned}`); the first page is re-read afterwards, as the site does. */
    suspend fun pin(comment: ApiComment, pinned: Boolean) {
        runCatching { services.api.pinComment(projectId, comment.id, pinned) }
            .onSuccess { services.showToast(if (pinned) "Comment pinned" else "Comment unpinned"); refresh() }
            .onFailure { services.showToast("Couldn't ${if (pinned) "pin" else "unpin"} comment") }
    }

    suspend fun toggle(comment: ApiComment, emoji: String) {
        val me = services.userId ?: run { services.showToast("Log in to react"); return }
        val had = comment.reactions.any { it.emoji.name == emoji && me in it.userIds }
        fun apply(c: ApiComment, add: Boolean): ApiComment {
            val existing = c.reactions.firstOrNull { it.emoji.name == emoji }
            val next = when {
                add && existing == null -> c.reactions + ApiReaction(ApiEmoji(emoji), listOf(me))
                add -> c.reactions.map { if (it === existing) it.copy(userIds = it.userIds + me) else it }
                else -> c.reactions.map { if (it === existing) it.copy(userIds = it.userIds - me) else it }.filter { it.userIds.isNotEmpty() }
            }
            return c.copy(reactions = next)
        }
        fun swap(add: Boolean) {
            items = items?.map { if (it.id == comment.id) apply(it, add) else it }
            replies.keys.toList().forEach { k -> replies[k] = replies[k].orEmpty().map { if (it.id == comment.id) apply(it, add) else it } }
        }
        swap(!had)
        runCatching { services.api.react(projectId, comment.id, emoji, !had) }.onFailure { swap(had); services.showToast("Couldn't react") }
    }
}

/** The site's `Mre`: newest unless the project has more than 50 comments and was not updated in the last hour. */
internal fun defaultSort(p: ApiProject): String {
    val updated = parseInstant(p.updatedAt)?.toEpochMilliseconds()
    val recent = updated != null && (kotlin.time.Clock.System.now().toEpochMilliseconds() - updated) / 3_600_000.0 <= 1
    val special = p.id == dev.segually.websim.data.FEED_PROJECT_ID || p.id == "pda104ifvdqu4tawqss9" || p.id == "9gd_z7ciobsfen4_qic3"
    return if (recent || special) "created_at" else if (p.stats.comments > 50) "best" else "created_at"
}

/** Dark-mode values measured on the site (computed styles, colorScheme dark). */
private fun tone(dark: Boolean): Color = if (dark) Color(0xFFF1F7FE).copy(alpha = 0.71f) else Color(0xFF000714).copy(alpha = 0.624f)
private fun replyLink(dark: Boolean): Color = if (dark) Color(0xFF9EB1FF) else Color(0xFF002BB7).copy(alpha = 0.773f)

private val Red500 = Color(0xFFEF4444)
private val Red400 = Color(0xFFF87171)

/** Full-screen project page (no playback yet: the thumbnail stands where the player goes). */
@Composable
fun ProjectPage(entry: ProjectEntry, services: AppServices, landscape: Boolean, topInset: Dp, bottomInset: Dp, onClose: () -> Unit) {
    val p = entry.project ?: return
    val scope = rememberCoroutineScope()
    val like = remember(p.id) { LikeState(services, entry, !landscape, p.stats.likes) }
    LaunchedEffect(p.id) { like.load() }
    LaunchedEffect(p.id) { services.prefetchProjectTools(p.id, entry.revision?.version ?: p.currentVersion, services.me != null && p.createdBy?.username == services.me) }
    val thread = remember(p.id) { CommentThread(services, p.id) }
    LaunchedEffect(p.id) { services.projectTab = "comments"; services.visitedTabs.clear(); thread.creatorId = p.createdBy?.id; thread.version = entry.revision?.version ?: p.currentVersion ?: 1; thread.tipTarget = p.createdBy?.username?.let { "@$it" } ?: "the project creator"; thread.sort = defaultSort(p); thread.load() }
    LaunchedEffect(p.id, services.commentsTick) { if (services.commentsTick > 0) thread.refresh() }
    val comments = thread.items
    if (landscape) DesktopProject(entry, services, like, thread, comments, topInset, onClose) { scope.launch { like.toggle() } }
    else MobileProject(entry, services, like, thread, comments, topInset, bottomInset, onClose) { scope.launch { like.toggle() } }
}

@Composable
internal fun PlayerThumb(entry: ProjectEntry, services: AppServices, modifier: Modifier, scale: ContentScale) {
    val image = rememberImage(services.images, entry.thumbnailSource?.let { services.images.thumbnailUrl(it) })
    // site: the preview backdrop is bg-gray-100 / dark:bg-neutral-900
    Box(modifier.background(if (WsTheme.colors.dark) Color(0xFF171717) else Color(0xFFF3F4F6))) {
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = scale, alignment = Alignment.Center)
    }
}

// ───────────────────────────── desktop ─────────────────────────────

@Composable
private fun DesktopProject(entry: ProjectEntry, services: AppServices, like: LikeState, thread: CommentThread, comments: List<ApiComment>?, topInset: Dp, onClose: () -> Unit, onLike: () -> Unit) {
    val c = WsTheme.colors
    val p = entry.project ?: return
    val line = if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB)
    val mine = services.me != null && p.createdBy?.username == services.me
    val inDock = LocalInDock.current
    if (inDock) {
        // The tabs of the right-hand column are panels of the dock: they live wherever the user put them.
        val kinds = listOf(PanelKind.Comments, PanelKind.History, PanelKind.Assets, PanelKind.Source, PanelKind.Analytics) + if (mine) listOf(PanelKind.Build, PanelKind.ProjectSettings) else emptyList()
        kinds.forEach { k -> RegisterPanel(k) { ProjectSidebarContent(k.tabKey(), entry, services, like, thread, onLike) } }
    }
    Row(Modifier.fillMaxSize().background(if (c.dark) Color(0xFF111111) else Color(0xFFF3F4F6)).padding(top = topInset)) {
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
            ProjectPlayer(entry, services, Modifier.fillMaxSize(), ContentScale.Fit, services.buildPreview?.takeIf { it.spec.projectId == p.id })
        }
        if (!inDock && services.projectTab != null) {
            Box(Modifier.width(1.dp).fillMaxHeight().background(line))
            Box(Modifier.width(399.dp).fillMaxHeight()) { ProjectSidebarContent(services.projectTab, entry, services, like, thread, onLike) }
        }
    }
}

/** The right-hand column of the desktop project page for one tab. */
@Composable
private fun ProjectSidebarContent(tab: String?, entry: ProjectEntry, services: AppServices, like: LikeState, thread: CommentThread, onLike: () -> Unit) {
    val c = WsTheme.colors
    val p = entry.project ?: return
    val sidebarBg = if (c.dark) Color(0xFF09090B) else Color(0xFFF4F4F5)
    val headerBg = if (c.dark) Color(0xFF1B1B1D) else Color(0xFFF4F4F5)
    val line = if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB)
    val comments = thread.items
    Column(Modifier.fillMaxSize().background(sidebarBg)) {
            val showHeader = tab == "comments" || tab == null || tab == "stats"
            if (showHeader) Column(Modifier.fillMaxWidth().background(headerBg).padding(start = 10.dp, end = 10.dp, top = 12.dp, bottom = 10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                    UserAvatarImage(services.images, p.createdBy?.avatarUrl, 40.dp, Modifier.tapNoRipple { services.openProfileOf(p.createdBy?.username) })
                    Column(Modifier.weight(1f)) {
                        BasicText(p.title?.takeIf { it.isNotBlank() } ?: "Untitled", maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(18f, 22.5f, 700, c.titleStrong))
                        Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            BasicText("@${p.createdBy?.username ?: ""}", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).tapNoRipple { services.openProfileOf(p.createdBy?.username) }, style = wsText(13f, 19.5f, 500, if (c.dark) Color(0xFFD1D5DB) else Color(0xFF374151)))
                            BasicText("·", style = wsText(13f, 19.5f, 400, Color(0xFF9CA3AF)))
                            parseInstant(p.createdAt)?.let { BasicText(shortAge(it), style = wsText(13f, 19.5f, 400, Color(0xFF6B7280))) }
                            BasicText("·", style = wsText(13f, 19.5f, 400, Color(0xFF9CA3AF)))
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                                LucideIcon(Lucide.Play, 11.dp, Color(0xFF6B7280), filled = true)
                                BasicText("${p.stats.views}", style = wsText(13f, 19.5f, 400, Color(0xFF6B7280)))
                            }
                        }
                    }
                    // Shown only while you're subscribed; tapping it mutes the project and removes it (read live on the site).
                    var subscribed by remember(p.id) { mutableStateOf(false) }
                    val muteScope = androidx.compose.runtime.rememberCoroutineScope()
                    LaunchedEffect(p.id) { subscribed = services.api.isSubscribed(p.id) }
                    if (subscribed) Box(
                        Modifier.padding(top = 1.dp).size(28.dp).clip(CircleShape).background(if (c.dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)).tapNoRipple {
                            subscribed = false; services.showToast("Muted — this project can no longer notify you", success = true, action = "Undo" to { subscribed = true; muteScope.launch { runCatching { services.api.setSubscribed(p.id, true) }.onFailure { subscribed = false; services.showToast("Could not turn notifications back on") } } }); muteScope.launch { runCatching { services.api.muteProject(p.id) }.onFailure { subscribed = true; services.showToast("Could not mute this project") } }
                        },
                        contentAlignment = Alignment.Center,
                    ) { LucideIcon(Lucide.Bell, 16.dp, c.text) }
                    Row(
                        Modifier.padding(top = 1.dp).height(28.dp).clip(CircleShape).background(if (c.dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)).tapNoRipple(onLike).padding(start = 6.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        LucideIcon(Lucide.Heart, 19.dp, if (like.liked) (if (c.dark) Red400 else Red500) else c.text, filled = like.liked)
                        BasicText("${like.count}", style = wsText(15f, 22.5f, 600, if (c.dark) Color.White else Color(0xFF111827)))
                    }
                }
                val d = p.description?.takeIf { it.isNotBlank() }
                if (d != null) BasicText(d, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp), style = wsText(15f, 24.375f, 400, if (c.dark) Color(0xFF9CA3AF) else Color(0xFF4B5563)))
            }
            if (showHeader) Box(Modifier.fillMaxWidth().height(1.dp).background(line))
            if (tab == "comments" || tab == null) {
                CommentsList(thread, comments, services, Modifier.weight(1f), sidePad = 8.dp)
                NextUp(p.id, p.createdBy?.id, services)
            } else ProjectSidebarTab(tab, entry, services, Modifier.weight(1f).fillMaxWidth())
    }
}

/** The "Next up:" panel pinned under the comments: header (37) + 108 of list, rows 104 tall (measured live). */
@Composable
private fun NextUp(projectId: String, ownerId: String?, services: AppServices) {
    val c = WsTheme.colors
    val items by androidx.compose.runtime.produceState<List<ProjectEntry>>(emptyList(), projectId) { value = runCatching { services.api.recommended(projectId, ownerId) }.getOrDefault(emptyList()) }
    val line = if (c.dark) Color(0xFF404040) else Color(0xFFE4E4E7)
    val gray = if (c.dark) Color(0xFFD1D5DB) else Color(0xFF374151)
    Column(Modifier.fillMaxWidth().background(if (c.dark) Color.Black else Color.White)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(line))
        Row(Modifier.fillMaxWidth().height(37.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText("Next up:", modifier = Modifier.weight(1f), style = wsText(14f, 20f, 500, c.text))
            LucideIcon(Lucide.ChevronUp, 16.dp, Color(0xFF6B7280))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(if (c.dark) Color(0xFF404040) else Color(0xFFE9E9EB)))
        LazyColumn(Modifier.fillMaxWidth().height(107.dp)) {
            items(items, key = { it.project!!.id }) { e ->
                val rp = e.project ?: return@items
                Row(Modifier.fillMaxWidth().height(104.dp).tapNoRipple { services.openProject = e }.padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val img = rememberImage(services.images, e.thumbnailSource?.let { services.images.thumbnailUrl(it) })
                    Box(Modifier.size(160.dp, 96.dp).clip(RoundedCornerShape(2.8.dp)).background(if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB))) {
                        if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
                    }
                    Column(Modifier.weight(1f)) {
                        BasicText(rp.title?.takeIf { it.isNotBlank() } ?: "Untitled", maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(13.92f, 19.5f, 600, c.text))
                        Spacer(Modifier.height(3.dp))
                        Row(Modifier.height(24.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            UserAvatarImage(services.images, rp.createdBy?.avatarUrl, 24.dp)
                            BasicText(rp.createdBy?.username ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(14f, 20f, 400, c.text))
                        }
                        Spacer(Modifier.height(5.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                                BasicText("${rp.stats.likes}", style = wsText(14f, 20f, 400, gray))
                                LucideIcon(Lucide.Heart, 14.dp, gray)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                                BasicText("${rp.stats.views}", style = wsText(14f, 20f, 400, gray))
                                LucideIcon(Lucide.ChartNoAxesColumn, 14.dp, gray)
                            }
                            BasicText("•", style = wsText(14f, 20f, 400, gray))
                            parseInstant(rp.createdAt)?.let { BasicText(shortAge(it), style = wsText(14f, 20f, 400, gray)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CommentsList(thread: CommentThread, comments: List<ApiComment>?, services: AppServices, modifier: Modifier, sidePad: Dp) {
    val c = WsTheme.colors
    val line = if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB)
    LazyColumn(modifier.fillMaxWidth()) {
        item {
            Column(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 8.dp)) {
                Box(Modifier.padding(horizontal = 8.dp)) { CommentComposer("Add a comment...", line, thread.posting, { thread.post(it, null) }, extras = thread.extras(services), submitFull = { t, credits, poll -> thread.post(t, null, credits, poll) }) }
                val sortScope = rememberCoroutineScope()
                val best = thread.sort == "best"
                val sortInk = if (c.dark) Color(0xFFD1D5DB) else Color(0xFF4B5563)
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(28.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.height(28.dp).clip(RoundedCornerShape(8.dp)).tapNoRipple { sortScope.launch { thread.changeSort(if (best) "created_at" else "best") } }.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        LucideIcon(if (best) Lucide.TrendingUp else Lucide.Clock, 14.dp, sortInk)
                        BasicText(if (best) "Best" else "Recent", style = wsText(13f, 19.5f, 500, sortInk))
                    }
                }
            }
        }
        if (comments == null) item { Column { repeat(4) { dev.segually.websim.ui.components.CommentSkeleton() } } }
        else {
            items(comments, key = { it.id }) { CommentRow(it, thread, services, sidePad) }
            if (thread.hasMore) item(key = "more") {
                androidx.compose.runtime.LaunchedEffect(comments.size) { thread.more() }
                // site: the "Show more comments" button reads "Loading…" while the next page is fetched
                if (thread.loading) BasicText("Loading…", modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = wsText(14f, 20f, 400, c.muted))
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
internal fun CommentRow(comment: ApiComment, thread: CommentThread, services: AppServices, sidePad: Dp, nested: Boolean = false) {
    val scope = rememberCoroutineScope()
    var replying by remember { mutableStateOf(false) }
    val c = WsTheme.colors
    if (comment.id in services.deletedComments) return
    // The site posts every reply under the top-level comment (`onReply:(c,t)=>U(c,$.id,t)`), prefilling `@name ` when answering a reply.
    val rootId = comment.parentCommentId ?: comment.id
    val tip = comment.tip
    val anyPoll = comment.poll
    val pollCard = anyPoll?.takeIf { it.v2 }
    Row(Modifier.fillMaxWidth().padding(horizontal = sidePad, vertical = if (tip != null) 0.dp else 4.dp).tipped(tip != null), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        UserAvatarImage(services.images, comment.author?.avatarUrl, 32.dp, Modifier.tapNoRipple { services.openProfileOf(comment.author?.username) })
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth().height(24.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText("@${comment.author?.username ?: "unknown"}", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.tapNoRipple { services.openProfileOf(comment.author?.username) }, style = wsText(13f, 19.5f, 600, if (c.dark) Color(0xFFD4D4D4) else Color(0xFF404040)))
                AuthorBadge(comment, thread.creatorId)
                if (comment.pinned) PinnedMark(comment)
                SourceBadges(comment)
                tip?.let { TipChip(it.creditsSpent) }
                parseInstant(comment.createdAt)?.let { BasicText(timeAgo(it), maxLines = 1, style = wsText(11f, 16.5f, 400, Color(0xFF9CA3AF))) }
                Spacer(Modifier.weight(1f))
                CommentMenu(comment, services, creatorId = thread.creatorId, onPin = { pin -> scope.launch { thread.pin(comment, pin) } })
            }
            if (!(anyPoll != null && comment.rawContent?.trim() == anyPoll.question.trim())) PostBody(comment, services)
            if (pollCard != null) PollCardView(pollCard, comment, services)
            else if (anyPoll != null) LegacyPollCard(anyPoll, comment, services) { e -> scope.launch { thread.toggle(comment, e) } }
            Reactions(comment, services, { e -> scope.launch { thread.toggle(comment, e) } }) {
                if (services.userId != null && comment.author != null) Box(Modifier.height(24.dp).tapNoRipple { replying = !replying; if (replying && !nested && comment.replyCount > 0 && comment.id !in thread.expanded) scope.launch { thread.showReplies(comment.id) } }.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) { BasicText("Reply", style = wsText(12f, 16f, 500, tone(WsTheme.colors.dark))) }
                if (!nested && comment.replyCount > 0) Row(Modifier.height(24.dp).tapNoRipple { scope.launch { thread.showReplies(comment.id) } }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val open = comment.id in thread.expanded
                    LucideIcon(if (open) Lucide.ChevronUp else Lucide.ChevronDown, 16.dp, replyLink(WsTheme.colors.dark))
                    // The site's labels: "Collapse replies" / "Show all N replies" (N > 2) / "N reply|replies".
                    BasicText(if (open) "Collapse replies" else if (comment.replyCount > 2) "Show all ${comment.replyCount} replies" else "${comment.replyCount} ${if (comment.replyCount == 1) "reply" else "replies"}", style = wsText(12f, 16f, 400, replyLink(WsTheme.colors.dark)))
                }
            }
            if (replying) CommentComposer("Add a reply...", if (WsTheme.colors.dark) Color(0xFF404040) else Color(0xFFE5E7EB), thread.posting, { thread.post(it, rootId) }, label = "Reply", extras = thread.extras(services, comment, poll = false, tip = !nested), submitFull = { t, credits, _ -> thread.post(t, rootId, credits) }, initialText = if (comment.parentCommentId != null || nested) "@${comment.author?.username ?: ""} " else "", autoFocus = true) { replying = false }
            if (!nested && comment.id in thread.expanded) thread.replies[comment.id]?.forEach { r -> CommentRow(r, thread, services, 0.dp, nested = true) }
        }
    }
}

/** "3d" style age used in the desktop header. */
internal fun shortAge(at: kotlinx.datetime.Instant): String {
    val s = (kotlin.time.Clock.System.now() - at).inWholeSeconds.coerceAtLeast(0)
    return when {
        s < 60 -> "${s}s"
        s < 3600 -> "${s / 60}m"
        s < 86400 -> "${s / 3600}h"
        s < 86400 * 7 -> "${s / 86400}d"
        s < 86400 * 30 -> "${s / 86400 / 7}w"
        s < 86400 * 365 -> "${s / 86400 / 30}mo"
        else -> "${s / 86400 / 365}y"
    }
}

// ───────────────────────────── mobile ─────────────────────────────

@Composable
private fun MobileProject(entry: ProjectEntry, services: AppServices, like: LikeState, thread: CommentThread, comments: List<ApiComment>?, topInset: Dp, bottomInset: Dp, onClose: () -> Unit, onLike: () -> Unit) {
    val c = WsTheme.colors
    val p = entry.project ?: return
    var drawer by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val ink = Color.White
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(top = topInset)) {
                ProjectPlayer(entry, services, Modifier.fillMaxSize().clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp)), ContentScale.Fit)
                Box(Modifier.align(Alignment.TopStart).padding(8.dp).size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).tapNoRipple(onClose), contentAlignment = Alignment.Center) {
                    LucideIcon(Lucide.ArrowLeft, 18.dp, ink)
                }
            }
            Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                ActionButton(onLike) {
                    LucideIcon(Lucide.Heart, 20.dp, if (like.liked) (if (c.dark) Red400 else Red500) else ink, filled = like.liked)
                    BasicText(barCount(like.count.toLong()), style = wsText(13f, 20f, 500, if (like.liked) (if (c.dark) Red400 else Red500) else ink.copy(alpha = 0.75f)))
                }
                ActionButton({ drawer = true }) {
                    LucideIcon(Lucide.MessageSquare, 20.dp, ink)
                    BasicText(barCount(p.stats.comments.toLong()), style = wsText(13f, 20f, 500, ink.copy(alpha = 0.75f)))
                }
                val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                ActionButton({ clipboard.setText(androidx.compose.ui.text.AnnotatedString("https://websim.com/p/${p.id}")); services.showToast("Link copied to clipboard") }) { LucideIcon(Lucide.Send, 20.dp, ink) }
                Spacer(Modifier.weight(1f))
                val mine = services.me != null && p.createdBy?.username == services.me
                val version = entry.revision?.version ?: 1
                Row(
                    Modifier.height(32.dp).clip(CircleShape).border(1.dp, ink.copy(alpha = 0.3f), CircleShape).tapNoRipple { scope.launch { services.startBuilder(p.id, version, remix = !mine) } }.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    LucideIcon(if (mine) Lucide.Pencil else Lucide.Copy, 16.dp, ink.copy(alpha = 0.75f))
                    BasicText(if (mine) "Edit" else "Remix", style = wsText(14f, 20f, 500, ink.copy(alpha = 0.75f)))
                }
            }
            Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                UserAvatarImage(services.images, p.createdBy?.avatarUrl, 32.dp, Modifier.tapNoRipple { services.openProfileOf(p.createdBy?.username) })
                BasicText(p.title?.takeIf { it.isNotBlank() } ?: "Untitled", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false), style = wsText(14f, 20f, 600, ink))
                LucideIcon(Lucide.ChevronUp, 16.dp, ink.copy(alpha = 0.75f))
                Box(Modifier.weight(1f, fill = false).widthIn(min = 72.dp), contentAlignment = Alignment.CenterEnd) { Wordmark(18f, 27f, 0.1f, c.headerWordmark) }
            }
            Spacer(Modifier.height(bottomInset))
        }
        if (drawer) {
            dev.segually.websim.platform.ProjectOverlay.Cover()
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).tapNoRipple { drawer = false })
            val shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.75f).clip(shape).background(if (c.dark) Color(0xFF171717) else Color(0xFFF4F4F5)).tapNoRipple {}) {
                Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText("${p.stats.comments} comments", modifier = Modifier.weight(1f), style = wsText(14f, 20f, 600, c.titleStrong))
                    Box(Modifier.size(32.dp).tapNoRipple { drawer = false }, contentAlignment = Alignment.Center) { LucideIcon(Lucide.X, 18.dp, c.text) }
                }
                CommentsList(thread, comments, services, Modifier.weight(1f), sidePad = 8.dp)
                Spacer(Modifier.height(bottomInset))
            }
        }
    }
}

@Composable
private fun ActionButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Row(Modifier.height(40.dp).widthIn(min = 40.dp).tapNoRipple(onClick).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) { content() }
}

/**
 * The site's "⋮" project menu (items read live with Playwright): the ones that need no player or download are here —
 * Copy URL, Open fullpage and Remix Project (Edit on your own project).
 */
@Composable
private fun DesktopProjectMenu(entry: ProjectEntry, services: AppServices, modifier: Modifier) {
    val c = WsTheme.colors
    val p = entry.project ?: return
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var open by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    val mine = services.me != null && services.me == p.createdBy?.username
    val url = "https://websim.com/p/${p.id}"
    Box(modifier) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).tapNoRipple { open = true }, contentAlignment = Alignment.Center) { LucideIcon(Lucide.EllipsisVertical, 18.dp, Color.White) }
        if (open) dev.segually.websim.ui.components.AnchoredPopup(dev.segually.websim.ui.components.MenuSide.End, { open = false }) {
            Column(Modifier.popIn().width(200.dp).clip(RoundedCornerShape(8.dp)).background(if (c.dark) Color(0xFF1B1B1D) else Color.White).border(1.dp, if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB), RoundedCornerShape(8.dp)).padding(vertical = 4.dp)) {
                @Composable fun Item(label: String, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().tapNoRipple { open = false; onClick() }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicText(label, style = wsText(14f, 20f, 400, c.text))
                }
                Item("Copy URL") { clipboard.setText(androidx.compose.ui.text.AnnotatedString(url)); services.showToast("Link copied to clipboard") }
                Item("Open fullpage") { services.api.openExternal(url) }
                Item(if (mine) "Edit Project" else "Remix Project") { scope.launch { services.startBuilder(p.id, p.currentVersion, remix = !mine) } }
                Item("Report project") { reporting = true }
            }
        }
    }
    if (reporting) { dev.segually.websim.platform.ProjectOverlay.Cover(); ReportProjectDialog(p, services) { reporting = false } }
}
