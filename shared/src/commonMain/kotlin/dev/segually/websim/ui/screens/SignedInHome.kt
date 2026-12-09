package dev.segually.websim.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Bell
import com.composables.icons.lucide.Folder
import com.composables.icons.lucide.Heart
import com.composables.icons.lucide.House
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MessageSquare
import com.composables.icons.lucide.PanelRightOpen
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.SquarePlus
import androidx.compose.foundation.lazy.rememberLazyListState
import dev.segually.websim.data.AppServices
import dev.segually.websim.data.FeedTab
import dev.segually.websim.ui.components.RealCaption
import dev.segually.websim.ui.components.ProjectCardThumb
import dev.segually.websim.resources.Res
import dev.segually.websim.resources.discord_icon
import dev.segually.websim.resources.reddit_icon
import dev.segually.websim.resources.swirl
import dev.segually.websim.resources.twitter_icon
import dev.segually.websim.theme.WsRadius
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.signedIn
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.WsIcons
import dev.segually.websim.ui.components.CountBadge
import dev.segually.websim.ui.components.CreateButton
import dev.segually.websim.ui.components.BrandLockup
import dev.segually.websim.ui.components.FeedChips
import dev.segually.websim.ui.components.FilterChip
import dev.segually.websim.ui.components.ProfileAvatar
import dev.segually.websim.ui.components.ProfileMenu
import dev.segually.websim.ui.components.SearchPill
import dev.segually.websim.ui.components.SegmentedControl
import dev.segually.websim.ui.components.Wordmark
import dev.segually.websim.ui.components.tapNoRipple
import dev.segually.websim.ui.components.siteHover
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import org.jetbrains.compose.resources.painterResource

/** What the signed-in screens need from the account. */
class AccountUi(val username: String, val avatar: ImageBitmap?, val onLogout: () -> Unit)

@Composable
private fun RailButton(icon: ImageVector, size: Dp = 44.dp, iconSize: Dp = 20.dp, onClick: (() -> Unit)? = null, active: Boolean = false, badge: @Composable BoxScope.() -> Unit = {}, content: @Composable (() -> Unit)? = null) {
    val s = WsTheme.signedIn
    val dark = WsTheme.colors.dark
    // Site: `hover:bg-gray-100 dark:hover:bg-[#242424]`, icon `text-gray-600 dark:text-white/60` -> `hover:text-gray-900 dark:hover:text-white/80`, `transition-all duration-200` (cubic-bezier .4,0,.2,1).
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val ease = tween<Color>(200, easing = androidx.compose.animation.core.CubicBezierEasing(0.4f, 0f, 0.2f, 1f))
    val hoverBg by animateColorAsState(if (hovered && onClick != null) (if (dark) Color(0xFF242424) else Color(0xFFF3F4F6)) else Color.Transparent, ease)
    val ink by animateColorAsState(if (hovered && onClick != null) (if (dark) Color.White.copy(alpha = 0.8f) else Color(0xFF111827)) else s.railIcon, ease)
    Box(Modifier.size(size).hoverable(source), contentAlignment = Alignment.Center) {
        // Clip only the hit/background layer so the badge can overhang the corner.
        Box(Modifier.matchParentSize().clip(RoundedCornerShape(WsRadius.Default)).then(if (active) Modifier.background(WsTheme.colors.navActiveBg) else Modifier.background(hoverBg)).then(if (onClick != null) Modifier.tapNoRipple(onClick) else Modifier))
        if (content != null) content() else LucideIcon(icon, iconSize, ink)
        badge()
    }
}

