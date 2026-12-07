package dev.segually.websim.ui.screens

import dev.segually.websim.ui.plainGlyphs
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.appendInlineContent
import com.composables.icons.lucide.ChartNoAxesColumn
import com.composables.icons.lucide.Download
import com.composables.icons.lucide.FolderHeart
import com.composables.icons.lucide.Heart
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.BellOff
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.Settings
import com.composables.icons.lucide.X
import dev.segually.websim.data.ApiNotification
import dev.segually.websim.data.AppServices
import dev.segually.websim.data.PagedFeed
import dev.segually.websim.data.ProjectEntry
import dev.segually.websim.data.Segment
import dev.segually.websim.data.ApiComment
import dev.segually.websim.data.compactCount
import dev.segually.websim.data.dayGroup
import dev.segually.websim.data.parseInstant
import dev.segually.websim.data.thumbnailSource
import dev.segually.websim.data.timeAgo
import dev.segually.websim.data.rememberImage
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.components.UserAvatarImage
import dev.segually.websim.ui.components.tapNoRipple
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class PanelKind { Notifications, Likes, Projects }

private val Blue600 = Color(0xFF2563EB)
private val Blue400 = Color(0xFF60A5FA)
private val Blue500 = Color(0xFF3B82F6)

/** The 400px column that opens left of the rail: 1px border, white / neutral-900 body. */
@Composable
fun PanelFrame(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val c = WsTheme.colors
    Row(modifier.width(400.dp).fillMaxHeight()) {
        Box(Modifier.width(1.dp).fillMaxHeight().background(if (c.dark) Color.White.copy(alpha = 0.2f) else Color(0xFFE5E7EB)))
        Box(Modifier.weight(1f).fillMaxHeight().background(c.page)) { content() }
    }
}

/** Colours the site's notification renderer uses (`gr` in its bundle): text 60%, user/project names bold underlined ink. */
private class NoteInk(val dim: Color, val ink: Color, val link: Color)

private fun List<Segment>.toAnnotated(ink: NoteInk, services: AppServices): AnnotatedString = buildAnnotatedString {
    fun add(seg: Segment) {
        when (seg.type) {
            "link" -> withStyle(SpanStyle(color = ink.link, textDecoration = TextDecoration.Underline, fontSize = 14.sp)) { seg.children.forEach { add(it) } }
            "user" -> seg.username?.let { name -> withLink(LinkAnnotation.Clickable(name, TextLinkStyles(SpanStyle(color = ink.ink, fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline, fontSize = 16.sp))) { services.openProfileOf(name) }) { append(name) } }
            "site" -> withStyle(SpanStyle(color = ink.ink, fontSize = 14.sp)) { append((seg.title ?: seg.id ?: "").plainGlyphs()) }
            "project" -> {
                val id = seg.id ?: return
                val e = services.projectCache[id]
                if (e?.project != null) withStyle(SpanStyle(color = ink.ink, fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline, fontSize = 16.sp)) { append(e.project.title?.takeIf { it.isNotBlank() } ?: "Untitled") }
                else if (services.projectCache.containsKey(id)) withStyle(SpanStyle(color = ink.ink.copy(alpha = 0.4f), fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, fontSize = 16.sp)) { append("Unavailable project") }
            }
            "break" -> append("\n")
            "paragraph", "list_item", "document", "list" -> { seg.children.forEach { add(it) } }
            "text" -> {
                val t = (seg.text ?: return).plainGlyphs()
                if (seg.bold) withStyle(SpanStyle(color = ink.dim, fontSize = 16.sp)) { append(t) }
                else withStyle(SpanStyle(color = ink.ink, fontSize = 14.sp)) { append(t) }
            }
            else -> {}
        }
    }
    forEach { add(it) }
}

private fun Segment.needsProject(): String? = if (type == "project" || type == "project_block") id else null

