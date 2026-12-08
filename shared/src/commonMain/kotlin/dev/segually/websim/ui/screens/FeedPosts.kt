package dev.segually.websim.ui.screens

import dev.segually.websim.ui.plainGlyphs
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.Clock
import com.composables.icons.lucide.Eye
import com.composables.icons.lucide.MessageCircle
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

    fun prepend(c: ApiComment) { posts = listOf(c) + posts }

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
    item("feed-composer") { Box(Modifier.padding(horizontal = sidePad)) { Composer(account, mobile, state, services) } }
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
private fun Composer(account: AccountUi, mobile: Boolean, state: FeedPostsState, services: AppServices) {
    val c = WsTheme.colors
    val shape = RoundedCornerShape(12.dp)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(shape).background(c.page).background(if (c.dark) Color(0xFF262626).copy(alpha = 0.4f) else c.page).border(1.dp, if (c.dark) Color(0xFF404040).copy(alpha = 0.7f) else Color(0xFFE5E7EB), shape)
            .padding(12.dp).padding(start = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        dev.segually.websim.ui.components.ProfileAvatar(account.avatar, 40.dp)
        Box(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            // POST /projects/kh9_z79286jjr053ev06/comments {source: "comments"} — what the site's "What's happening?" box sends.
            CommentComposer("What's happening?", Color.Transparent, busy, submit = { text ->
                busy = true
                val ok = runCatching { services.api.postFeed(text.trim()) }.onSuccess { state.prepend(it); services.showToast("Post created!") }.onFailure { services.showToast("Failed to create post. Please try again.") }.isSuccess
                busy = false
                ok
            }, label = "Post", bare = true, textSize = 20f, extras = ComposerExtras(dev.segually.websim.data.FEED_PROJECT_ID, 1, "", allowPoll = false, services = services, showTip = false)) // site: M0 projectId = feed project, projectVersion 1, showTipButton false
        }
    }
}