/** Landscape, signed in: the site's desktop design with the 60px right rail. */
@Composable
fun SignedInDesktop(
    width: Dp,
    area: DockArea,
    account: AccountUi,
    services: AppServices,
) {
    val topInset = area.top; val startInset = area.start
    val c = WsTheme.colors
    val s = WsTheme.signedIn
    var menuOpenUnused by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(0) }
    val home = rememberHomeFeed(services, mobile = false)
    val postScope = androidx.compose.runtime.rememberCoroutineScope()
    val posts = remember(services) { FeedPostsState(services, postScope) }
    androidx.compose.runtime.LaunchedEffect(tab) { if (tab == 1) posts.loadMore() }
    androidx.compose.runtime.LaunchedEffect(services) { services.refreshUnread(); services.loadPlan(); services.refreshRewards() }
    val listState = rememberLazyListState()
    LoadMoreOnEnd(listState, home.feed)
    LoadMorePostsOnEnd(listState, posts, enabled = tab == 1)
    val mainWidth = area.width
    // grid-template-columns: repeat(auto-fill, minmax(300px, 1fr)), gap 16, inside a 1264px-max box
    val contentWidth = minOf(1264.dp, mainWidth - 32.dp)
    val columns = ((contentWidth + 16.dp) / 316.dp).toInt().coerceAtLeast(1)
    // Built here (not inside the LazyColumn's content lambda) so every page that lands hands the list new content; reading it only inside the lambda left the grid empty after a layout switch.
    val gridRows = home.feed.items.chunked(columns)
    val searchMax = when {
        width >= 1024.dp -> 450.dp
        width >= 768.dp -> 400.dp
        else -> 350.dp
    }

    @Composable fun FeedHeader() { Column(Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp), contentAlignment = Alignment.TopCenter) {
                        Column(Modifier.widthIn(max = 1280.dp).fillMaxWidth()) {
                            // Header
                            Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                                Row(Modifier.fillMaxWidth().height(57.dp), verticalAlignment = Alignment.CenterVertically) {
                                    BrandLockup()
                                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                        SearchPill(Modifier.widthIn(max = searchMax).fillMaxWidth(), value = home.query, onValueChange = home::typed)
                                    }
                                    val uri = androidx.compose.ui.platform.LocalUriHandler.current
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        // The site's header links (target=_blank): each opens in the system browser. Padding makes the tap area bigger than the glyph.
                                        Box(Modifier.tapNoRipple { uri.openUri("https://www.reddit.com/r/websim") }.padding(4.dp)) { Image(painterResource(Res.drawable.reddit_icon), null, Modifier.size(20.dp)) }
                                        Box(Modifier.tapNoRipple { uri.openUri("https://twitter.com/websim_ai") }.padding(4.dp)) { Image(painterResource(Res.drawable.twitter_icon), null, Modifier.size(20.dp)) }
                                        Box(Modifier.tapNoRipple { uri.openUri("https://discord.gg/E45DduwuG7") }.padding(4.dp), contentAlignment = Alignment.Center) { Image(painterResource(Res.drawable.discord_icon), null, Modifier.width(20.dp).height(15.dp)) }
                                        BasicText("|", modifier = Modifier.padding(horizontal = 4.dp), style = wsText(16f, 24f, 400, c.placeholder))
                                        // Blog: light mode turns blue-500 on hover (the site's dark mode has no hover change).
                                        val blogHover = dev.segually.websim.ui.components.rememberSiteHover()
                                        BasicText("Blog", modifier = Modifier.siteHover(blogHover).tapNoRipple { uri.openUri("https://websim.com/blog") }.padding(horizontal = 4.dp, vertical = 6.dp), style = wsText(14f, 20f, 400, if (c.dark) s.blog else blogHover.color(s.blog, Color(0xFF3B82F6))))
                                        Spacer(Modifier.width(0.dp))
                                        CreateButton(onClick = { postScope.launch { services.startBuilder() } })
                                    }
                                }
                            }
                        }
                    }
                    // site: the header's bottom border runs the full width of the page column, outside the 1280px box
                    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(1.dp).background(c.divider))
                    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp), contentAlignment = Alignment.TopCenter) {
                        Column(Modifier.widthIn(max = 1280.dp).fillMaxWidth()) {
                            Spacer(Modifier.height(12.dp))
                            Box(Modifier.padding(horizontal = 8.dp)) { SegmentedControl(tab, { tab = it }, desktop = true) }
                            if (tab == 0) Spacer(Modifier.height(16.dp))
                            if (tab == 0) {
                                Row(Modifier.padding(horizontal = 8.dp).fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    FeedChips.forEachIndexed { i, ch -> if (i == FeedTab.Top.ordinal) dev.segually.websim.ui.components.TopChip(!home.searching && i == home.tab, home.range) { home.selectTop(it) } else FilterChip(ch, selected = !home.searching && i == home.tab, live = i == FeedTab.Multiplayer.ordinal) { home.selectTab(i) } }
                                }
                                Spacer(Modifier.height(16.dp))
                            }
                        }
                    }
                } }
    val swipe = dev.segually.websim.data.DevSettings.feedStyle == "swipe" && tab == 0 && !home.searching
    Box(Modifier.fillMaxSize().background(c.page)) {
        Row(Modifier.fillMaxSize()) {
            androidx.compose.runtime.CompositionLocalProvider(dev.segually.websim.ui.components.LocalHoverFrozen provides listState.isScrollInProgress) {
            // Re-created once when the first page lands: a list first measured empty (e.g. just after the layout switched from the phone one) kept showing nothing until the window was resized.
            androidx.compose.runtime.key(gridRows.isEmpty()) {
            if (swipe) Column(Modifier.weight(1f).fillMaxHeight().padding(start = startInset, top = topInset)) {
                FeedHeader()
                SwipeFeed(home.feed, services, Modifier.weight(1f).fillMaxWidth())
            } else LazyColumn(Modifier.weight(1f).fillMaxHeight().padding(start = startInset, top = topInset), state = listState) {
                item { FeedHeader() }
                if (tab == 1) feedPostItems(posts, services, mobile = false, account = account, sidePad = maxOf(16.dp, (mainWidth - startInset - 744.dp) / 2))
                else items(gridRows, key = { row -> row.first().project!!.id }) { row ->
                    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp), contentAlignment = Alignment.TopCenter) {
                        Row(Modifier.widthIn(max = 1280.dp).fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            row.forEach { e ->
                                dev.segually.websim.ui.components.FeedCard(e, services, Modifier.tapNoRipple { services.openProject = e }.fillMaxWidth().aspectRatio(16 / 9f), Modifier.weight(1f))
                            }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                if (tab == 0) item { FeedFooter(home.feed, home.searching, onRetry = home::retry, columns = columns, gap = 16.dp, sidePad = 16.dp) }
            }
            }
            }
        }

    }
}