@Composable
private fun NotificationRow(n: ApiNotification, services: AppServices, mobile: Boolean, ink: NoteInk, divider: Color) {
    val c = WsTheme.colors
    val ids = (n.title + n.body).mapNotNull { it.needsProject() } + listOfNotNull(n.projectId)
    val first = n.usernames?.firstOrNull()
    LaunchedEffect(n.id) { ids.forEach { services.ensureProject(it) }; if (n.projectId == null && first != null) services.ensureUser(first) }
    val size = if (mobile) 40.dp else 32.dp
    // Like the site: a project notification opens its project; a comment/reply one opens the project of its comment block.
    val target = n.projectId ?: n.body.firstOrNull { it.type == "project_comment_block" && it.projectId != null }?.projectId
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var read by remember(n.id) { mutableStateOf(n.read) }
    Column(Modifier.fillMaxWidth().then(if (target != null) Modifier.tapNoRipple { scope.launch { services.openProjectById(target) } } else Modifier)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = if (mobile) 8.dp else 16.dp, vertical = if (mobile) 20.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (n.projectId != null) {
                    val e = services.projectCache[n.projectId]
                    val img = rememberImage(services.images, e?.thumbnailSource?.let { services.images.thumbnailUrl(it) })
                    Box(Modifier.size(size).clip(RoundedCornerShape(8.dp)).background(if (c.dark) Color(0xFF262626) else Color(0xFFF3F4F6))) {
                        if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
                    }
                } else if (first != null) {
                    UserAvatarImage(services.images, services.userCache[first]?.avatarUrl, size)
                }
                BasicText(n.title.toAnnotated(ink, services), modifier = Modifier.weight(1f), style = wsText(16f, 24f, 400, ink.dim))
                if (n.projectId != null) Box(Modifier.padding(start = 4.dp).size(24.dp).tapNoRipple {
                    val wasRead = read
                    read = true; services.showToast("Muted — this project can no longer notify you", success = true, action = "Undo" to { scope.launch { runCatching { services.api.setSubscribed(n.projectId, true) }.onFailure { services.showToast("Could not turn notifications back on") } } })
                    scope.launch {
                        runCatching { services.api.muteProject(n.projectId) }.onSuccess {
                            if (!wasRead) { runCatching { services.api.markRead(n.id) }; services.refreshUnread() }
                        }.onFailure { read = wasRead; services.showToast("Could not mute this project") }
                    }
                }, contentAlignment = Alignment.Center) { LucideIcon(Lucide.BellOff, 16.dp, c.text.copy(alpha = 0.4f)) }
                if (!read) Box(Modifier.padding(start = 8.dp).size(if (mobile) 16.dp else 12.dp).clip(CircleShape).background(Color(0xFFEF4444)))
            }
            if (n.body.isNotEmpty()) {
                val text = n.body.filter { it.type != "project_block" && it.type != "site_block" && it.type != "project_comment_block" }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (text.isNotEmpty()) BasicText(text.toAnnotated(ink, services), style = wsText(if (mobile) 15f else 14f, 21f, 400, ink.ink))
                    n.body.forEach { seg ->
                        when (seg.type) {
                            "project_block" -> seg.id?.let { id -> services.projectCache[id]?.let { e ->
                                val img = rememberImage(services.images, e.thumbnailSource?.let { services.images.thumbnailUrl(it) })
                                Row(Modifier.fillMaxWidth().tapNoRipple { services.openProject = e }, horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
                                    Box(Modifier.size(96.dp).background(if (c.dark) Color(0xFF262626) else Color(0xFFF3F4F6))) {
                                        if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
                                    }
                                    BasicText(e.project?.title?.takeIf { it.isNotBlank() } ?: "Untitled", modifier = Modifier.padding(top = 8.dp), style = wsText(14f, 21f, 400, ink.dim).copy(textDecoration = TextDecoration.Underline))
                                }
                            } }
                            "project_comment_block" -> seg.content?.let { PostBody(ApiComment(id = seg.id ?: "", content = it), services) }
                            else -> {}
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(divider))
    }
}

@Composable
fun NotificationsPanel(services: AppServices, onClose: () -> Unit, mobile: Boolean = false) {
    val c = WsTheme.colors
    val seed = remember { services.peek<dev.segually.websim.data.NotificationPage>("notifications") }
    var items by remember { mutableStateOf<List<ApiNotification>?>(seed?.data?.map { it.notification }?.filter { !it.archived }) }
    var error by remember { mutableStateOf<String?>(null) }
    var cursor by remember { mutableStateOf<String?>(seed?.meta?.endCursor?.takeIf { seed.meta.hasNextPage }) }
    var loadingMore by remember { mutableStateOf(false) }
    suspend fun loadMore() {
        if (loadingMore) return
        loadingMore = true
        runCatching { services.api.notifications(cursor) }
            .onSuccess { page ->
                val fresh = page.data.map { it.notification }.filter { !it.archived }
                items = items.orEmpty() + fresh.filter { n -> items.orEmpty().none { it.id == n.id } }
                cursor = page.meta.endCursor.takeIf { page.meta.hasNextPage }
                if (page.meta.unreadCount > 0 && items.orEmpty().size == fresh.size) runCatching { services.api.markAllRead() }.onSuccess { services.refreshUnread() }
            }
            .onFailure { error = it.message; if (items == null) items = emptyList() }
        loadingMore = false
    }
    LaunchedEffect(Unit) {
        // Opening the panel reads everything: the badge clears at once and the server catches up (put back if it refuses).
        val had = services.unread
        if (had > 0) { services.unread = 0; runCatching { services.api.markAllRead() }.onFailure { services.unread = had } }
        if (seed == null) loadMore() else {
            // Already showing the prefetched page; revalidate the first page in place.
            services.fetchCached("notifications") { services.api.notifications(null) }?.let { page ->
                val fresh = page.data.map { it.notification }.filter { !it.archived }
                items = fresh + items.orEmpty().filter { o -> fresh.none { it.id == o.id } }
                if (page.meta.unreadCount > 0) runCatching { services.api.markAllRead() }.onSuccess { services.refreshUnread() }
            }
        }
    }
    val t60 = if (c.dark) Color.White.copy(alpha = 0.6f) else Color.Black.copy(alpha = 0.6f)
    val t65 = if (c.dark) Color.White.copy(alpha = 0.65f) else Color.Black.copy(alpha = 0.65f)
    val body = if (c.dark) Color.White else Color(0xFF0D0D0D)
    val link = if (c.dark) Blue400 else Blue600
    val sep = Color(0xFF00002F).copy(alpha = 0.15f)
    Column(Modifier.fillMaxSize()) {
        if (mobile) MobileTabHeader("Notifications")
        else Row(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 8.dp, vertical = 0.dp).padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
            Box(Modifier.size(36.dp).clip(CircleShape).tapNoRipple(onClose), contentAlignment = Alignment.Center) {
                LucideIcon(Lucide.X, 18.dp, if (c.dark) Color(0xFF9CA3AF) else Color(0xFF6B7280))
            }
        }
        val groups = items.orEmpty().groupBy { parseInstant(it.createdAt)?.let { d -> dayGroup(d) } ?: "" }
        val nState = androidx.compose.foundation.lazy.rememberLazyListState()
        LaunchedEffect(nState, cursor) {
            androidx.compose.runtime.snapshotFlow {
                val info = nState.layoutInfo
                (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 3
            }.collect { near -> if (near && cursor != null) loadMore() }
        }
        LazyColumn(Modifier.fillMaxSize(), state = nState) {
            groups.forEach { (day, list) ->
                item(key = "h$day") {
                    Column(Modifier.fillMaxWidth().background(c.page)) {
                        BasicText(day, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = wsText(14f, 21f, 400, t65))
                        Box(Modifier.fillMaxWidth().height(1.dp).background(sep))
                    }
                }
                list.forEach { n ->
                    item(key = n.id) { NotificationRow(n, services, mobile, NoteInk(t60, body, link), sep) }
                }
            }
        }
    }
}

@Composable
private fun PanelSearch(value: String, onChange: (String) -> Unit, placeholder: String, iconLeft: Int, padStart: Int) {
    val c = WsTheme.colors
    val borderC = if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB)
    val shape = RoundedCornerShape(4.8.dp)
    Box(Modifier.fillMaxWidth().height(36.dp).clip(shape).background(c.searchBg).border(1.dp, borderC, shape), contentAlignment = Alignment.CenterStart) {
        LucideIcon(Lucide.Search, if (padStart > 32) 20.dp else 16.dp, if (c.dark) Color(0xFF737373) else Color(0xFF6B7280), modifier = Modifier.padding(start = iconLeft.dp))
        Box(Modifier.padding(start = padStart.dp, end = 8.dp)) {
            BasicTextField(value, onChange, singleLine = true, textStyle = wsText(14f, 20f, 400, if (c.dark) Color.White else Color(0xFF1F2937)), cursorBrush = SolidColor(c.text), modifier = Modifier.fillMaxWidth())
            if (value.isEmpty()) BasicText(placeholder, style = wsText(14f, 20f, 400, if (c.dark) Color(0xFF737373) else Color(0xFF6B7280)))
        }
    }
}