@Composable
internal fun PostCard(first: ApiComment, includedProject: ProjectEntry?, services: AppServices, mobile: Boolean, flat: Boolean = false) {
    val c = WsTheme.colors
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val thread = remember(first.id) { CommentThread(services, first.projectId ?: "", first.source ?: "comments").also { it.items = listOf(first) } }
    val post = thread.items?.firstOrNull() ?: first
    if (post.id in services.deletedComments) return
    // Posts on a project: the embed comes with the response when present, otherwise it's fetched like the site's `fte` does.
    val pid = post.projectId?.takeIf { it != dev.segually.websim.data.FEED_PROJECT_ID }
    androidx.compose.runtime.LaunchedEffect(pid) { if (pid != null && includedProject == null) services.ensureProject(pid) }
    val project = includedProject ?: pid?.let { services.projectCache[it] }
    var replying by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val sidePad = if (mobile) 13.dp else 25.dp
    val muted = Color(0xFF6B7280)
    val outer = if (flat) Modifier.fillMaxWidth().background(if (c.dark) Color(0xFF171717) else Color.White).drawBehind { drawRect(if (c.dark) Color(0xFF374151) else Color(0xFFE5E7EB), Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
    else Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(shape).background(c.page).background(if (c.dark) Color(0xFF262626).copy(alpha = 0.4f) else c.page).border(1.dp, if (c.dark) Color(0xFF404040).copy(alpha = 0.7f) else Color(0xFFE5E7EB), shape)
    Box(outer) {
        Box(Modifier.padding(start = if (flat) 4.dp else sidePad, end = if (flat) 4.dp else sidePad, top = 16.dp, bottom = 16.dp)) {
            UserAvatarImage(services.images, post.author?.avatarUrl, 32.dp, Modifier.align(Alignment.TopStart).tapNoRipple { services.openProfileOf(post.author?.username) })
            Column(Modifier.fillMaxWidth().padding(start = 40.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // header
                Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    BasicText("@${post.author?.username ?: "unknown"}", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.tapNoRipple { services.openProfileOf(post.author?.username) }, style = wsText(13f, 19.5f, 600, if (c.dark) Color(0xFFA3A3A3) else Color(0xFF404040)))
                    if (project != null && !flat) BasicText("commented on", maxLines = 1, style = wsText(12f, 16f, 400, if (c.dark) Color(0xFF9CA3AF) else muted))
                    parseInstant(post.createdAt)?.let { BasicText(if (flat) dev.segually.websim.data.profileAge(it) else timeAgo(it), maxLines = 1, style = wsText(11f, 16.5f, 400, if (c.dark) Color(0xFF737373) else Color(0xFF9CA3AF))) }
                    Spacer(Modifier.weight(1f))
                    CommentMenu(post, services)
                }
                if (project != null) {
                    if (flat) ProfileEmbed(project, services, Modifier.padding(top = 6.dp, bottom = 8.dp).tapNoRipple { services.openProject = project })
                    else ProjectEmbed(project, services, Modifier.padding(top = 6.dp, bottom = 8.dp).tapNoRipple { services.openProject = project })
                }
                PostBody(post, services)
                Reactions(post, services, { e -> scope.launch { thread.toggle(post, e) } }) {
                    Box(Modifier.height(24.dp).tapNoRipple { replying = !replying }.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) { BasicText("Reply", style = wsText(12f, 16f, 500, if (c.dark) Color(0xFFF1F7FE).copy(alpha = 0.71f) else Color(0xFF000714).copy(alpha = 0.624f))) }
                    if (post.replyCount > 0 && thread.replies[post.id] == null) Row(Modifier.height(24.dp).tapNoRipple { scope.launch { thread.showReplies(post.id) } }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        LucideIcon(Lucide.ChevronDown, 16.dp, (if (c.dark) Color(0xFF9EB1FF) else Color(0xFF002BB7).copy(alpha = 0.773f)))
                        BasicText(if (post.replyCount == 1) "Show 1 reply" else "Show all ${post.replyCount} replies", style = wsText(12f, 16f, 400, (if (c.dark) Color(0xFF9EB1FF) else Color(0xFF002BB7).copy(alpha = 0.773f))))
                    }
                }
                if (replying) CommentComposer("Add a reply...", if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB), thread.posting, { thread.post(it, post.id) }, label = "Reply") { replying = false }
                thread.replies[post.id]?.forEach { r -> CommentRow(r, thread, services, 0.dp, nested = true) }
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

/** Embed used on profile Posts: square image, title, author, description and stats (measured on the site at 412dp). */
@Composable
private fun ProfileEmbed(entry: ProjectEntry, services: AppServices, modifier: Modifier) {
    val p = entry.project ?: return
    val c = WsTheme.colors
    val shape = RoundedCornerShape(8.dp)
    val image = rememberImage(services.images, entry.thumbnailSource?.let { services.images.thumbnailUrl(it) })
    val muted = Color(0xFF6B7280)  // gray-500 in both modes (measured)
    Column(modifier.fillMaxWidth().clip(shape).background(if (c.dark) Color(0xFF1F2937) else Color(0xFFF9FAFB)).border(1.dp, if (c.dark) Color(0xFF596473).copy(alpha = 0.36f) else Color(0xFF8B96AA).copy(alpha = 0.34f), shape)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).background(if (c.dark) Color(0xFF374151) else Color(0xFFE5E7EB))) {
            if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            BasicText(p.title?.takeIf { it.isNotBlank() } ?: "Untitled", maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(14f, 20f, 700, if (c.dark) Color(0xFFEDEEF0) else Color(0xFF1C2024)))
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                UserAvatarImage(services.images, p.createdBy?.avatarUrl, 16.dp)
                BasicText("@${p.createdBy?.username ?: "unknown"}", maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(12f, 16f, 500, if (c.dark) Color(0xFFF1F7FE).copy(alpha = 0.71f) else Color(0xFF000714).copy(alpha = 0.624f)))
            }
            (p.description ?: p.generatedDescription)?.takeIf { it.isNotBlank() }?.let {
                BasicText(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(12f, 16f, 400, if (c.dark) Color(0xFFD1D5DB) else Color(0xFF4B5563)))
            }
            val txt = if (c.dark) Color(0xFFEDEEF0) else Color(0xFF1C2024)
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Lucide.Heart to p.stats.likes, Lucide.MessageCircle to p.stats.comments, Lucide.Eye to p.stats.views).forEach { (ic, n) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        LucideIcon(ic, 12.dp, muted)
                        BasicText(n.toString(), style = wsText(12f, 16f, 400, txt))
                    }
                }
                Spacer(Modifier.weight(1f))
                (parseInstant(p.createdAt))?.let { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) { LucideIcon(Lucide.Clock, 12.dp, muted); BasicText(shortAge(it), style = wsText(12f, 16f, 400, muted)) } }
            }
        }
    }
}

/** `content` is a `document` tree of paragraphs; text and links become one string, images/videos become blocks. */
@Composable
internal fun PostBody(post: ApiComment, services: AppServices) {
    val c = WsTheme.colors
    val blocks = (post.content as? JsonObject)?.get("children") as? JsonArray ?: return
    val link = if (c.dark) Color(0xFF60A5FA) else Color(0xFF2563EB)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            val node = block as? JsonObject ?: return@forEach
            val media = mutableListOf<String>()
            val text = buildAnnotatedString { appendInline(node["children"] as? JsonArray, link, media, services) }
            if (text.isNotEmpty()) BasicText(text, style = wsText(15f, 21.75f, 400, c.text))
            media.forEach { url -> PostMedia(url, services) }
        }
    }
}