/**
 * The site's rail, on any edge of the window. Drag its empty space to another edge (like the Windows taskbar); [onDrag]
 * gets the pointer's window position while dragging and null when it is let go.
 */
@Composable
fun DesktopRail(
    services: AppServices, account: AccountUi, edge: RailEdge,
    topInset: Dp, bottomInset: Dp, startInset: Dp, endInset: Dp,
    onDrag: (androidx.compose.ui.geometry.Offset?) -> Unit,
) {
    val s = WsTheme.signedIn
    val vertical = edge.vertical
    val postScope = androidx.compose.runtime.rememberCoroutineScope()
    var handleOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val handle = Modifier
        .onGloballyPositioned { handleOrigin = it.positionInRoot() }
        .pointerInput(edge) {
            detectDragGestures(
                onDragStart = { onDrag(handleOrigin + it) },
                onDragEnd = { onDrag(null) }, onDragCancel = { onDrag(null) },
                onDrag = { change, _ -> change.consume(); onDrag(handleOrigin + change.position) },
            )
        }
    val box = when (edge) {
        RailEdge.Right -> Modifier.width(RailThickness + endInset).fillMaxHeight()
        RailEdge.Left -> Modifier.width(RailThickness + startInset).fillMaxHeight()
        RailEdge.Top -> Modifier.height(RailThickness + topInset).fillMaxWidth()
        RailEdge.Bottom -> Modifier.height(RailThickness + bottomInset).fillMaxWidth()
    }
    @Composable fun Gap(d: Dp) = Spacer(if (vertical) Modifier.height(d) else Modifier.width(d))
    val first: @Composable () -> Unit = {
        val logoSrc = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        val logoScale by androidx.compose.animation.core.animateFloatAsState(if (logoSrc.collectIsHoveredAsState().value) 1.05f else 1f, tween(200, easing = androidx.compose.animation.core.CubicBezierEasing(0.4f, 0f, 0.2f, 1f))) // site: hover:scale-105 duration-200
        Box(Modifier.size(48.dp).graphicsLayer { scaleX = logoScale; scaleY = logoScale }.hoverable(logoSrc).tapNoRipple { services.goHome(); DesktopDock.closeAll() }.padding(4.dp)) {
            Image(painterResource(Res.drawable.swirl), null, Modifier.fillMaxSize().clip(CircleShape))
        }
        Gap(8.dp) // site (measured live): 8 between the logo and the bell
        RailButton(Lucide.Bell, onClick = { DesktopDock.toggle(PanelKind.Notifications) }, active = DesktopDock.isShown(PanelKind.Notifications), badge = { services.unreadLabel?.let { CountBadge(it, 18.dp, Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-1).dp)) } })
        RailButton(Lucide.Heart, onClick = { DesktopDock.toggle(PanelKind.Likes) }, active = DesktopDock.isShown(PanelKind.Likes))
        RailButton(Lucide.Folder, onClick = { DesktopDock.toggle(PanelKind.Projects) }, active = DesktopDock.isShown(PanelKind.Projects))
        RailButton(Lucide.Plus, size = 48.dp, iconSize = 24.dp, onClick = { postScope.launch { services.startBuilder() } })
        services.openProject?.let { ProjectToolsRail(it, services) }
        PinnedRail(services)
    }
    val last: @Composable () -> Unit = {
        RailButton(Lucide.Bell, onClick = { services.openPage = "credits" }, active = services.openPage == "credits", badge = { if (services.hasClaimable) CountBadge(null, 8.dp, Modifier.align(Alignment.TopEnd)) }, content = { LucideIcon(WsIcons.Credits, 20.dp, s.railIcon) })
        RailButton(Lucide.MessageSquare, onClick = { services.feedbackOpen = true })
        RailButton(Lucide.PanelRightOpen, onClick = { DesktopDock.toggleAny() }, active = DesktopDock.anyOpen)
        val pv = dev.segually.websim.ui.components.rememberSiteHover(0)
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(4.8.dp)).siteHover(pv).background(pv.color(Color.Transparent, if (WsTheme.colors.dark) Color(0xFF262626) else Color(0xFFF3F4F6))).tapNoRipple { services.profileMenuOpen = !services.profileMenuOpen }.padding(8.dp)) { ProfileAvatar(account.avatar, 32.dp) } // site: rounded-lg hover:bg-gray-100 dark:hover:bg-neutral-800
    }
    val line = @Composable { Box((if (vertical) Modifier.width(1.dp).fillMaxHeight() else Modifier.height(1.dp).fillMaxWidth()).background(s.railBorder)) }
    @Composable fun RowScope.vBody() = Column(
        Modifier.weight(1f).fillMaxHeight().padding(top = 8.dp + topInset, bottom = 5.dp + bottomInset, end = if (edge == RailEdge.Right) endInset else 0.dp, start = if (edge == RailEdge.Left) startInset else 0.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        RailStack { first() }
        Box(handle.weight(1f).fillMaxWidth())
        RailStack { last() }
    }
    @Composable fun ColumnScope.hBody() = Row(
        Modifier.weight(1f).fillMaxWidth().padding(start = 8.dp + startInset, end = 8.dp + endInset, top = if (edge == RailEdge.Top) topInset else 0.dp, bottom = if (edge == RailEdge.Bottom) bottomInset else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RailStack { first() }
        Box(handle.weight(1f).fillMaxHeight())
        RailStack { last() }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalRailVertical provides vertical) {
        when (edge) {
            RailEdge.Right -> Row(box.background(s.railBg)) { line(); vBody() }
            RailEdge.Left -> Row(box.background(s.railBg)) { vBody(); line() }
            RailEdge.Top -> Column(box.background(s.railBg)) { hBody(); line() }
            RailEdge.Bottom -> Column(box.background(s.railBg)) { line(); hBody() }
        }
    }
}

@Composable
private fun NavButton(icon: ImageVector, active: Boolean, onClick: (() -> Unit)? = null, badge: @Composable BoxScope.() -> Unit = {}) {
    val c = WsTheme.colors
    Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().clip(RoundedCornerShape(WsRadius.Default)).then(if (active) Modifier.background(c.navActiveBg) else Modifier).then(if (onClick != null) Modifier.tapNoRipple(onClick) else Modifier))
        LucideIcon(icon, 28.dp, if (active) c.navActiveIcon else c.navIcon, strokeWidth = 1.5f)
        badge()
    }
}