/** Row card used by the Projects and Likes panels (the site's `forHistory` project card). */
@Composable
private fun ProjectRowCard(e: ProjectEntry, services: AppServices, gear: Boolean) {
    val c = WsTheme.colors
    val p = e.project ?: return
    val shape = RoundedCornerShape(4.dp)
    val bg = if (c.dark) Color(0xFF262626) else Color(0xFFF9FAFB)
    val border = if (c.dark) Color(0xFF252528) else Color(0xFFE9E9EB)
    val divider = if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB)
    val sub = if (c.dark) Color(0xFF9CA3AF) else Color(0xFF4B5563)
    val img = rememberImage(services.images, e.thumbnailSource?.let { services.images.thumbnailUrl(it) })
    Row(Modifier.fillMaxWidth().clip(shape).background(bg).border(1.dp, border, shape).height(98.dp).tapNoRipple { services.openProject = e }.padding(1.dp), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
        Box(Modifier.width(128.dp).fillMaxHeight()) {
            if (img != null) Image(img, null, Modifier.fillMaxSize().clip(RoundedCornerShape(2.8.dp)), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
            Box(Modifier.align(Alignment.CenterEnd).width(1.dp).fillMaxHeight().background(divider))
            Box(Modifier.align(Alignment.BottomStart).offset(x = (-4).dp, y = 4.dp).size(24.dp).clip(CircleShape).background(Color.White)) {
                UserAvatarImage(services.images, p.createdBy?.avatarUrl, 24.dp)
            }
        }
        Box(Modifier.weight(1f).fillMaxHeight().padding(8.dp)) {
            BasicText(p.title?.takeIf { it.isNotBlank() } ?: "Untitled", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.TopStart).padding(end = if (gear) 28.dp else 0.dp), style = wsText(16f, 16f, 600, c.text))
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(0.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(compactCount(p.stats.views), style = wsText(12f, 16f, 400, sub))
                    LucideIcon(Lucide.ChartNoAxesColumn, 12.dp, sub)
                }
                val at = parseInstant(p.updatedAt)
                if (at != null) BasicText(timeAgo(at), style = wsText(12f, 16f, 400, sub))
            }
            if (gear) Box(Modifier.align(Alignment.TopEnd).size(24.dp), contentAlignment = Alignment.Center) {
                LucideIcon(Lucide.Settings, 16.dp, if (c.dark) Color(0xFF808089) else Color(0xFF53535A))
            }
        }
    }
}

