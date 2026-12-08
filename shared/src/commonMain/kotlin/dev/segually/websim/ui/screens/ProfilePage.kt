package dev.segually.websim.ui.screens

import dev.segually.websim.ui.components.popIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.Ellipsis
import com.composables.icons.lucide.Link
import com.composables.icons.lucide.Ban
import com.composables.icons.lucide.UserMinus
import com.composables.icons.lucide.UserPlus
import androidx.compose.ui.draw.shadow
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Play
import dev.segually.websim.data.ApiComment
import dev.segually.websim.data.ApiUser
import dev.segually.websim.ui.components.siteHover
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import dev.segually.websim.data.AppServices
import dev.segually.websim.data.PagedFeed
import dev.segually.websim.data.ProjectEntry
import dev.segually.websim.data.UserStats
import dev.segually.websim.data.parseInstant
import dev.segually.websim.data.rememberImage
import dev.segually.websim.data.thumbnailSource
import dev.segually.websim.data.timeAgo
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.GlyphImage
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.WsIcons
import dev.segually.websim.ui.components.UserAvatarImage
import dev.segually.websim.ui.components.tapNoRipple
import kotlinx.coroutines.launch

/** The site's `f1`: 1.2K / 3.4M. */
private fun profileCount(n: Long): String = when {
    n >= 1_000_000 -> "${(n / 100_000) / 10.0}M"
    n >= 1_000 -> "${(n / 100) / 10.0}K"
    else -> "$n"
}

private val MonthNames = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")

/** "July 31, 2024" like the site's `BB()` (en-US long date). */
private fun joinedDate(iso: String?): String {
    val t = iso?.take(10)?.split("-")?.mapNotNull { it.toIntOrNull() }
    if (t == null || t.size != 3) return "Unknown"
    return "${MonthNames[(t[1] - 1).coerceIn(0, 11)]} ${t[2]}, ${t[0]}"
}

private class ProfileState(val services: AppServices, val username: String, scope: kotlinx.coroutines.CoroutineScope) {
    var user by mutableStateOf<ApiUser?>(null)
    var stats by mutableStateOf(UserStats())
    var failed by mutableStateOf(false)
    /** The user's profile project (what the site runs in the desktop main area); [profileChecked] flips once the lookup has answered. */
    var profileProject by mutableStateOf<ProjectEntry?>(null)
    var profileChecked by mutableStateOf(false)
    var following by mutableStateOf<Boolean?>(null)
    var busy by mutableStateOf(false)
    /** "followers" / "following" while that list is open. */
    var list by mutableStateOf<String?>(null)
    val projects = PagedFeed(scope, "u:$username:projects") { services.api.userProjects(username, it) }
    val likes = PagedFeed(scope, "u:$username:likes") { services.api.userLikes(username, it) }
    var posts by mutableStateOf<List<ApiComment>>(emptyList())
    var postProjects by mutableStateOf<Map<String, ProjectEntry>>(emptyMap())
    var postsMore by mutableStateOf(true)
    var postsLoading by mutableStateOf(false)
    private var postOffset = 0

    suspend fun load() {
        val u = runCatching { services.api.user(username) }.getOrNull()
        if (u == null) { failed = true; return }
        user = u
        runCatching { services.api.userStats(username) }.onSuccess { stats = it }
        val me = services.userId
        if (me != null && me != u.id) runCatching { services.api.followingIds(me) }.onSuccess { following = u.id in it }
        if (me != null && me != u.id) runCatching { services.api.blockedIds(me) }.onSuccess { blocked = u.id in it }
        projects.loadMore()
        profileProject = runCatching { services.api.profileProject(username) }.getOrNull()
        profileChecked = true
    }

    suspend fun morePosts() {
        if (postsLoading || !postsMore) return
        postsLoading = true
        runCatching { services.api.userPosts(username, postOffset) }.onSuccess { page ->
            val seen = posts.map { it.id }.toHashSet()
            posts = posts + page.posts.filter { it.id !in seen }
            postProjects = postProjects + page.projects
            postOffset += 6
            postsMore = page.hasNext
        }.onFailure { postsMore = false }
        postsLoading = false
    }