/** Portrait, signed in: the site's mobile design with the five-item bottom bar. */
@Composable
fun SignedInMobile(
    width: Dp,
    topInset: Dp,
    bottomInset: Dp,
    account: AccountUi,
    services: AppServices,
) {
    val c = WsTheme.colors
    val s = WsTheme.signedIn
    var menuOpenUnused by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(0) }
    var searchOpen by remember { mutableStateOf(false) }
    var mobileTab by remember { mutableStateOf<PanelKind?>(null) }
    
    fun open(k: PanelKind?) { mobileTab = k; if (k != null) services.profileMenuOpen = false }
    val home = rememberHomeFeed(services, mobile = true)
    val postScope = androidx.compose.runtime.rememberCoroutineScope()
    val posts = remember(services) { FeedPostsState(services, postScope) }
    androidx.compose.runtime.LaunchedEffect(tab) { if (tab == 1) posts.loadMore() }
    androidx.compose.runtime.LaunchedEffect(services) { services.refreshUnread(); services.loadPlan(); services.refreshRewards() }
    val listState = rememberLazyListState()
    LoadMoreOnEnd(listState, home.feed)
    LoadMorePostsOnEnd(listState, posts, enabled = tab == 1)

    @Composable fun MobileHeader() {
                    Column(Modifier.fillMaxWidth().background(c.header).padding(top = topInset)) {
                        if (searchOpen) {
                            MobileSearchBar(home.query, home::typed, onCancel = { searchOpen = false; home.typed("") })
                        } else {
                            // site: the Home/Feed pill is centred on the screen, not between the wordmark and the search button
                            Box(Modifier.fillMaxWidth().height(52.2.dp).padding(start = 14.dp, end = 12.dp, top = 5.dp)) {
                                Box(Modifier.align(Alignment.CenterStart)) { Wordmark(24f, 36f, 0.1f, c.headerWordmark) }
                                Box(Modifier.align(Alignment.Center)) { SegmentedControl(tab, { tab = it }, desktop = false) }
                                Box(
                                    Modifier.align(Alignment.CenterEnd).size(36.dp).clip(CircleShape).background(c.searchBg).border(1.dp, c.searchBorder, CircleShape).tapNoRipple { searchOpen = true },
                                    contentAlignment = Alignment.Center,
                                ) { LucideIcon(Lucide.Search, 16.dp, c.muted) }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.fillMaxWidth().height(1.dp).background(c.divider))
                    }
                }
    @Composable fun MobileChips() {
                    Row(Modifier.padding(top = 8.dp, bottom = 12.dp).fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FeedChips.forEachIndexed { i, ch -> if (i == FeedTab.Top.ordinal) dev.segually.websim.ui.components.TopChip(!home.searching && i == home.tab, home.range) { home.selectTop(it) } else FilterChip(ch, selected = !home.searching && i == home.tab, live = i == FeedTab.Multiplayer.ordinal) { home.selectTab(i) } }
                    }
                }
    val swipe = dev.segually.websim.data.DevSettings.feedStyle == "swipe" && tab == 0 && !home.searching
    Box(Modifier.fillMaxSize().background(c.page)) {
        Column(Modifier.fillMaxSize()) {
            if (mobileTab != null) Box(Modifier.weight(1f).fillMaxWidth().padding(top = topInset)) {
                when (mobileTab) {
                    PanelKind.Notifications -> NotificationsPanel(services, onClose = { open(null) }, mobile = true)
                    PanelKind.Projects -> ProjectsPanel(services, mobile = true)
                    else -> {}
                }
            } else if (swipe) Column(Modifier.weight(1f).fillMaxWidth()) {
                MobileHeader(); MobileChips()
                SwipeFeed(home.feed, services, Modifier.weight(1f).fillMaxWidth())
            } else LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState) {
                item { MobileHeader() }
                if (tab == 1) feedPostItems(posts, services, mobile = true, account = account, sidePad = 8.dp)
                else item { MobileChips() }
                if (tab == 0) items(home.feed.items.chunked(2), key = { row -> row.first().project!!.id }) { row ->
                    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { e ->
                            Column(Modifier.weight(1f)) {
                                ProjectCardThumb(e, services.images, Modifier.tapNoRipple { services.openProject = e }.fillMaxWidth().aspectRatio(4 / 3f))
                                RealCaption(e, services.images, compact = true, modifier = Modifier.tapNoRipple { services.openProject = e })
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                if (tab == 0) item { FeedFooter(home.feed, home.searching, onRetry = home::retry, columns = 2, gap = 10.dp, sidePad = 8.dp) }
            }
            Column(Modifier.fillMaxWidth().background(c.navBg)) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.navBorder))
                Row(Modifier.fillMaxWidth().height(56.dp), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
                    NavButton(Lucide.House, active = mobileTab == null, onClick = { open(null) })
                    NavButton(Lucide.Folder, active = mobileTab == PanelKind.Projects, onClick = { open(PanelKind.Projects) })
                    NavButton(Lucide.SquarePlus, active = false, onClick = { postScope.launch { services.startBuilder() } })
                    NavButton(Lucide.Bell, active = mobileTab == PanelKind.Notifications, onClick = { open(PanelKind.Notifications) }, badge = { services.unreadLabel?.let { CountBadge(it, 16.dp, Modifier.align(Alignment.TopEnd).offset(x = (-8).dp, y = 8.dp)) } })
                    Box(Modifier.size(56.dp).tapNoRipple { services.profileMenuOpen = !services.profileMenuOpen }, contentAlignment = Alignment.Center) {
                        ProfileAvatar(account.avatar, 32.dp)
                        if (services.hasClaimable) CountBadge(null, 8.dp, Modifier.align(Alignment.TopEnd).offset(x = (-10).dp, y = 10.dp))
                    }
                }
                Spacer(Modifier.height(bottomInset))
            }
        }
    }
}