@Composable
private fun DayHeader(text: String) {
    val c = WsTheme.colors
    Box(Modifier.fillMaxWidth().background(c.page.copy(alpha = 0.8f)).padding(horizontal = 0.dp, vertical = 12.dp)) {
        BasicText(text, style = wsText(14f, 20f, 700, if (c.dark) Color(0xFFD4D4D4) else Color(0xFF374151)))
    }
}

private fun groupByDay(items: List<ProjectEntry>, at: (ProjectEntry) -> String?): List<Pair<String, List<ProjectEntry>>> {
    val out = LinkedHashMap<String, MutableList<ProjectEntry>>()
    items.forEach { e -> out.getOrPut(parseInstant(at(e))?.let { dayGroup(it) } ?: "") { mutableListOf() }.add(e) }
    return out.map { it.key to it.value }
}

@Composable
fun LikesPanel(services: AppServices) {
    val c = WsTheme.colors
    val scope = rememberCoroutineScope()
    val feed = remember(services) { PagedFeed(scope, "${services.me}:likes") { services.api.likes(it) }.also { it.loadMore() } }
    var query by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf("projects") }
    val listState = rememberLazyListState()
    LoadMoreOnEnd(listState, feed)
    val tabLine = if (c.dark) Color(0xFF374151) else Color(0xFFE5E7EB)
    val active = if (c.dark) Blue400 else Blue600
    Column(Modifier.fillMaxSize().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.padding(horizontal = 8.dp).fillMaxWidth()) {
            listOf("projects" to ("Projects" to Lucide.FolderHeart), "assets" to ("Assets" to Lucide.Heart)).forEach { (key, v) ->
                val on = tab == key
                Column(Modifier.tapNoRipple { tab = key; query = "" }) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        LucideIcon(v.second, 16.dp, if (on) active else c.muted)
                        BasicText(v.first, style = wsText(14f, 20f, 500, if (on) active else c.muted))
                    }
                    Box(Modifier.width(if (key == "projects") 98.6.dp else 85.dp).height(2.dp).background(if (on) Blue500 else Color.Transparent))
                }
            }
        }
        Box(Modifier.padding(horizontal = 8.dp).fillMaxWidth().height(1.dp).background(tabLine).offset(y = (-9).dp))
        Box(Modifier.padding(horizontal = 8.dp).offset(y = if (tab == "assets") 1.dp else (-9).dp)) { PanelSearch(query, { query = it }, if (tab == "assets") "Search liked assets" else "Search project likes", 12, 40) }
        if (tab == "assets") { LikedAssetsGrid(services, query); return@Column }
        val shown = if (query.isBlank()) feed.items else feed.items.filter { it.project?.title?.contains(query, ignoreCase = true) == true }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp), state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (shown.isEmpty() && !feed.loading) item {
                Row(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    val m = if (c.dark) Color(0xFFA3A3A3) else Color(0xFF6B7280)
                    BasicText("No likes yet! Click the ", style = wsText(14f, 20f, 400, m))
                    LucideIcon(Lucide.Heart, 16.dp, m)
                    BasicText(" button to save a like", style = wsText(14f, 20f, 400, m))
                }
            }
            groupByDay(shown) { it.like?.createdAt }.forEach { (day, list) ->
                item(key = "h$day") { DayHeader(day) }
                list.forEach { e -> item(key = e.project!!.id) { ProjectRowCard(e, services, gear = false) } }
            }
        }
    }
}

