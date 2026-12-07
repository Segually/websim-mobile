package dev.segually.websim.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.Ellipsis
import com.composables.icons.lucide.Heart
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.SmilePlus
import com.composables.icons.lucide.ThumbsDown
import com.composables.icons.lucide.Users
import dev.segually.websim.data.ApiComment
import dev.segually.websim.data.AppServices
import dev.segually.websim.data.ProjectEntry
import dev.segually.websim.data.compactCount
import dev.segually.websim.data.parseInstant
import dev.segually.websim.data.rememberImage
import dev.segually.websim.data.thumbnailSource
import dev.segually.websim.data.timeAgo
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.components.Chip
import dev.segually.websim.ui.components.FilterChip
import dev.segually.websim.ui.components.UserAvatarImage
import dev.segually.websim.ui.components.tapNoRipple
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** The Feed tab's data: posts from `GET /feed/posts`, six at a time, "For You" or "Following". */
class FeedPostsState(private val services: AppServices, private val scope: CoroutineScope) {
    var sort by mutableStateOf("for_you"); private set
    var posts by mutableStateOf<List<ApiComment>>(emptyList()); private set
    var projects by mutableStateOf<Map<String, ProjectEntry>>(emptyMap()); private set
    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var hasMore by mutableStateOf(true); private set
    private var offset = 0
    private var generation = 0

    fun select(next: String) {
        if (next == sort) return
        sort = next; posts = emptyList(); projects = emptyMap(); offset = 0; hasMore = true; error = null; loading = false; generation++
        loadMore()
    }

    fun retry() { hasMore = true; loadMore() }

    fun loadMore() {
        if (loading || !hasMore) return
        loading = true; error = null
        val gen = generation
        scope.launch {
            runCatching { services.api.posts(sort, offset) }
                .onSuccess { page ->
                    if (gen != generation) return@onSuccess
                    val seen = posts.map { it.id }.toHashSet()
                    posts = posts + page.posts.filter { it.id !in seen }
                    projects = projects + page.projects
                    offset += 6
                    hasMore = page.hasNext
                }
                .onFailure { if (gen == generation) { error = it.message ?: "Couldn't load."; hasMore = false } }
            if (gen == generation) loading = false
        }
    }
}

private val ForYouChip = Chip("For You", Lucide.Heart)
private val FollowingChip = Chip("Following", Lucide.Users)

/** Rows of the Feed tab for a LazyColumn: sort selector, composer card, post cards and the footer. */
fun LazyListScope.feedPostItems(state: FeedPostsState, services: AppServices, mobile: Boolean, account: AccountUi, sidePad: Dp) {
    item("feed-tabs") { Box(Modifier.padding(horizontal = sidePad)) { FeedSortBar(state, mobile) } }
    item("feed-composer") { Box(Modifier.padding(horizontal = sidePad)) { Composer(account, mobile) } }
    items(state.posts, key = { it.id }) { post ->
        Box(Modifier.padding(horizontal = sidePad)) { PostCard(post, state.projects[post.projectId], services, mobile) }
    }
    item("feed-footer") {
        val c = WsTheme.colors
        Box(Modifier.fillMaxWidth().padding(horizontal = sidePad).padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
            when {
                state.loading -> BasicText("Loading…", style = wsText(14f, 20f, 400, c.muted))
                state.error != null -> BasicText("Couldn't load posts. Tap to retry.", modifier = Modifier.tapNoRipple { state.retry() }, style = wsText(14f, 20f, 400, c.muted))
                state.posts.isEmpty() -> BasicText(if (state.sort == "following") "No posts from people you follow yet." else "No posts yet.", style = wsText(14f, 20f, 400, c.muted))
            }
        }
    }
}

@Composable
private fun FeedSortBar(state: FeedPostsState, mobile: Boolean) {
    val c = WsTheme.colors
    if (mobile) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().height(42.dp)) {
                listOf("for_you" to "For You", "following" to "Following").forEach { (key, label) ->
                    val on = state.sort == key
                    Box(Modifier.weight(1f).height(42.dp).tapNoRipple { state.select(key) }, contentAlignment = Alignment.Center) {
                        Column(Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Max)) {
                            BasicText(label, style = wsText(14f, 20f, if (on) 700 else 500, if (on) (if (c.dark) Color.White else Color(0xFF111827)) else c.muted))
                            Spacer(Modifier.height(5.dp))
                            Box(Modifier.fillMaxWidth().height(3.dp).then(if (on) Modifier.clip(CircleShape).background(Color(0xFF3B82F6)) else Modifier))
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(if (c.dark) Color(0xFF374151) else Color(0xFFE5E7EB)))
            Spacer(Modifier.height(8.dp))
        }
    } else {
        Row(
            Modifier.fillMaxWidth().layout { m, constraints ->
                val pl = m.measure(constraints)
                val up = 42.dp.roundToPx()
                layout(pl.width, (pl.height - up).coerceAtLeast(0)) { pl.place(0, -up) }
            }.height(44.dp).padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            FilterChip(ForYouChip, selected = state.sort == "for_you") { state.select("for_you") }
            FilterChip(FollowingChip, selected = state.sort == "following") { state.select("following") }
        }
    }
}