@Composable
private fun FeedFooter(feed: dev.segually.websim.data.PagedFeed, searching: Boolean, onRetry: () -> Unit, columns: Int, gap: androidx.compose.ui.unit.Dp, sidePad: androidx.compose.ui.unit.Dp) {
    val c = WsTheme.colors
    val err = feed.error
    if (err == null && feed.loading) {
        // Placeholder cards, laid out like the grid, while a page is on its way (a whole screenful for the first one).
        Box(Modifier.fillMaxWidth().padding(horizontal = sidePad), contentAlignment = Alignment.TopCenter) {
            dev.segually.websim.ui.components.ProjectGridSkeleton(columns, rows = if (feed.items.isEmpty()) 3 else 1, gap = gap, modifier = Modifier.widthIn(max = 1280.dp).padding(bottom = 16.dp))
        }
    } else if (err != null) {
        Column(Modifier.fillMaxWidth().padding(16.dp).tapNoRipple(onRetry), horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText(if (searching) "Search error: $err" else err, style = wsText(14f, 20f, 400, c.muted))
        }
    } else if (searching && !feed.loading && feed.items.isEmpty()) {
        Column(Modifier.fillMaxWidth().padding(vertical = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText("No results found", style = wsText(20f, 28f, 600, c.muted))
            BasicText("Try adjusting your search query", modifier = Modifier.padding(top = 4.dp), style = wsText(14f, 20f, 400, c.muted))
        }
    }
}

/** The mobile header while searching: the field with a blue ring, and Cancel. */
@Composable
private fun MobileSearchBar(value: String, onChange: (String) -> Unit, onCancel: () -> Unit) {
    val c = WsTheme.colors
    val s = WsTheme.signedIn
    val focus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 2.dp).height(42.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).height(42.dp).clip(CircleShape).background(c.searchBg).border(1.dp, androidx.compose.ui.graphics.Color(0xFF60A5FA).copy(alpha = 0.7f), CircleShape).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            LucideIcon(Lucide.Search, 15.dp, c.muted)
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                androidx.compose.foundation.text.BasicTextField(
                    value = value, onValueChange = onChange, singleLine = true,
                    textStyle = wsText(16f, 24f), cursorBrush = androidx.compose.ui.graphics.SolidColor(c.text),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                if (value.isEmpty()) BasicText("Search...", style = wsText(16f, 24f, color = c.placeholder))
            }
        }
        BasicText("Cancel", modifier = Modifier.tapNoRipple(onCancel), style = wsText(14f, 20f, 600, if (c.dark) androidx.compose.ui.graphics.Color(0xFF60A5FA) else androidx.compose.ui.graphics.Color(0xFF2563EB)))
    }
}