@Composable
fun ProjectsPanel(services: AppServices, mobile: Boolean = false) {
    val c = WsTheme.colors
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf("all") }
    var query by remember { mutableStateOf("") }
    var applied by remember { mutableStateOf("") }
    LaunchedEffect(query) { delay(300); applied = query }
    val feed = remember(services, filter, applied) { PagedFeed(scope, "${services.me}:mine:$filter:$applied") { services.api.myProjects(it, applied, filter) }.also { it.loadMore() } }
    val listState = rememberLazyListState()
    LoadMoreOnEnd(listState, feed)
    val segBg = if (c.dark) Color(0xFF262626) else Color(0xFFF3F4F6)
    val segOn = if (c.dark) Color(0xFF09090B) else Color.White
    val segOnText = if (c.dark) Color(0xFFFAFAFA) else Color(0xFF09090B)
    val segOff = if (c.dark) Color(0xFFA1A1AA) else Color(0xFF71717A)
    val edge = if (mobile) 16.dp else 8.dp
    Column(Modifier.fillMaxSize()) {
        if (mobile) MobileTabHeader("My Projects", action = "New")
        Box(Modifier.padding(start = edge, end = edge, top = 8.dp, bottom = if (mobile) 8.dp else 0.dp)) { PanelSearch(query, { query = it }, "Search projects", 12, 32) }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = edge), state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(Modifier.fillMaxWidth().height(48.dp).padding(vertical = 8.dp), horizontalArrangement = if (mobile) Arrangement.Start else Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    if (!mobile) {
                        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { LucideIcon(Lucide.Download, 16.dp, if (c.dark) Color(0xFFA3A3A3) else Color(0xFF4B5563)) }
                        Spacer(Modifier.width(12.dp))
                    }
                    Row(Modifier.height(32.dp).clip(RoundedCornerShape(2.8.dp)).background(segBg).padding(4.dp)) {
                        listOf("all" to "All", "liked" to "Liked", "posted" to "Posted").forEach { (key, label) ->
                            val on = filter == key
                            val segBgNow by androidx.compose.animation.animateColorAsState(if (on) segOn else Color.Transparent, androidx.compose.animation.core.tween(150, easing = dev.segually.websim.ui.components.SiteEase))
                            Box(Modifier.height(24.dp).clip(RoundedCornerShape(0.8.dp)).background(segBgNow).tapNoRipple { filter = key }.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                                BasicText(label, style = wsText(12f, 16f, 500, if (on) segOnText else segOff))
                            }
                        }
                    }
                }
            }
            groupByDay(feed.items) { it.project?.updatedAt }.forEach { (day, list) ->
                item(key = "h$day") { DayHeader(day) }
                list.forEach { e -> item(key = e.project!!.id) { ProjectRowCard(e, services, gear = true) } }
            }
        }
    }
}