    var blocked by mutableStateOf(false)

    suspend fun toggleBlock() {
        val me = services.userId ?: run { services.showToast("Log in to block"); return }
        val target = user?.id ?: return
        val now = blocked
        blocked = !now
        runCatching { services.api.setBlocked(me, target, !now) }
            .onSuccess { services.showToast(if (now) "Unblocked ${user?.username}" else "Blocked ${user?.username}") }
            .onFailure { blocked = now; services.showToast(if (now) "Failed to unblock user" else "Failed to block user") }
    }

    suspend fun toggleFollow() {
        val me = services.userId ?: run { services.showToast("Log in to follow"); return }
        val target = user?.id ?: return
        val now = following ?: return
        if (busy) return
        busy = true
        following = !now
        stats = stats.copy(followerCount = stats.followerCount + if (now) -1 else 1)
        runCatching { services.api.setFollowing(me, target, !now) }.onFailure {
            following = now
            stats = stats.copy(followerCount = stats.followerCount + if (now) 1 else -1)
            services.showToast("Couldn't update follow")
        }
        busy = false
    }
}

/** A user's profile (`/@name`): header with follow, then the Posts / Projects / Likes tabs. */
@Composable
fun ProfilePage(username: String, services: AppServices, landscape: Boolean, topInset: Dp, bottomInset: Dp, onClose: () -> Unit) {
    val c = WsTheme.colors
    val scope = rememberCoroutineScope()
    val state = remember(username) { ProfileState(services, username, scope) }
    LaunchedEffect(username) { state.load() }
    var tab by remember(username) { mutableStateOf("projects") }
    LaunchedEffect(tab) { if (tab == "posts" && state.posts.isEmpty()) state.morePosts() }
    val bg = if (c.dark) Color(0xFF09090B) else Color.White
    // Measured on the site's mobile profile (light / dark); desktop keeps its own values.
    val tabsBg = if (landscape) (if (c.dark) Color(0xFF09090B) else Color.White) else (if (c.dark) Color(0xFF0F0F0F) else Color(0xFFF4F4F5))
    val tabOn = if (landscape) (if (c.dark) Color(0xFF27272A).copy(alpha = 0.3f) else Color(0xFFF4F4F5).copy(alpha = 0.3f)) else (if (c.dark) Color(0xFF242424) else Color(0xFFF3F4F6))
    val tabOnText = if (landscape) c.titleStrong else if (c.dark) Color(0xFFD3D3D3) else Color(0xFF111827)
    val tabOffText = if (landscape) c.muted else if (c.dark) Color(0xFF9F9F9F) else Color(0xFF4B5563)
    val underline = if (landscape) c.titleStrong else Color(0xFF3B82F6)
    val line = if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB)

    val body: @Composable (Modifier) -> Unit = { mod ->
        Column(mod) {
            ProfileHeader(state, landscape)
            Row(Modifier.fillMaxWidth().height(47.dp).background(tabsBg)) {
                listOf("posts" to "Posts", "projects" to "Projects", "likes" to "Likes").forEach { (key, label) ->
                    val on = tab == key
                    // Site (desktop): `transition-colors hover:text-foreground hover:bg-muted/50` (muted = #27272A dark / #F4F4F5 light).
                    val hv = dev.segually.websim.ui.components.rememberSiteHover()
                    val hoverBg = (if (c.dark) Color(0xFF27272A) else Color(0xFFF4F4F5)).copy(alpha = 0.5f)
                    val tabBg = if (landscape) hv.color(if (on) tabOn else Color.Transparent, hoverBg) else if (on) tabOn else Color.Transparent
                    val tabText = if (landscape) hv.color(if (on) tabOnText else tabOffText, if (c.dark) Color(0xFFFAFAFA) else Color(0xFF09090B)) else if (on) tabOnText else tabOffText
                    Box(
                        Modifier.weight(1f).fillMaxHeight().siteHover(hv).background(tabBg).tapNoRipple { tab = key },
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(label, style = wsText(14f, 20f, 500, tabText))
                        if (on) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp).background(underline))
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(line))
            ProfileTab(state, tab, services, landscape, bottomInset, Modifier.weight(1f).fillMaxWidth())
        }
    }

    state.list?.let { kind -> FollowListDialog(state, kind) }
    if (landscape) {
        Row(Modifier.fillMaxSize().background(if (c.dark) Color(0xFF111111) else Color(0xFFF3F4F6)).padding(top = topInset)) {
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                val pp = state.profileProject
                if (pp != null) {
                    ProjectPlayer(pp, services, Modifier.fillMaxSize(), ContentScale.Fit)
                } else if (state.profileChecked) {
                    // Site: "No profile project set", then "Projects by @name" with the user's projects as 312px cards.
                    val muted = if (c.dark) Color(0xFF9CA3AF) else Color(0xFF6B7280)
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 170.dp, end = 24.dp, top = 48.dp, bottom = 24.dp)) {
                        BasicText("No profile project set", modifier = Modifier.fillMaxWidth().padding(end = 146.dp), style = wsText(14f, 20f, 400, muted).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center))
                        Spacer(Modifier.height(32.dp))
                        BasicText("Projects by @${state.user?.username ?: state.username}", style = wsText(14f, 20f, 400, muted))
                        Spacer(Modifier.height(16.dp))
                        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            state.projects.items.forEach { e -> Box(Modifier.width(312.dp)) { ProfileProjectCard(e, services) } }
                        }
                    }
                }
                if (services.api.platform.showsBackButton) Box(Modifier.align(Alignment.TopStart).padding(12.dp).size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).tapNoRipple(onClose), contentAlignment = Alignment.Center) {
                    LucideIcon(Lucide.ArrowLeft, 18.dp, Color.White)
                }
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(line))
            body(Modifier.width(399.dp).fillMaxHeight().background(bg))
        }
    } else {
        Column(Modifier.fillMaxSize().background(if (c.dark) Color(0xFF171717) else Color(0xFFF4F4F5)).padding(top = topInset)) {
            if (services.api.platform.showsBackButton) Row(Modifier.fillMaxWidth().height(34.dp).background(bg).padding(horizontal = 8.dp).padding(top = 4.dp), verticalAlignment = Alignment.Top) {
                Row(Modifier.height(30.dp).tapNoRipple(onClose), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) { LucideIcon(Lucide.ArrowLeft, 18.dp, if (c.dark) Color(0xFF9CA3AF) else Color(0xFF6B7280)) }
                    BasicText("Back", modifier = Modifier.padding(start = 4.dp), style = wsText(14f, 20f, 500, if (c.dark) Color(0xFFD1D5DB) else Color(0xFF374151)))
                }
            }
            body(Modifier.weight(1f).fillMaxWidth())
        }
    }
}