@Composable
private fun Composer(account: AccountUi, mobile: Boolean) {
    val c = WsTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(shape).background(c.page).border(1.dp, if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB), shape)
            .padding(12.dp).padding(start = if (mobile) 4.dp else 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        dev.segually.websim.ui.components.ProfileAvatar(account.avatar, 40.dp)
        Box(Modifier.height(44.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
            BasicText("What's happening?", style = wsText(20f, 28f, 400, c.muted))
        }
    }
}

@Composable
private fun PostCard(post: ApiComment, project: ProjectEntry?, services: AppServices, mobile: Boolean) {
    val c = WsTheme.colors
    val shape = RoundedCornerShape(12.dp)
    val sidePad = if (mobile) 13.dp else 25.dp
    val muted = Color(0xFF6B7280)
    Box(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(shape).border(1.dp, if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB), shape).background(c.page)) {
        Box(Modifier.padding(start = sidePad, end = sidePad, top = 16.dp, bottom = 16.dp)) {
            UserAvatarImage(services.images, post.author?.avatarUrl, 32.dp, Modifier.align(Alignment.TopStart))
            Column(Modifier.fillMaxWidth().padding(start = 40.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // header
                Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    BasicText("@${post.author?.username ?: "unknown"}", maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(13f, 19.5f, 600, if (c.dark) Color(0xFFD4D4D4) else Color(0xFF404040)))
                    BasicText("commented on", maxLines = 1, style = wsText(12f, 16f, 400, muted))
                    parseInstant(post.createdAt)?.let { BasicText(timeAgo(it), maxLines = 1, style = wsText(11f, 16.5f, 400, Color(0xFF9CA3AF))) }
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { LucideIcon(Lucide.Ellipsis, 16.dp, c.text) }
                }
                if (project != null) ProjectEmbed(project, services, Modifier.padding(top = 6.dp, bottom = 8.dp))
                PostBody(post, services)
                Reactions(post, services)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.height(24.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) { BasicText("Reply", style = wsText(12f, 16f, 500, Color(0xFF000714).copy(alpha = 0.624f))) }
                    if (post.replyCount > 0) Row(Modifier.height(24.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        LucideIcon(Lucide.ChevronDown, 16.dp, Color(0xFF002BB7).copy(alpha = 0.773f))
                        BasicText(if (post.replyCount == 1) "Show 1 reply" else "Show all ${post.replyCount} replies", style = wsText(12f, 16f, 400, Color(0xFF002BB7).copy(alpha = 0.773f)))
                    }
                }
            }
        }
    }
}

@Composable
private fun ProjectEmbed(entry: ProjectEntry, services: AppServices, modifier: Modifier) {
    val p = entry.project ?: return
    val c = WsTheme.colors
    val shape = RoundedCornerShape(12.dp)
    val image = rememberImage(services.images, entry.thumbnailSource?.let { services.images.thumbnailUrl(it) })
    Column(modifier.widthIn(max = 300.dp).fillMaxWidth().clip(shape).background(if (c.dark) Color(0xFF171717) else Color(0xFFF9FAFB)).border(1.dp, Color(0xFFE5E7EB).copy(alpha = 0.9f).let { if (c.dark) Color(0xFF404040) else it }, shape)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16 / 9f).background(if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB))) {
            if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            BasicText(p.title?.takeIf { it.isNotBlank() } ?: "Untitled", maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(14f, 20f, 600, if (c.dark) Color.White else Color(0xFF111827)))
            BasicText("by @${p.createdBy?.username ?: "unknown"}", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp), style = wsText(12f, 16f, 400, Color(0xFF6B7280)))
        }
    }
}