private fun AnnotatedString.Builder.appendInline(children: JsonArray?, link: Color, media: MutableList<String>, services: AppServices) {
    children?.forEach { el ->
        val n = el as? JsonObject ?: return@forEach
        when ((n["type"] as? JsonPrimitive)?.contentOrNull) {
            "text" -> {
                val t = ((n["text"] as? JsonPrimitive)?.contentOrNull ?: return@forEach).plainGlyphs()
                val bold = (n["bold"] as? JsonPrimitive)?.booleanOrNull == true
                if (bold) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(t) } else append(t)
            }
            "user" -> (n["username"] as? JsonPrimitive)?.contentOrNull?.let { name ->
                withLink(LinkAnnotation.Clickable(name, TextLinkStyles(SpanStyle(color = Color(0xFF3B82F6)))) { services.openProfileOf(name) }) { append("@$name") }
            }
            "image" -> (n["url"] as? JsonPrimitive)?.contentOrNull?.let { media += it }
            "link" -> {
                val kids = n["children"] as? JsonArray
                val hasImage = kids?.any { ((it as? JsonObject)?.get("type") as? JsonPrimitive)?.contentOrNull == "image" } == true
                if (hasImage) appendInline(kids, link, media, services)
                else withStyle(SpanStyle(color = link, textDecoration = TextDecoration.Underline)) { appendInline(kids, link, media, services) }
            }
            else -> appendInline(n["children"] as? JsonArray, link, media, services)
        }
    }
}

@Composable
private fun PostMedia(url: String, services: AppServices) {
    val isVideo = url.substringBefore('?').lowercase().let { it.endsWith(".mp4") || it.endsWith(".webm") || it.endsWith(".mov") }
    if (isVideo) {
        CommentVideo(url, services)
    } else {
        val image = rememberImage(services.images, url)
        // The slot keeps its size whether or not the bitmap is on hand (it may have been dropped to free memory), so scrolling never
        // changes the list's height under the reader.
        val aspect = image?.let { it.width.toFloat() / it.height } ?: dev.segually.websim.data.knownAspect(url)
        if (aspect != null) Box(Modifier.widthIn(max = 400.dp).fillMaxWidth().aspectRatio(aspect).clip(RoundedCornerShape(8.dp))) {
            if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
    }
}

/** Heart and thumbs-down first (always), then the other emoji by count, then the add-reaction button, then [trailing] (the site keeps Reply and the replies toggle in this same row). */
@Composable
internal fun Reactions(post: ApiComment, services: AppServices, onToggle: ((String) -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
    LaunchedEffect(Unit) { services.loadEmoji() }
    val tone = if (WsTheme.colors.dark) Color(0xFFF1F7FE).copy(alpha = 0.71f) else Color(0xFF000714).copy(alpha = 0.624f)
    val byName = post.reactions.associate { it.emoji.name to it.userIds.size }
    val me = services.userId
    val mine = post.reactions.filter { me != null && me in it.userIds }.map { it.emoji.name }.toSet()
    // Measured on the site: your own reactions turn the count and icon accent blue (the heart fills red).
    val accent = if (WsTheme.colors.dark) Color(0xFF70B8FF) else Color(0xF2006DCB)
    val others = post.reactions.filter { it.emoji.name != "heart" && it.emoji.name != "-1" }.sortedByDescending { it.userIds.size }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        ReactionChip(if ("heart" in mine) accent else tone, count = byName["heart"] ?: 0, onClick = onToggle?.let { f -> { f("heart") } }) { if ("heart" in mine) LucideIcon(Lucide.Heart, 16.dp, Color.Red, filled = true) else LucideIcon(Lucide.Heart, 16.dp, tone) }
        ReactionChip(if ("-1" in mine) accent else tone, count = byName["-1"] ?: 0, onClick = onToggle?.let { f -> { f("-1") } }) { LucideIcon(Lucide.ThumbsDown, 16.dp, if ("-1" in mine) accent else tone) }
        others.forEach { r ->
            val glyph = services.emoji[r.emoji.name]
            if (glyph != null) ReactionChip(if (r.emoji.name in mine) accent else tone, count = r.userIds.size, onClick = onToggle?.let { f -> { f(r.emoji.name) } }) { EmojiGlyph(services, r.emoji.name, 16.dp, tone) }
        }
        var picking by remember { mutableStateOf(false) }
        Box {
            Box(Modifier.size(24.dp).then(if (onToggle != null) Modifier.tapNoRipple { picking = true } else Modifier), contentAlignment = Alignment.Center) { LucideIcon(Lucide.SmilePlus, 16.dp, tone) }
            if (picking && onToggle != null) EmojiPickerPopup(services, { picking = false; onToggle(it) }, { picking = false })
        }
        trailing()
    }
}

@Composable
private fun ReactionChip(tone: Color, count: Int, onClick: (() -> Unit)? = null, icon: @Composable () -> Unit) {
    Row(Modifier.height(24.dp).then(if (onClick != null) Modifier.tapNoRipple(onClick) else Modifier).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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