@Composable
private fun ProfileHeader(state: ProfileState, landscape: Boolean) {
    val c = WsTheme.colors
    val services = state.services
    val user = state.user
    val bg = if (c.dark) Color(0xFF09090B) else Color.White
    val link = if (c.dark) Color(0xFF9EB1FF) else Color(0xFF002BB7).copy(alpha = 0.773f)
    val sub = if (c.dark) Color(0xFFA1A1AA) else Color(0xFF71717A)
    val pad = if (landscape) 16.dp else 12.dp
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    Column(Modifier.fillMaxWidth().background(bg).padding(pad)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
            Box(Modifier.size(48.dp).clip(CircleShape).border(1.dp, if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB), CircleShape)) {
                UserAvatarImage(services.images, user?.avatarUrl, 48.dp)
            }
            Column(Modifier.weight(1f)) {
                Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(user?.username ?: state.username, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), style = wsText(if (landscape) 20f else 18f, 28f, 700, c.titleStrong))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(24.dp).tapNoRipple { clipboard.setText(androidx.compose.ui.text.AnnotatedString("https://websim.com/@${user?.username ?: state.username}")); services.showToast("Link copied") }, contentAlignment = Alignment.Center) { LucideIcon(Lucide.Link, 16.dp, link) }
                        val me = services.userId
                        var menu by remember { mutableStateOf(false) }
                        Box {
                            if (me != user?.id) {
                                // Radix ghost IconButton: hover/pressed tints measured on the site (instant, radius 3px).
                                val eh = dev.segually.websim.ui.components.rememberSiteHover(0)
                                val ps = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                                val pressed by ps.collectIsPressedAsState()
                                val tint = if (c.dark) Color(0xFF2F62FF) else Color(0xFF0047F1)
                                val a = if (pressed) (if (c.dark) 0.34f else 0.118f) else if (eh.hovered) (if (c.dark) 0.235f else 0.07f) else 0f
                                Box(Modifier.size(24.dp).clip(RoundedCornerShape(3.dp)).siteHover(eh).background(tint.copy(alpha = a)).clickable(interactionSource = ps, indication = null) { menu = true }, contentAlignment = Alignment.Center) { LucideIcon(Lucide.Ellipsis, 16.dp, link) }
                            }
                            if (menu) dev.segually.websim.ui.components.AnchoredPopup(dev.segually.websim.ui.components.MenuSide.End, { menu = false }) {
                                val shape = RoundedCornerShape(8.dp)
                                val menuScope = rememberCoroutineScope()
                                Column(Modifier.popIn().width(128.dp).shadow(10.dp, shape).clip(shape).background(if (c.dark) Color(0xFF1B1B1D) else Color.White).border(1.dp, if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB), shape).padding(4.dp)) {
                                    if (user != null && me != user.id) {
                                        listOf(
                                            Triple(if (state.following == true) "Unfollow" else "Follow", if (state.following == true) Lucide.UserMinus else Lucide.UserPlus) { menuScope.launch { state.toggleFollow() } },
                                            Triple(if (state.blocked) "Unblock" else "Block", Lucide.Ban) { menuScope.launch { state.toggleBlock() } },
                                        ).forEach { (label, icon, act) ->
                                            Row(Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(4.dp)).tapNoRipple { menu = false; if (me == null) services.showToast("Log in first") else act() }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                LucideIcon(icon, 16.dp, c.titleStrong)
                                                BasicText(label, style = wsText(14f, 20f, 400, c.titleStrong))
                                            }
                                        }
                                    } else Box(Modifier.height(32.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) { BasicText("No actions", style = wsText(14f, 20f, 400, sub)) }
                                }
                            }
                        }
                        if (user != null && me != user.id) {
                            val following = state.following == true
                            val scope = rememberCoroutineScope()
                            val fh = dev.segually.websim.ui.components.rememberSiteHover(0)
                            Box(
                                Modifier.height(24.dp).clip(RoundedCornerShape(3.dp)).siteHover(fh)
                                    .background(if (following) (if (c.dark) Color(0xFF262626) else Color(0xFFE5E7EB)) else fh.color(Color(0xFF3E63DD), if (c.dark) Color(0xFF5472E4) else Color(0xFF3358D4))) // site: Radix solid button hover
                                    .tapNoRipple { if (me == null) services.showToast("Log in to follow") else scope.launch { state.toggleFollow() } }
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) { BasicText(if (following) "Following" else "Follow", style = wsText(12f, 16f, 500, if (following) c.titleStrong else Color.White)) }
                        }
                    }
                }
                BasicText("Joined ${joinedDate(user?.createdAt)}", modifier = Modifier.padding(top = 2.dp), style = wsText(if (landscape) 14f else 12f, if (landscape) 20f else 16f, 400, sub))
                Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat(profileCount(state.stats.followerCount), "Followers", c.titleStrong, sub) { state.list = "followers" }
                    Stat(profileCount(state.stats.followingCount), "Following", c.titleStrong, sub) { state.list = "following" }
                    Stat(profileCount(state.stats.totalViews), "Views", c.titleStrong, sub)
                }
                val discord = user?.discordUsername
                if (!discord.isNullOrBlank()) {
                    Row(Modifier.padding(top = 8.dp).height(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        GlyphImage(WsIcons.Discord, 16.dp)
                        BasicText(discord, style = wsText(12f, 16f, 400, link))
                    }
                }
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String, strong: Color, sub: Color, onClick: (() -> Unit)? = null) {
    val hv = dev.segually.websim.ui.components.rememberSiteHover()
    val strong = if (onClick != null) hv.color(strong, if (WsTheme.colors.dark) Color(0xFFFAFAFA) else Color(0xFF09090B)) else strong // site: hover:text-foreground
    Row(Modifier.siteHover(hv).then(if (onClick != null) Modifier.tapNoRipple(onClick) else Modifier), verticalAlignment = Alignment.CenterVertically) {
        BasicText(value, style = wsText(11f, 14f, 600, strong))
        BasicText(label, modifier = Modifier.padding(start = 4.dp), style = wsText(11f, 14f, 400, sub))
    }
}