/** `content` is a `document` tree of paragraphs; text and links become one string, images/videos become blocks. */
@Composable
private fun PostBody(post: ApiComment, services: AppServices) {
    val c = WsTheme.colors
    val blocks = (post.content as? JsonObject)?.get("children") as? JsonArray ?: return
    val link = if (c.dark) Color(0xFF60A5FA) else Color(0xFF2563EB)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            val node = block as? JsonObject ?: return@forEach
            val media = mutableListOf<String>()
            val text = buildAnnotatedString { appendInline(node["children"] as? JsonArray, link, media) }
            if (text.isNotEmpty()) BasicText(text, style = wsText(15f, 21.75f, 400, c.text))
            media.forEach { url -> PostMedia(url, services) }
        }
    }
}

private fun AnnotatedString.Builder.appendInline(children: JsonArray?, link: Color, media: MutableList<String>) {
    children?.forEach { el ->
        val n = el as? JsonObject ?: return@forEach
        when ((n["type"] as? JsonPrimitive)?.contentOrNull) {
            "text" -> {
                val t = (n["text"] as? JsonPrimitive)?.contentOrNull ?: return@forEach
                val bold = (n["bold"] as? JsonPrimitive)?.booleanOrNull == true
                if (bold) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(t) } else append(t)
            }
            "image" -> (n["url"] as? JsonPrimitive)?.contentOrNull?.let { media += it }
            "link" -> {
                val kids = n["children"] as? JsonArray
                val hasImage = kids?.any { ((it as? JsonObject)?.get("type") as? JsonPrimitive)?.contentOrNull == "image" } == true
                if (hasImage) appendInline(kids, link, media)
                else withStyle(SpanStyle(color = link, textDecoration = TextDecoration.Underline)) { appendInline(kids, link, media) }
            }
            else -> appendInline(n["children"] as? JsonArray, link, media)
        }
    }
}

@Composable
private fun PostMedia(url: String, services: AppServices) {
    val isVideo = url.substringBefore('?').lowercase().let { it.endsWith(".mp4") || it.endsWith(".webm") || it.endsWith(".mov") }
    if (isVideo) {
        // Playback is out of scope for now: show the site's black video frame with its play control.
        Box(Modifier.widthIn(max = 138.dp).fillMaxWidth().aspectRatio(9 / 16f).background(Color.Black), contentAlignment = Alignment.BottomStart) {
            Box(Modifier.padding(12.dp)) { LucideIcon(Lucide.Play, 20.dp, Color.White) }
        }
    } else {
        val image = rememberImage(services.images, url)
        if (image != null) Image(image, null, Modifier.widthIn(max = 400.dp).fillMaxWidth().aspectRatio(image.width.toFloat() / image.height).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Fit)
    }
}

/** Heart and thumbs-down first (always), then the other emoji by count, then the add-reaction button. */
@Composable
private fun Reactions(post: ApiComment, services: AppServices) {
    LaunchedEffect(Unit) { services.loadEmoji() }
    val tone = Color(0xFF000714).copy(alpha = 0.624f)
    val byName = post.reactions.associate { it.emoji.name to it.userIds.size }
    val others = post.reactions.filter { it.emoji.name != "heart" && it.emoji.name != "-1" }.sortedByDescending { it.userIds.size }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        ReactionChip(tone, count = byName["heart"] ?: 0) { LucideIcon(Lucide.Heart, 16.dp, tone) }
        ReactionChip(tone, count = byName["-1"] ?: 0) { LucideIcon(Lucide.ThumbsDown, 16.dp, tone) }
        others.forEach { r ->
            val glyph = services.emoji[r.emoji.name]
            if (glyph != null) ReactionChip(tone, count = r.userIds.size) { BasicText(glyph, style = wsText(14f, 16f, 400, tone)) }
        }
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { LucideIcon(Lucide.SmilePlus, 16.dp, tone) }
    }
}

@Composable
private fun ReactionChip(tone: Color, count: Int, icon: @Composable () -> Unit) {
    Row(Modifier.height(24.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) { icon() }
        BasicText("$count", style = wsText(12f, 16f, 400, tone))
    }
}

/** Loads the next six posts when the list nears its end. */
@Composable
fun LoadMorePostsOnEnd(listState: androidx.compose.foundation.lazy.LazyListState, state: FeedPostsState, enabled: Boolean) {
    LaunchedEffect(listState, state, enabled) {
        if (!enabled) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow {
            val info = listState.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 2
        }.collect { near -> if (near) state.loadMore() }
    }
}