/** The profile menu and Feedback dialog, drawn above every page (project, builder, profile, site pages) so the rail's avatar and feedback buttons always respond. */
@Composable
fun ProfileOverlay(services: AppServices, account: AccountUi, mobile: Boolean, endInset: Dp, bottomInset: Dp, startInset: Dp = 0.dp, topInset: Dp = 0.dp) {
    val origin = if (mobile) androidx.compose.ui.graphics.TransformOrigin(1f, 1f) else when (DesktopDock.railEdge) { RailEdge.Left -> androidx.compose.ui.graphics.TransformOrigin(0f, 1f); RailEdge.Top -> androidx.compose.ui.graphics.TransformOrigin(1f, 0f); else -> androidx.compose.ui.graphics.TransformOrigin(1f, 1f) }
    // in portrait the menu sits over the embedded project, which paints above Compose
    // On desktop the menu opens over the page only when the swipe feed has a project running there.
    dev.segually.websim.platform.ProjectOverlay.Cover(services.profileMenuOpen && (mobile || dev.segually.websim.data.DevSettings.feedStyle == "swipe"))
    androidx.compose.animation.AnimatedVisibility(services.profileMenuOpen, Modifier.fillMaxSize(), enter = androidx.compose.animation.fadeIn(tween(150)) + androidx.compose.animation.scaleIn(tween(150, easing = dev.segually.websim.ui.components.SiteEase), initialScale = 0.95f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 1f)), exit = androidx.compose.animation.fadeOut(tween(120)) + androidx.compose.animation.scaleOut(tween(120), targetScale = 0.95f, transformOrigin = origin)) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().tapNoRipple { services.profileMenuOpen = false })
            ProfileMenu(
                account.username, account.avatar, mobile = mobile,
                onLogout = { services.profileMenuOpen = false; account.onLogout() },
                onFeedback = { services.profileMenuOpen = false; services.feedbackOpen = true },
                onProfile = { services.profileMenuOpen = false; services.openProfileOf(account.username) },
                onEntry = { services.profileMenuOpen = false; services.userName = account.username; services.userAvatarBitmap = account.avatar; services.openPage = when (it) { "Creator Dashboard" -> "creator"; "Upgrade Plan", "Manage Plan" -> "plan"; "Settings" -> "settings"; "Credits" -> "credits"; else -> null } },
                plan = services.plan, planCancels = services.planCancels,
                modifier = if (mobile) Modifier.align(Alignment.BottomEnd).padding(end = 13.dp, bottom = 68.dp + bottomInset)
                else Modifier.align(DesktopDock.menuAlignment()).padding(DesktopDock.menuPadding(RailThickness, endInset, startInset, topInset, bottomInset)),
            )
        }
    }
    if (services.feedbackOpen) FeedbackDialog(services, mobile = mobile, onDismiss = { services.feedbackOpen = false })
}