@Composable
private fun ProfileTab(state: ProfileState, tab: String, services: AppServices, landscape: Boolean, bottomInset: Dp, modifier: Modifier) {
    val c = WsTheme.colors
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val sub = if (c.dark) Color(0xFFA1A1AA) else Color(0xFF71717A)
    when (tab) {
        "posts" -> {
            LaunchedEffect(tab, state.posts.isEmpty()) { listState.scrollToItem(0) }
            LaunchedEffect(listState, state.posts.size) {
                androidx.compose.runtime.snapshotFlow { (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= listState.layoutInfo.totalItemsCount - 2 }
                    .collect { if (it) state.morePosts() }
            }
            LazyColumn(modifier, state = listState, contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = bottomInset + 16.dp)) {
                // Your own profile starts with the same "What's happening?" box as the Feed (measured on the site).
                if (services.userId != null && services.userId == state.user?.id) item("composer") {
                    var busy by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth().background(if (c.dark) Color(0xFF171717) else Color.White).padding(horizontal = 12.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        UserAvatarImage(services.images, state.user?.avatarUrl, 32.dp)
                        Box(Modifier.weight(1f)) {
                            CommentComposer("What's happening?", if (c.dark) Color(0xFF404040) else Color(0xFFD1D5DB), busy, submit = { text ->
                                busy = true
                                val ok = runCatching { services.api.postFeed(text.trim()) }.onSuccess { state.posts = listOf(it) + state.posts; services.showToast("Post created!") }.onFailure { services.showToast("Failed to create post. Please try again.") }.isSuccess
                                busy = false
                                ok
                            }, label = "Post")
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB)))
                }
                items(state.posts, key = { it.id }) { post ->
                    Box(Modifier.padding(horizontal = if (landscape) 0.dp else 0.dp)) { PostCard(post, state.postProjects[post.projectId], services, !landscape, flat = true) }
                }
                item("posts-footer") {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        when {
                            state.postsLoading -> BasicText("Loading…", style = wsText(14f, 20f, 400, sub))
                            state.posts.isEmpty() && !state.postsMore -> BasicText("No posts yet.", style = wsText(14f, 20f, 400, sub))
                        }
                    }
                }
            }
        }
        else -> {
            val feed = if (tab == "likes") state.likes else state.projects
            LaunchedEffect(tab) { if (tab == "likes" && feed.items.isEmpty()) feed.loadMore() }
            LaunchedEffect(listState, feed) {
                androidx.compose.runtime.snapshotFlow { (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= listState.layoutInfo.totalItemsCount - 3 }
                    .collect { if (it) feed.loadMore() }
            }
            val rows = feed.items.chunked(2)
            // Keyed items inserted before the footer would otherwise leave the list scrolled to it.
            LaunchedEffect(tab, rows.isEmpty()) { listState.scrollToItem(0) }
            LazyColumn(modifier, state = listState, contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = bottomInset + 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                items(rows, key = { r -> r.first().project!!.id }) { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        pair.forEach { e -> Box(Modifier.weight(1f)) { ProfileProjectCard(e, services) } }
                        if (pair.size == 1) Box(Modifier.weight(1f))
                    }
                }
                item("footer") {
                    if (feed.loading) Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) { BasicText("Loading…", style = wsText(14f, 20f, 400, sub)) }
                    else if (feed.items.isEmpty() && !feed.hasMore) Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                        BasicText(if (tab == "likes") "No likes yet." else "No projects yet.", style = wsText(14f, 20f, 400, sub))
                    }
                }
            }
        }
    }
}