/** Full-screen tab header of the mobile design: 20px semibold title, optional blue action, 1px bottom border. */
@Composable
fun MobileTabHeader(title: String, action: String? = null) {
    val c = WsTheme.colors
    Column(Modifier.fillMaxWidth().background(c.page)) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            BasicText(title, style = wsText(20f, 28f, 600, if (c.dark) Color.White else Color(0xFF111827)))
            if (action != null) Row(
                Modifier.height(32.dp).clip(RoundedCornerShape(4.8.dp)).background(Blue600).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                LucideIcon(Lucide.Plus, 16.dp, Color.White)
                BasicText(action, style = wsText(14f, 20f, 500, Color.White))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(if (c.dark) Color(0xFF27272A) else Color(0xFFE5E7EB)))
    }
}


/** Liked assets: 3 columns of 100dp tiles with a 2-line filename, as the site's panel lays them out. */
@Composable
private fun LikedAssetsGrid(services: AppServices, query: String) {
    val c = WsTheme.colors
    val scope = rememberCoroutineScope()
    var assets by remember { mutableStateOf<List<dev.segually.websim.data.LikedAsset>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var more by remember { mutableStateOf(true) }
    suspend fun load() {
        loading = true
        runCatching { services.api.likedAssets(assets.size) }.onSuccess { assets = assets + it; more = it.size == 20 }.onFailure { more = false }
        loading = false
    }
    LaunchedEffect(Unit) { load() }
    val shown = if (query.isBlank()) assets else assets.filter { (it.filename ?: "").contains(query, true) || it.contentType.contains(query, true) }
    val m = if (c.dark) Color(0xFFA3A3A3) else Color(0xFF6B7280)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (shown.isEmpty() && !loading) item {
            Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicText(
                    androidx.compose.ui.text.buildAnnotatedString { append("No liked assets yet! Click the "); appendInlineContent("heart", "♡"); append(" button on assets to save them here") },
                    inlineContent = mapOf("heart" to androidx.compose.foundation.text.InlineTextContent(androidx.compose.ui.text.Placeholder(16.sp, 16.sp, androidx.compose.ui.text.PlaceholderVerticalAlign.Center)) { LucideIcon(Lucide.Heart, 16.dp, m) }),
                    style = wsText(14f, 20f, 400, m).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                )
                LucideIcon(Lucide.Heart, 32.dp, if (c.dark) Color(0xFF737373) else Color(0xFF9CA3AF))
            }
        }
        items(shown.chunked(3)) { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { a ->
                    Column(Modifier.width(100.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(100.dp).clip(RoundedCornerShape(12.dp)).background(if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB)), contentAlignment = Alignment.Center) {
                            val url = when {
                                a.contentType.startsWith("image/") -> "https://project-assets.websim.com/${a.id}"
                                a.contentType.startsWith("model/") -> "https://project-assets-thumbnails.websim.com/${a.id}"
                                else -> null
                            }
                            val img = rememberImage(services.images, url)
                            if (img != null) Image(img, a.filename, Modifier.fillMaxSize(), contentScale = if (a.contentType.startsWith("model/")) ContentScale.Fit else ContentScale.Crop)
                            Box(Modifier.align(Alignment.BottomEnd).padding(4.dp).size(24.dp).clip(androidx.compose.foundation.shape.CircleShape).background((if (c.dark) Color(0xFF262626) else Color.White).copy(alpha = 0.8f)).tapNoRipple {
                                scope.launch {
                                    val had = assets
                                    assets = assets.filter { it.id != a.id }
                                    runCatching { services.api.likeAsset(a.id, false) }.onFailure { assets = had; services.showToast("Couldn't unlike asset") }
                                }
                            }, contentAlignment = Alignment.Center) { LucideIcon(Lucide.Heart, 14.dp, Color(0xFFEF4444), filled = true) }
                        }
                        BasicText(a.filename ?: "", maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp), style = wsText(12f, 16f, 400, m).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center))
                    }
                }
            }
        }
        if (more && !loading && assets.isNotEmpty()) item { LaunchedEffect(assets.size) { load() } }
    }
}
