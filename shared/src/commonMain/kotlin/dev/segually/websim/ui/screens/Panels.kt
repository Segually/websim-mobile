package dev.segually.websim.ui.screens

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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.lucide.ChartNoAxesColumn
import com.composables.icons.lucide.Download
import com.composables.icons.lucide.FolderHeart
import com.composables.icons.lucide.Heart
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.Settings
import com.composables.icons.lucide.X
import dev.segually.websim.data.ApiNotification
import dev.segually.websim.data.AppServices
import dev.segually.websim.data.PagedFeed
import dev.segually.websim.data.ProjectEntry
import dev.segually.websim.data.Segment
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

private fun List<Segment>.toAnnotated(textColor60: Color, bodyColor: Color, link: Color): AnnotatedString = buildAnnotatedString {
    fun add(seg: Segment) {
        when (seg.type) {
            "link" -> withStyle(SpanStyle(color = link, textDecoration = TextDecoration.Underline, fontSize = 14.sp)) { seg.children.forEach { add(it) } }
            else -> {
                val t = seg.text ?: return
                if (seg.bold) withStyle(SpanStyle(color = textColor60, fontSize = 16.sp)) { append(t) }
                else withStyle(SpanStyle(color = bodyColor, fontSize = 14.sp)) { append(t) }
            }
        }
    }
    forEach { add(it) }
}

@Composable
fun NotificationsPanel(services: AppServices, onClose: () -> Unit, mobile: Boolean = false) {
    val c = WsTheme.colors
    var items by remember { mutableStateOf<List<ApiNotification>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        runCatching { services.api.notifications() }
            .onSuccess { page -> items = page.data.map { it.notification }.filter { !it.archived } }
            .onFailure { error = it.message }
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
        LazyColumn(Modifier.fillMaxSize()) {
            groups.forEach { (day, list) ->
                item(key = "h$day") {
                    Column(Modifier.fillMaxWidth().background(c.page)) {
                        BasicText(day, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = wsText(14f, 21f, 400, t65))
                        Box(Modifier.fillMaxWidth().height(1.dp).background(sep))
                    }
                }
                list.forEach { n ->
                    item(key = n.id) {
                        Column(Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                BasicText(n.title.toAnnotated(t60, body, link), style = wsText(16f, 24f, 400, t60))
                                BasicText(n.body.toAnnotated(t60, body, link), style = wsText(14f, 21f, 400, body))
                            }
                            Box(Modifier.fillMaxWidth().height(1.dp).background(sep))
                        }
                    }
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
    Row(Modifier.fillMaxWidth().clip(shape).background(bg).border(1.dp, border, shape).height(98.dp).padding(1.dp), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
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
    val feed = remember(services) { PagedFeed(scope) { services.api.likes(it) }.also { it.loadMore() } }
    var query by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    LoadMoreOnEnd(listState, feed)
    val tabLine = if (c.dark) Color(0xFF374151) else Color(0xFFE5E7EB)
    val active = if (c.dark) Blue400 else Blue600
    Column(Modifier.fillMaxSize().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.padding(horizontal = 8.dp).fillMaxWidth()) {
            Column {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    LucideIcon(Lucide.FolderHeart, 16.dp, active)
                    BasicText("Projects", style = wsText(14f, 20f, 500, active))
                }
                Box(Modifier.width(98.6.dp).height(2.dp).background(Blue500))
            }
            Column {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    LucideIcon(Lucide.Heart, 16.dp, c.muted)
                    BasicText("Assets", style = wsText(14f, 20f, 500, c.muted))
                }
            }
        }
        Box(Modifier.padding(horizontal = 8.dp).fillMaxWidth().height(1.dp).background(tabLine).offset(y = (-9).dp))
        Box(Modifier.padding(horizontal = 8.dp).offset(y = (-9).dp)) { PanelSearch(query, { query = it }, "Search project likes", 12, 40) }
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
    val feed = remember(services, filter, applied) { PagedFeed(scope) { services.api.myProjects(it, applied, filter) }.also { it.loadMore() } }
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
                            Box(Modifier.height(24.dp).clip(RoundedCornerShape(0.8.dp)).then(if (on) Modifier.background(segOn) else Modifier).tapNoRipple { filter = key }.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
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