/** The profile's square project card: 1:1 thumbnail, then title and ♡likes ▷views age (measured: 12px, gray-500/800). */
@Composable
private fun ProfileProjectCard(e: ProjectEntry, services: AppServices) {
    val c = WsTheme.colors
    val p = e.project ?: return
    val shape = RoundedCornerShape(2.8.dp)
    val img = rememberImage(services.images, e.thumbnailSource?.let { services.images.thumbnailUrl(it) })
    val bg = if (c.dark) Color(0xFF262626) else Color(0xFFF3F4F6)
    val info = if (c.dark) Color(0xFF171717) else Color.White
    val title = if (c.dark) Color(0xFFF3F4F6) else Color(0xFF1F2937)
    val grey = Color(0xFF6B7280)
    Column(Modifier.fillMaxWidth().clip(shape).background(bg).border(1.dp, if (c.dark) Color(0xFF404040) else Color(0xFFD1D5DB), shape).tapNoRipple { services.openProject = e }.padding(1.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
        }
        Column(Modifier.fillMaxWidth().background(info).padding(4.dp)) {
            BasicText(p.title?.takeIf { it.isNotBlank() } ?: "Untitled", maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(12f, 16f, 700, title))
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicText("♡${p.stats.likes}", style = wsText(12f, 16f, 400, grey))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LucideIcon(Lucide.Play, 10.dp, grey, filled = false)
                        BasicText("${p.stats.views}", modifier = Modifier.padding(start = 2.dp), style = wsText(12f, 16f, 400, grey))
                    }
                }
                val at = parseInstant(p.updatedAt)
                if (at != null) BasicText(shortAge(at), style = wsText(12f, 16f, 400, grey))
            }
        }
    }
}

/** The dialog the Followers / Following counts open: avatars and names, tap to visit. */
@Composable
private fun FollowListDialog(state: ProfileState, kind: String) {
    dev.segually.websim.platform.ProjectOverlay.Cover()
    val c = WsTheme.colors
    val services = state.services
    val uid = state.user?.id ?: return
    var users by remember(kind) { mutableStateOf<List<ApiUser>?>(null) }
    var next by remember(kind) { mutableStateOf<String?>(null) }
    var loading by remember(kind) { mutableStateOf(false) }
    suspend fun more() {
        if (loading) return
        loading = true
        runCatching { services.api.followList(uid, kind == "followers", next) }.onSuccess { users = users.orEmpty() + it.users; next = it.next }.onFailure { if (users == null) users = emptyList() }
        loading = false
    }
    LaunchedEffect(kind) { more() }
    val bg = if (c.dark) Color(0xFF1B1B1D) else Color.White
    androidx.compose.ui.window.Dialog(onDismissRequest = { state.list = null }) {
        val shape = RoundedCornerShape(12.dp)
        Column(Modifier.popIn().width(340.dp).heightIn(max = 520.dp).clip(shape).background(bg).padding(16.dp)) {
            BasicText(if (kind == "followers") "Followers" else "Following", modifier = Modifier.padding(bottom = 8.dp), style = wsText(18f, 24f, 700, c.titleStrong))
            val list = users?.filter { !it.username.isNullOrBlank() }
            when {
                list == null -> BasicText("Loading…", style = wsText(14f, 20f, 400, c.muted))
                list.isEmpty() -> BasicText(if (kind == "followers") "No followers yet." else "Not following anyone yet.", style = wsText(14f, 20f, 400, c.muted))
                else -> LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(list, key = { it.id }) { u ->
                        Row(Modifier.fillMaxWidth().tapNoRipple { state.list = null; services.openProfileOf(u.username) }.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            UserAvatarImage(services.images, u.avatarUrl, 32.dp)
                            BasicText(u.username ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(14f, 20f, 500, c.text))
                        }
                    }
                    if (next != null) item("more") { LaunchedEffect(next) { more() } }
                }
            }
        }
    }
}
