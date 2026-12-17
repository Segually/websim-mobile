package dev.segually.websim.ui.screens

import androidx.compose.runtime.produceState
import dev.segually.websim.ui.components.popIn
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.EllipsisVertical
import com.composables.icons.lucide.Hammer
import com.composables.icons.lucide.History
import com.composables.icons.lucide.Info
import com.composables.icons.lucide.LayoutGrid
import com.composables.icons.lucide.ChevronUp
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.Upload
import com.composables.icons.lucide.Folder
import com.composables.icons.lucide.List
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MessageSquare
import com.composables.icons.lucide.Monitor
import com.composables.icons.lucide.Paperclip
import com.composables.icons.lucide.Settings
import com.composables.icons.lucide.SquareTerminal
import dev.segually.websim.data.AppServices
import dev.segually.websim.data.BuilderChat
import dev.segually.websim.data.BuilderInfo
import dev.segually.websim.data.ChatMsg
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.WsIcons
import dev.segually.websim.ui.components.tapNoRipple
import dev.segually.websim.ui.components.enterToSubmit

/**
 * The site's project editor, reached from Create, Remix and Edit: the Build chat talking to the agent over the
 * builder websocket, plus History and the file list. The live preview (running the project) is not in the app yet.
 */
@Composable
fun BuilderPage(info: BuilderInfo, services: AppServices, landscape: Boolean, topInset: Dp, bottomInset: Dp, onClose: () -> Unit) {
    val c = WsTheme.colors
    val scope = rememberCoroutineScope()
    val chat = remember(info) { services.builderChat(info) }
    LaunchedEffect(chat) { services.ensureProject(info.projectId); services.projectCache[info.projectId]?.project?.currentVersion?.let { chat.adopt(it) } }
    FollowSavedRevisions(chat, services)
    var tab by remember { mutableStateOf("build") }
    var refresh by remember { mutableStateOf(0) }
    var more by remember { mutableStateOf(false) }
    val bg = if (c.dark) Color(0xFF09090B) else Color(0xFFF4F4F5)
    Column(Modifier.fillMaxSize().background(bg).padding(top = topInset).windowInsetsPadding(WindowInsets(bottom = bottomInset).union(WindowInsets.ime))) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (landscape && LocalInDock.current) {
                // The chat is a panel of the dock, so it can be docked, tabbed with the others or floated.
                RegisterPanel(PanelKind.Builder) { Box(Modifier.fillMaxSize().background(bg)) { BuilderPanel(chat, services, tab) { tab = it } } }
                LaunchedEffect(Unit) { DesktopDock.showBuilder() }
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { PreviewPlaceholder(chat, services, refresh = refresh) }
            } else if (landscape) Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { PreviewPlaceholder(chat, services, refresh = refresh) }
                Box(Modifier.width(400.dp).fillMaxHeight().border(1.dp, if (c.dark) Color(0xFF262626) else Color(0xFFE5E7EB))) { BuilderPanel(chat, services, tab) { tab = it } }
            } else {
                // The running preview stays composed (moved out of sight) while another tab shows, so coming back to it doesn't load the project again.
                PreviewPlaceholder(chat, services, visible = tab == "preview", refresh = refresh)
                when (tab) {
                    "preview" -> {}
                    "assets" -> AssetsPane(chat, services)
                    "comments" -> BuilderComments(chat, services)
                    "settings" -> ProjectSettingsPane(chat, services, onClose)
                    "database" -> ProjectDatabasePane(chat.info.projectId, services.projectCache[chat.info.projectId]?.project?.title, services, onClose = { tab = "build" })
                    else -> BuilderPanel(chat, services, tab) { tab = it }
                }
            }
        }
        if (!landscape) Row(Modifier.fillMaxWidth().height(56.dp).border(1.dp, if (c.dark) Color(0xFF262626) else Color(0xFFE5E7EB)).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
            val ink = if (c.dark) Color(0xFFD4D4D8) else Color(0xFF4B5563)
            @Composable fun Tab(on: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
                val tabBg by androidx.compose.animation.animateColorAsState(if (on) (if (c.dark) Color(0xFF3F3F46) else Color(0xFFD4D4D8)) else Color.Transparent, tween(150, easing = dev.segually.websim.ui.components.SiteEase))
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(tabBg).tapNoRipple(onClick), contentAlignment = Alignment.Center) { content() }
            }
            Tab(false, onClose) { LucideIcon(Lucide.ArrowLeft, 20.dp, ink) }
            Tab(tab == "preview", { tab = "preview" }) { LucideIcon(Lucide.Monitor, 20.dp, ink) }
            Tab(tab == "build" || tab == "history", { tab = "build" }) { LucideIcon(Lucide.Hammer, 20.dp, ink) }
            Tab(tab == "assets", { tab = "assets" }) { LucideIcon(Lucide.LayoutGrid, 20.dp, ink) }
            Tab(tab == "comments", { tab = "comments" }) { LucideIcon(Lucide.MessageSquare, 20.dp, ink) }
            Tab(tab == "settings", { tab = "settings" }) { LucideIcon(Lucide.Settings, 20.dp, ink) }
            // The site's "More" menu (its Code, Agents and Notifications entries have no page in the app yet).
            Box {
                Tab(more || tab == "database", { more = true }) { LucideIcon(Lucide.EllipsisVertical, 20.dp, ink) }
                if (more) dev.segually.websim.ui.components.AnchoredPopup(dev.segually.websim.ui.components.MenuSide.End, { more = false }) {
                    Column(Modifier.popIn().width(180.dp).clip(RoundedCornerShape(8.dp)).background(if (c.dark) Color(0xFF262626) else Color.White).border(1.dp, if (c.dark) Color(0xFF3F3F46) else Color(0xFFE5E7EB), RoundedCornerShape(8.dp)).padding(vertical = 4.dp)) {
                        @Composable fun Item(label: String, onClick: () -> Unit) = BasicText(label, modifier = Modifier.fillMaxWidth().tapNoRipple(onClick).padding(horizontal = 12.dp, vertical = 10.dp), style = wsText(14f, 20f, 400, c.text))
                        Item("Database") { more = false; tab = "database" }
                        Item("Refresh") { more = false; refresh++; tab = "preview" }
                    }
                }
            }
        }
    }
}

/** The site's builder takeover: with the build session ready, the project's frame shows the sandbox's own preview (`preview_url`, `?r=<nonce>`). */
internal fun BuilderChat.livePreview(): dev.segually.websim.data.LivePreview? =
    info.previewUrl?.takeIf { takesOver }?.let { dev.segually.websim.data.LivePreview(dev.segually.websim.platform.PreviewSpec(it, previewNonce, info.projectId, info.version, info.previewToken), this) }

/**
 * The open project page follows the build: each autosaved revision (`save_status` moves chat.version), or an update from elsewhere
 * (`project_updated`), becomes the selected revision, and once the turn has ended and the new revision's row exists (with its
 * screenshot) the page is settled and polling stops.
 */
@Composable
internal fun FollowSavedRevisions(chat: BuilderChat, services: AppServices) {
    LaunchedEffect(chat.version, chat.busy) {
        val pid = chat.info.projectId
        var tries = 0
        while (tries++ < 8) {
            val row = runCatching { services.api.revisions(pid) }.getOrNull()?.firstOrNull { it.version == chat.version }
            if (row != null) {
                services.openProject?.takeIf { it.project?.id == pid }?.let { open ->
                    if (open.revision?.version != row.version || (open.revision?.currentScreenshotUrl == null && row.screenshot != null)) services.openProject = open.copy(revision = dev.segually.websim.data.ApiRevision(row.version, row.screenshot ?: open.revision?.currentScreenshotUrl))
                }
                if (!chat.busy && row.screenshot != null) break
            }
            if (!chat.busy && row != null && tries >= 3) break
            kotlinx.coroutines.delay(if (chat.busy) 4000 else 2000)
        }
    }
}

@Composable
private fun PreviewPlaceholder(chat: BuilderChat, services: AppServices, visible: Boolean = true, refresh: Int = 0) {
    val c = WsTheme.colors
    val empty = chat.messages.none { it is ChatMsg.Tool }
    // The build's preview is the project itself, running at the chat's current version: each autosaved revision reloads it.
    val entry = services.projectCache[chat.info.projectId]
    if (!empty && entry?.project != null && services.api.platform.projectRuntime != null) {
        // Out of sight, the player keeps its place and size (the project isn't resized or reloaded) but is moved off-screen; a native browser surface also steps aside.
        if (!visible) dev.segually.websim.platform.ProjectOverlay.Cover()
        androidx.compose.runtime.key(refresh) {
            Box(if (visible) Modifier.fillMaxSize() else Modifier.fillMaxSize().offset(x = 20000.dp)) {
                ProjectPlayer(entry.copy(revision = dev.segually.websim.data.ApiRevision(chat.version, null)), services, Modifier.fillMaxSize(), androidx.compose.ui.layout.ContentScale.Fit, chat.livePreview())
            }
        }
        return
    }
    if (!visible) return
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        BasicText(if (empty) "Nothing here yet — ask the agent to build something." else "The live preview isn't available in the app yet.", modifier = Modifier.padding(32.dp), style = wsText(16f, 24f, 400, c.muted).copy(textAlign = TextAlign.Center))
    }
}

@Composable
internal fun BuilderPanel(chat: BuilderChat, services: AppServices, tab: String, setTab: (String) -> Unit) {
    val c = WsTheme.colors
    val grey = if (c.dark) Color(0xFFA1A1AA) else Color(0xFF6B7280)
    val line = if (c.dark) Color(0xFF3F3F46) else Color(0xFFD4D4D8)
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.clip(RoundedCornerShape(10.dp)).background(if (c.dark) Color(0x12FFFFFF) else Color(0x99E5E7EB)).border(1.dp, line, RoundedCornerShape(10.dp)).padding(2.dp)) {
                @Composable fun Seg(label: String, id: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
                    val on = tab == id || (id == "build" && tab != "history")
                    val segBg by androidx.compose.animation.animateColorAsState(if (on) Color(0x263B82F6) else Color(0x003B82F6), tween(150, easing = dev.segually.websim.ui.components.SiteEase))
                    Row(Modifier.clip(RoundedCornerShape(8.dp)).background(segBg).tapNoRipple { setTab(id) }.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LucideIcon(icon, 14.dp, if (on) (if (c.dark) Color(0xFF93C5FD) else Color(0xFF1D4ED8)) else grey)
                        BasicText(label, style = wsText(14f, 20f, 500, if (on) (if (c.dark) Color(0xFF93C5FD) else Color(0xFF1D4ED8)) else grey))
                    }
                }
                Seg("Build", "build", Lucide.Hammer); Seg("History", "history", Lucide.History)
            }
            BasicText("v${chat.version}", style = wsText(14f, 20f, 700, c.text))
            val entry = services.projectCache[chat.info.projectId]
            var posted by remember(chat) { mutableStateOf(false) }
            var sheet by remember(chat) { mutableStateOf(false) }
            val everPosted = entry?.project?.let { it.posted || it.lastPostedVersion != null } == true
            val isPosted = posted
            val liveV = entry?.project?.currentVersion
            // only the live version is labelled live; any other revision being viewed carries no label
            val tag = if (liveV != null && chat.version != liveV) "" else if (chat.version > 1 || chat.messages.any { it is ChatMsg.Tool } || everPosted) "live" else "draft"
            if (tag.isNotEmpty()) BasicText(tag, style = wsText(12f, 16f, 400, grey))
            Box(Modifier.weight(1f))
            val canPost = !isPosted && chat.version > 1
            BasicText(if (isPosted) "Posted" else if (everPosted) "Post update" else "Post", modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (canPost) Color(0xFF3B82F6) else Color(0xFF93C5FD)).tapNoRipple { if (canPost) sheet = true }.padding(horizontal = 14.dp, vertical = 8.dp), style = wsText(14f, 20f, 500, Color.White))
            if (sheet) PostSheet(chat, services, onDone = { posted = true; sheet = false }, onDismiss = { sheet = false })
        }
        androidx.compose.animation.Crossfade(tab == "history", Modifier.weight(1f).fillMaxWidth(), animationSpec = tween(150, easing = dev.segually.websim.ui.components.SiteEase)) { history ->
            if (history) Column(Modifier.fillMaxSize()) { Box(Modifier.weight(1f).fillMaxWidth()) { HistoryPane(chat, services, setTab) }; ChatComposer(chat, services) } else Column(Modifier.fillMaxSize()) { ChatPane(chat, services) }
        }
    }
}

@Composable
private fun PostSheet(chat: BuilderChat, services: AppServices, onDone: () -> Unit, onDismiss: () -> Unit) {
    val c = WsTheme.colors
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val grey = if (c.dark) Color(0xFFA1A1AA) else Color(0xFF6B7280)
    val line = if (c.dark) Color(0xFF3F3F46) else Color(0xFFD4D4D8)
    androidx.compose.ui.window.Popup(alignment = Alignment.BottomCenter, onDismissRequest = onDismiss, properties = androidx.compose.ui.window.PopupProperties(focusable = true)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)).tapNoRipple(onDismiss), contentAlignment = Alignment.BottomCenter) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)).background(if (c.dark) Color(0xFF171717) else Color.White).tapNoRipple {}.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        BasicText("Post project", style = wsText(18f, 28f, 600, c.titleStrong))
                        BasicText("Share your project with the internet and earn credits", style = wsText(14f, 20f, 400, grey))
                    }
                    BasicText(if (busy) "…" else "Publish", modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF0A84FF)).tapNoRipple {
                        if (busy) return@tapNoRipple
                        busy = true
                        scope.launch {
                            runCatching {
                                val rev = services.api.revisions(chat.info.projectId).firstOrNull { it.version == chat.version } ?: error("no revision")
                                services.api.publishProject(chat.info.projectId, text.trim(), rev.id, rev.version)
                            }.onSuccess { services.ensureProject(chat.info.projectId, force = true); onDone() }.onFailure { services.showToast("Couldn't post this project") }
                            busy = false
                        }
                    }.padding(horizontal = 18.dp, vertical = 12.dp), style = wsText(16f, 24f, 500, Color.White))
                }
                Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(6.dp)).border(1.dp, line, RoundedCornerShape(6.dp)).padding(10.dp)) {
                    if (text.isEmpty()) BasicText("Write your post…", style = wsText(16f, 24f, 400, c.placeholder))
                    BasicTextField(text, { text = it }, textStyle = wsText(16f, 24f, 400, c.text), cursorBrush = SolidColor(c.text), modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
private fun ChatPane(chat: BuilderChat, services: AppServices) {
    val c = WsTheme.colors
    val grey = if (c.dark) Color(0xFFA1A1AA) else Color(0xFF6B7280)
    val line = if (c.dark) Color(0xFF3F3F46) else Color(0xFFE5E7EB)
    val list = rememberLazyListState()
    // Follows the newest message while the reader is at the bottom; once they drag the chat away from it, it stays where they put it
    // (a build streams updates for minutes, and snapping back down on each one made the chat impossible to scroll).
    var follow by remember { mutableStateOf(true) }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    // True while any finger is down on the chat. Streamed updates must not scroll programmatically in that window: a snap between
    // touch-down and the drag starting steals the gesture, which is what made slow scrolls fail (observes only, never consumes).
    var touching by remember { mutableStateOf(false) }
    LaunchedEffect(list) {
        list.interactionSource.interactions.collect { i ->
            when (i) {
                is androidx.compose.foundation.interaction.DragInteraction.Start -> { follow = false; keyboard?.hide() } // dragging the chat dismisses the keyboard (iOS has no dismiss button)
                is androidx.compose.foundation.interaction.DragInteraction.Stop, is androidx.compose.foundation.interaction.DragInteraction.Cancel -> follow = !list.canScrollForward
            }
        }
    }
    LaunchedEffect(chat.messages.size, chat.messages.lastOrNull(), chat.busy, touching) {
        if (follow && !touching && chat.messages.isNotEmpty() && !list.isScrollInProgress) {
            list.scrollToItem((chat.messages.size + (if (chat.busy) 1 else 0) - 1).coerceAtLeast(0))
            list.scrollBy(1_000_000f)
        }
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (chat.messages.isEmpty()) Column(Modifier.align(Alignment.Center).padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicText(if (chat.connected) "What do you want to make?" else "Connecting…", style = wsText(18f, 28f, 500, c.titleStrong))
                if (chat.connected) BasicText("Describe a site, game, or toy — an agent will build it live in the preview panel.", style = wsText(14f, 20f, 400, grey).copy(textAlign = TextAlign.Center))
            }
            LazyColumn(Modifier.fillMaxSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        touching = e.changes.any { it.pressed }
                    }
                }
            }, state = list, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(chat.messages.size) { i ->
                    when (val m = chat.messages[i]) {
                        is ChatMsg.User -> Box(Modifier.fillMaxWidth().padding(start = 40.dp), contentAlignment = Alignment.CenterEnd) {
                            Column(Modifier.clip(RoundedCornerShape(16.dp)).background(if (c.dark) Color(0xFF262626) else Color(0xFFF3F4F6)).padding(horizontal = 16.dp, vertical = 8.dp)) {
                                if (m.files.isNotEmpty()) Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    m.files.forEach { a ->
                                        val bmp = remember(a) { a.image?.let { runCatching { it.decodeToImageBitmap() }.getOrNull() } }
                                        if (bmp != null) androidx.compose.foundation.Image(bmp, a.name, Modifier.size(64.dp).clip(RoundedCornerShape(6.dp)), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                                        else Row(Modifier.height(32.dp).clip(RoundedCornerShape(6.dp)).background(if (c.dark) Color(0xFF404040) else Color.White.copy(alpha = 0.7f)).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) { LucideIcon(Lucide.Paperclip, 14.dp, grey); BasicText(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 128.dp), style = wsText(12f, 16f, 400, c.text)) }
                                    }
                                }
                                if (m.text.isNotEmpty()) BasicText(m.text, style = wsText(15f, 24f, 400, c.text))
                            }
                        }
                        is ChatMsg.Agent -> dev.segually.websim.ui.components.MarkdownText(m.text, Modifier.fillMaxWidth(), c.text)
                        is ChatMsg.Thought -> {
                            var open by remember(i) { mutableStateOf(false) }
                            Column(Modifier.fillMaxWidth().tapNoRipple { open = !open }) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    BasicText("Thinking", style = wsText(12f, 16f, 500, grey))
                                    LucideIcon(if (open) Lucide.ChevronUp else Lucide.ChevronDown, 12.dp, grey)
                                }
                                if (open) BasicText(m.text.trim(), modifier = Modifier.padding(top = 4.dp), style = wsText(13f, 20f, 400, grey))
                            }
                        }
                        is ChatMsg.Tool -> {
                            var open by remember(m.id) { mutableStateOf(false) }
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(if (c.dark) Color(0x6627272A) else Color(0x66F4F4F5)).border(1.dp, line, RoundedCornerShape(6.dp)).then(if (m.detail.isNotEmpty()) Modifier.tapNoRipple { open = !open } else Modifier).padding(horizontal = 8.dp, vertical = 6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    LucideIcon(Lucide.SquareTerminal, 14.dp, grey)
                                    BasicText(m.title, maxLines = if (open) 6 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), style = wsText(12f, 16f, 400, grey).copy(fontFamily = FontFamily.Monospace))
                                    if (m.status != "completed") BasicText("…", style = wsText(12f, 16f, 400, grey))
                                    if (m.detail.isNotEmpty()) LucideIcon(if (open) Lucide.ChevronUp else Lucide.ChevronDown, 14.dp, grey)
                                }
                                if (open) BasicText(m.detail, modifier = Modifier.padding(top = 6.dp), style = wsText(11f, 16f, 400, c.text).copy(fontFamily = FontFamily.Monospace))
                            }
                        }
                        is ChatMsg.Usage -> if (dev.segually.websim.data.DevSettings.builderCostDebug && m.cost != null) {
                            // Developer setting "builder cost debug" (the site's flag of the same name): provider USD, tokens, cache and requests.
                            val cost = m.cost
                            val parts = listOfNotNull(cost.model, cost.totalTokens?.let { "${dev.segually.websim.data.compactTokens(it)} tokens" }, cost.cachedTokens?.takeIf { it > 0 }?.let { "${dev.segually.websim.data.compactTokens(it)} cached" }, cost.requests?.let { "$it request${if (it == 1) "" else "s"}" })
                            BasicText(dev.segually.websim.data.formatUsd(cost.usd) + " this turn" + if (parts.isEmpty()) "" else " · " + parts.joinToString(" · "), modifier = Modifier.fillMaxWidth(), style = wsText(12f, 16f, 400, grey).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center))
                        } else if (m.credits > 0) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            BasicText("Websim Agent · ${m.credits}", style = wsText(12f, 16f, 400, grey))
                            LucideIcon(WsIcons.Credits, 10.dp, grey)
                            BasicText(" this turn", style = wsText(12f, 16f, 400, grey))
                        }
                        is ChatMsg.Notice -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (c.dark) Color(0x8027272A) else Color(0x80F4F4F5)).border(1.dp, line, RoundedCornerShape(10.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LucideIcon(Lucide.Info, 14.dp, grey); BasicText(m.text, style = wsText(13f, 20f, 400, grey))
                        }
                    }
                }
                if (chat.busy) item {
                    // live activity: the tool the agent is running right now, or that it is working
                    val live = chat.messages.lastOrNull { it is ChatMsg.Tool && it.status != "completed" && it.status != "failed" } as? ChatMsg.Tool
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val pulse by androidx.compose.animation.core.rememberInfiniteTransition().animateFloat(0.3f, 1f, androidx.compose.animation.core.infiniteRepeatable(tween(700), androidx.compose.animation.core.RepeatMode.Reverse))
                        Box(Modifier.size(8.dp).graphicsLayer { alpha = pulse }.clip(CircleShape).background(Color(0xFF3E63DD)))
                        BasicText(live?.title ?: "Working…", maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(12f, 16f, 400, grey))
                    }
                }
            }
        }
        chat.error?.let { BasicText(it, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = wsText(12f, 16f, 400, Color(0xFFEF4444))) }
        chat.permissions.firstOrNull()?.let { PermissionCard(chat, it, chat.permissions.size - 1) }
        // The developer setting can change while the builder is open.
        LaunchedEffect(dev.segually.websim.data.DevSettings.localSkipPermissions) { if (chat.connected) chat.syncPermissionMode() }
        ChatComposer(chat, services)
    }
}

/** A local agent's tool call waiting for an answer: what it will run, why it wasn't allowed automatically, and the ways to answer. */
@Composable
private fun PermissionCard(chat: BuilderChat, r: dev.segually.websim.data.PermissionRequest, more: Int) {
    val c = WsTheme.colors
    val grey = if (c.dark) Color(0xFFA1A1AA) else Color(0xFF6B7280)
    val line = if (c.dark) Color(0xFF3F3F46) else Color(0xFFE5E7EB)
    val amber = Color(0xFFD97706)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(top = 4.dp).clip(RoundedCornerShape(12.dp)).background(if (c.dark) Color(0xFF171717) else Color.White)
            .border(1.dp, if (r.risky) amber.copy(alpha = 0.6f) else line, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LucideIcon(Lucide.SquareTerminal, 14.dp, grey)
            BasicText("Allow this tool call?", modifier = Modifier.weight(1f), style = wsText(14f, 20f, 500, c.text))
            if (more > 0) BasicText("+$more waiting", style = wsText(12f, 16f, 400, grey))
        }
        BasicText(
            r.command ?: r.path ?: r.title, maxLines = 6, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(if (c.dark) Color(0x6627272A) else Color(0x66F4F4F5)).padding(horizontal = 8.dp, vertical = 6.dp),
            style = wsText(12f, 16f, 400, c.text).copy(fontFamily = FontFamily.Monospace),
        )
        r.reason?.let { BasicText(it, style = wsText(12f, 16f, 400, if (r.risky) amber else grey)) }
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            BasicText("Allow once", modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFF3E63DD)).tapNoRipple { chat.answerPermission(r.id, "once") }.padding(horizontal = 10.dp, vertical = 5.dp), style = wsText(12f, 16f, 500, Color.White))
            BasicText("Deny", modifier = Modifier.clip(RoundedCornerShape(6.dp)).border(1.dp, line, RoundedCornerShape(6.dp)).tapNoRipple { chat.answerPermission(r.id, "deny") }.padding(horizontal = 10.dp, vertical = 5.dp), style = wsText(12f, 16f, 500, c.text))
            r.alwaysLabel?.let { BasicText("Always allow $it", modifier = Modifier.clip(RoundedCornerShape(6.dp)).tapNoRipple { chat.answerPermission(r.id, "always") }.padding(horizontal = 6.dp, vertical = 5.dp), style = wsText(12f, 16f, 400, grey).copy(fontFamily = FontFamily.Monospace)) }
            if (chat.permissionMode == "ask") BasicText("Turn on auto mode", modifier = Modifier.clip(RoundedCornerShape(6.dp)).tapNoRipple { chat.answerPermission(r.id, "auto") }.padding(horizontal = 6.dp, vertical = 5.dp), style = wsText(12f, 16f, 400, grey))
        }
    }
}

@Composable
private fun ChatComposer(chat: BuilderChat, services: AppServices) {
    val c = WsTheme.colors
    val grey = if (c.dark) Color(0xFFA1A1AA) else Color(0xFF6B7280)
    val line = if (c.dark) Color(0xFF3F3F46) else Color(0xFFE5E7EB)
    // The text lives in a TextFieldState (the keyboard's composing text and suggestions are kept as they are while the app reads it).
    val field = remember { TextFieldState(services.queuedPrompt) }
    val draft = field.text.toString()
    val files = remember { androidx.compose.runtime.mutableStateListOf<dev.segually.websim.platform.PickedFile>() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    fun send() {
        val typed = field.text.toString()
        if (typed.isNotBlank() || files.isNotEmpty()) {
            val text = typed.trim(); val picked = files.toList()
            chat.send(text, picked) { why -> services.showToast(why); field.setTextAndPlaceCursorAtEnd(text); files.clear(); files.addAll(picked) }
            field.setTextAndPlaceCursorAtEnd(""); files.clear()
        }
    }
    // Typed into the shell while the session was being created: sent once the socket is up.
    LaunchedEffect(chat.connected, chat.busy) {
        if (services.queuedPrompt.isNotBlank() && chat.connected && !chat.busy) { field.setTextAndPlaceCursorAtEnd(services.queuedPrompt); services.queuedPrompt = ""; send() }
    }
    Column(Modifier.fillMaxWidth().padding(8.dp).clip(RoundedCornerShape(12.dp)).background(if (c.dark) Color(0xFF171717) else Color.White).border(1.dp, line, RoundedCornerShape(12.dp))) {
        // Tapping anywhere in the box focuses the field and brings the keyboard back (a focused field whose keyboard was dismissed otherwise stays quiet).
        Box(Modifier.fillMaxWidth().height(52.dp).tapNoRipple { runCatching { focus.requestFocus() }; keyboard?.show() }.padding(horizontal = 12.dp, vertical = 12.dp)) {
            if (draft.isEmpty()) BasicText(if (chat.messages.any { it is ChatMsg.Tool }) "What would you like to change?" else "What would you like to build?", style = wsText(16f, 24f, 400, c.placeholder))
            // Focused once, when the builder opens, so what was being typed in the shell carries on; switching tabs later doesn't take the focus back.
            LaunchedEffect(chat) {
                if (!chat.composerFocused) {
                    chat.composerFocused = true
                    // The shell's own (focused) field is still on its way out when the builder opens; asking at once either loses to it or gets
                    // closed with it, so the keyboard flashed up and went away. Wait for it to settle, then focus and show the keyboard.
                    kotlinx.coroutines.delay(350)
                    runCatching { focus.requestFocus() }
                    keyboard?.show()
                }
            }
            BasicTextField(field, textStyle = wsText(16f, 24f, 400, c.text), cursorBrush = SolidColor(c.text), lineLimits = TextFieldLineLimits.MultiLine(), modifier = Modifier.fillMaxSize().focusRequester(focus).enterToSubmit { send() })
        }
        if (files.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            files.forEachIndexed { i, f ->
                Row(Modifier.clip(RoundedCornerShape(6.dp)).background(if (c.dark) Color(0xFF262626) else Color(0xFFF4F4F5)).tapNoRipple { files.removeAt(i) }.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    LucideIcon(Lucide.Paperclip, 12.dp, grey)
                    BasicText(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 128.dp), style = wsText(12f, 16f, 400, c.text))
                    BasicText("×", style = wsText(12f, 16f, 400, grey))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (chat.inboxAttachments) Row(Modifier.tapNoRipple { services.api.platform.pickFile { f -> if (f != null) { if (files.size >= 10) services.showToast("You can attach up to 10 files") else files.add(f) } } }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LucideIcon(Lucide.Paperclip, 14.dp, grey)
                BasicText("Attach files", style = wsText(12f, 16f, 400, grey))
            }
            Box(Modifier.weight(1f))
            if (chat.info.local) {
                val mode = chat.permissionMode
                BasicText(
                    when (mode) { "skip" -> "No permission checks"; "auto" -> "Auto mode"; else -> "Ask first" },
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).then(if (mode == "skip") Modifier else Modifier.tapNoRipple { chat.setPermissionMode(if (mode == "auto") "ask" else "auto") }).padding(4.dp),
                    style = wsText(12f, 16f, 400, if (mode == "skip") Color(0xFFD97706) else grey),
                )
            }
            AgentPicker(chat, services)
            val can = (draft.isNotBlank() || files.isNotEmpty()) && !chat.busy && chat.connected
            BasicText(if (chat.busy) "…" else "Send", modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (can) Color(0xFF3E63DD) else Color(0xFF9CA3AF)).tapNoRipple { if (can) send() }.padding(horizontal = 10.dp, vertical = 4.dp), style = wsText(12f, 16f, 500, Color.White))
        }
    }
}

@Composable
internal fun HistoryPane(chat: BuilderChat, services: AppServices, onTab: (String) -> Unit) {
    val c = WsTheme.colors
    var rows by remember { mutableStateOf<List<dev.segually.websim.data.RevisionRow>?>(services.peek("revisions:${chat.info.projectId}")) }
    var live by remember { mutableStateOf<Int?>(null) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(chat.info.projectId, chat.version, reload) {
        if (reload > 0) services.ensureProject(chat.info.projectId, force = true)
        services.fetchCached("revisions:${chat.info.projectId}") { services.api.revisions(chat.info.projectId) }?.let { rows = it }
        services.ensureProject(chat.info.projectId)
        live = services.projectCache[chat.info.projectId]?.project?.currentVersion
    }
    val line = if (c.dark) Color(0xFF3F3F46) else Color(0xFFD4D4D8)
    val grey = if (c.dark) Color(0xFFA1A1AA) else Color(0xFF6B7280)
    val canEdit by produceState(false, chat.info.projectId) { value = services.api.permissions(chat.info.projectId)?.get("can_edit") == true }
    val pinScope = services.appScope
    // site: `B()` on the History row's version badge and in its menu
    val pinIt = { r: dev.segually.websim.data.RevisionRow ->
        live = r.version
        pinScope.launch {
            runCatching { services.api.pinVersion(chat.info.projectId, r.version, r.draft) }
                .onFailure { live = null; services.showToast(it.message ?: "Couldn't make v${r.version} live.") }
            reload++
        }
        Unit
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val list = rows
        if (list == null) item { BasicText("Loading…", style = wsText(14f, 20f, 400, c.muted)) }
        else items(list.size, key = { list[it].version }) { i ->
            val r = list[i]
            val isLive = r.version == (live ?: list.firstOrNull { !it.draft }?.version)
            val selected = r.version == chat.version
            val pick = {
                if (!selected) {
                    chat.adopt(r.version)
                    // The local agent's workspace follows the revision in focus.
                    chat.reseed(r.version)
                    // site: a click on an entry navigates the project page to that revision
                    services.openProject?.takeIf { it.project?.id == chat.info.projectId }?.let { open ->
                        services.openProject = open.copy(revision = dev.segually.websim.data.ApiRevision(r.version, r.screenshot ?: open.revision?.currentScreenshotUrl))
                    }
                }
            }
            if (r.draft) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).tapNoRipple { pick() }.background(if (c.dark) Color(0x33431407) else Color(0x80FFF7ED)).border(1.dp, if (selected) Color(0xFF3B82F6) else if (c.dark) Color(0x66FB923C) else Color(0xCCFDBA74), RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText("v${r.version}", modifier = Modifier.then(if (canEdit) Modifier.tapNoRipple { pinIt(r) } else Modifier), style = wsText(12f, 16f, 600, grey)); BasicText("  Draft", modifier = Modifier.weight(1f), style = wsText(12f, 16f, 400, grey))
                BasicText("draft", modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0x1AF97316)).padding(horizontal = 6.dp, vertical = 2.dp), style = wsText(10f, 12f, 600, if (c.dark) Color(0xFFFDBA74) else Color(0xFFEA580C)))
            } else Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).tapNoRipple { pick() }.background(if (selected) (if (c.dark) Color(0x1A3B82F6) else Color(0x0F3B82F6)) else (if (c.dark) Color(0xFF1F1F1F) else Color.White)).border(1.dp, if (selected) Color(0xFF3B82F6) else line, RoundedCornerShape(8.dp)).padding(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BasicText(if (isLive) "v${r.version} · Live" else "v${r.version}", modifier = Modifier.clip(RoundedCornerShape(4.dp)).then(if (!isLive && canEdit) Modifier.tapNoRipple { pinIt(r) } else Modifier).background(if (isLive) Color(0x1A3B82F6) else (if (c.dark) Color(0xFF262626) else Color.White)).border(1.dp, if (isLive) Color(0xFF3B82F6).copy(alpha = 0.5f) else line, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp), style = wsText(12f, 16f, 600, if (isLive) (if (c.dark) Color(0xFF93C5FD) else Color(0xFF2563EB)) else c.text))
                r.from?.let { BasicText("↳ from v$it", maxLines = 1, style = wsText(12f, 16f, 400, grey)) }
                }
                }
                VersionMenu(chat, services, r, isLive, onViewSource = { chat.sourceVersion = r.version; onTab("assets") }, onChanged = { reload++ }, onPin = { pinIt(r) }, onDelete = { v -> rows = rows?.filter { it.version != v } })
                }
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val img = dev.segually.websim.data.rememberImage(services.images, r.screenshot?.let { services.images.thumbnailUrl(it) })
                    Box(Modifier.size(width = 90.dp, height = 70.dp).clip(RoundedCornerShape(4.dp)).background(if (c.dark) Color(0xFF262626) else Color(0xFFFFF8F1))) {
                        if (img != null) androidx.compose.foundation.Image(img, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    }
                    Column(Modifier.weight(1f)) {
                        BasicText(r.prompt ?: "", maxLines = 3, overflow = TextOverflow.Ellipsis, style = wsText(14f, 20f, 400, c.text))
                        EditStats(chat.info.projectId, r.version, services)
                    }
                }
            }
        }
    }
}

@Composable
private fun VersionMenu(chat: BuilderChat, services: AppServices, r: dev.segually.websim.data.RevisionRow, isLive: Boolean, onViewSource: () -> Unit, onChanged: () -> Unit, onPin: (Int) -> Unit = {}, onDelete: (Int) -> Unit = {}) {
    val c = WsTheme.colors
    val scope = rememberCoroutineScope()
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var open by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val grey = if (c.dark) Color(0xFFA1A1AA) else Color(0xFF6B7280)
    Box {
        Box(Modifier.size(28.dp).tapNoRipple { open = true }, contentAlignment = Alignment.Center) { LucideIcon(Lucide.EllipsisVertical, 16.dp, grey) }
        if (open) dev.segually.websim.ui.components.AnchoredPopup(dev.segually.websim.ui.components.MenuSide.End, { open = false; confirm = false }) {
            Column(Modifier.popIn().width(180.dp).clip(RoundedCornerShape(8.dp)).background(if (c.dark) Color(0xFF262626) else Color.White).border(1.dp, if (c.dark) Color(0xFF3F3F46) else Color(0xFFE5E7EB), RoundedCornerShape(8.dp)).padding(vertical = 4.dp)) {
                @Composable fun Item(label: String, color: Color = c.text, onClick: () -> Unit) = BasicText(label, modifier = Modifier.fillMaxWidth().tapNoRipple(onClick).padding(horizontal = 12.dp, vertical = 8.dp), style = wsText(14f, 20f, 400, color))
                if (!confirm) {
                    if (!isLive) Item("Pin to Live") { open = false; onPin(r.version) }
                    Item("Remix from here") { open = false; scope.launch { services.startBuilder(chat.info.projectId, r.version, remix = true) } }
                    Item("Copy link") { open = false; clipboard.setText(androidx.compose.ui.text.AnnotatedString("https://websim.com/p/${chat.info.projectId}/${r.version}")); services.showToast("Link copied") }
                    Item("View source") { open = false; onViewSource() }
                    Item("Delete version…", Color(0xFFDC2626)) { confirm = true }
                } else {
                    BasicText("Delete v${r.version}? This can't be undone.", modifier = Modifier.padding(12.dp), style = wsText(13f, 18f, 400, c.text))
                    Item("Delete", Color(0xFFDC2626)) { open = false; confirm = false; onDelete(r.version); scope.launch { runCatching { services.api.deleteVersion(chat.info.projectId, r.version) }.onSuccess { onChanged() }.onFailure { onChanged(); services.showToast("Couldn't delete this version") } } }
                    Item("Cancel") { confirm = false; open = false }
                }
            }
        }
    }
}

@Composable
internal fun ProjectSettingsPane(chat: BuilderChat, services: AppServices, onClose: () -> Unit) {
    val c = WsTheme.colors
    val scope = rememberCoroutineScope()
    val id = chat.info.projectId
    LaunchedEffect(id) { services.ensureProject(id) }
    val p = services.projectCache[id]?.project
    val grey = if (c.dark) Color(0xFFA1A1AA) else Color(0xFF6B7280)
    val line = if (c.dark) Color(0xFF3F3F46) else Color(0xFFD4D4D8)
    var title by remember(p?.id, p?.title) { mutableStateOf(p?.title ?: "") }
    var desc by remember(p?.id, p?.description) { mutableStateOf(p?.description ?: "") }
    var menu by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    // Shown at once; dropped again if the server refuses (then the cached project shows through).
    var over by remember { mutableStateOf(mapOf<String, Any>()) }
    fun save(vararg f: Pair<String, Any>) = scope.launch {
        val keys = f.map { it.first }; val prev = over
        over = over + f
        runCatching { services.api.patchProject(id, mapOf(*f)) }
            .onSuccess { services.ensureProject(id, force = true); over = over - keys.toSet() }
            .onFailure { over = prev - keys.toSet(); services.showToast("Couldn't save") }
    }
    val pTitle = over["title"] as? String ?: p?.title ?: ""
    val pDesc = over["description"] as? String ?: p?.description ?: ""
    val pPosted = over["posted"] as? Boolean ?: (p?.posted == true)
    val pVis = over["visibility"] as? String ?: p?.visibility
    val pComments = over["comments_mode"] as? String ?: p?.commentsMode
    val pImprove = over["allow_automatic_improvements"] as? Boolean ?: (p?.allowAutomaticImprovements != false)
    @Composable fun Label(t: String) = BasicText(t, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp), style = wsText(14f, 20f, 600, c.titleStrong))
    @Composable fun Select(key: String, current: String, options: List<Triple<String, String, () -> Unit>>) {
        Box {
            Row(Modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(6.dp)).border(1.dp, line, RoundedCornerShape(6.dp)).background(if (c.dark) Color(0xFF1F1F1F) else Color.White).tapNoRipple { menu = key }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(current, modifier = Modifier.weight(1f), style = wsText(14f, 20f, 400, c.text))
                LucideIcon(Lucide.ChevronDown, 16.dp, grey)
            }
            if (menu == key) dev.segually.websim.ui.components.AnchoredPopup(dev.segually.websim.ui.components.MenuSide.Start, { menu = null }) {
                Column(Modifier.popIn().width(300.dp).clip(RoundedCornerShape(8.dp)).background(if (c.dark) Color(0xFF262626) else Color.White).border(1.dp, line, RoundedCornerShape(8.dp)).padding(vertical = 4.dp)) {
                    options.forEach { (label, sub, act) -> Row(Modifier.fillMaxWidth().tapNoRipple { menu = null; act() }.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicText(label, style = wsText(14f, 20f, 500, c.text)); BasicText(sub, style = wsText(12f, 16f, 400, grey))
                    } }
                }
            }
        }
    }
    val view = when { pPosted -> "Posted"; pVis == "public" -> "Public"; pVis == "unlisted" -> "Unlisted"; pVis == "private" -> "Private"; else -> "Public" }
    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
        item {
            Box(Modifier.fillMaxWidth()) {
                if (title.isEmpty()) BasicText("Untitled", style = wsText(20f, 28f, 700, c.placeholder))
                BasicTextField(title, { title = it }, singleLine = true, textStyle = wsText(20f, 28f, 700, c.titleStrong), cursorBrush = SolidColor(c.text), modifier = Modifier.fillMaxWidth())
            }
            if (title != pTitle && title.isNotBlank()) BasicText("Save title", modifier = Modifier.padding(top = 4.dp).tapNoRipple { save("title" to title.trim()) }, style = wsText(13f, 18f, 500, Color(0xFF3B82F6)))
            Box(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                if (desc.isEmpty()) BasicText("Add a description...", style = wsText(14f, 20f, 400, c.placeholder))
                BasicTextField(desc, { desc = it }, textStyle = wsText(14f, 20f, 400, c.text), cursorBrush = SolidColor(c.text), modifier = Modifier.fillMaxWidth())
            }
            if (desc != pDesc) BasicText("Save description", modifier = Modifier.padding(top = 4.dp).tapNoRipple { save("description" to desc.trim()) }, style = wsText(13f, 18f, 500, Color(0xFF3B82F6)))
            Label("Who can view")
            Select("view", view, listOf(
                Triple("Posted", "Show on your profile and home feed") { save("posted" to true, "visibility" to "public") },
                Triple("Public", "Anyone with the link can view") { save("visibility" to "public", "posted" to false) },
                Triple("Unlisted", "Hidden from public, shareable via link") { if (services.plan ?: "free" in listOf("free", "basic")) services.showToast("Upgrade to Pro or Max plan to use this visibility setting.") else save("visibility" to "unlisted", "posted" to false) },
                Triple("Private", "Only you can view") { if (services.plan ?: "free" in listOf("free", "basic")) services.showToast("Upgrade to Pro or Max plan to use this visibility setting.") else save("visibility" to "private", "posted" to false) },
            ))
            Label("Who can comment")
            Select("comment", if (pComments == "closed") "No one" else "Everyone", listOf(
                Triple("Everyone", "Anyone can comment on project") { save("comments_mode" to "open") },
                Triple("No one", "Comments are disabled") { save("comments_mode" to "closed") },
            ))
            Label("Automatic improvements")
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(if (!pImprove) "Not allowed" else "Allowed", modifier = Modifier.weight(1f), style = wsText(14f, 20f, 400, c.text))
                val on = pImprove
                Box(Modifier.size(width = 40.dp, height = 24.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (on) Color(0xFF3E63DD) else line).tapNoRipple { save("allow_automatic_improvements" to !on) }.padding(2.dp)) {
                    Box(Modifier.align(if (on) Alignment.CenterEnd else Alignment.CenterStart).size(20.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.White))
                }
            }
            BasicText("Websim may automatically try small improvements to popular projects without changing the fundamental design of your project.", modifier = Modifier.padding(top = 6.dp), style = wsText(12f, 16f, 400, grey))
            BasicText(if (confirm) "Tap again to delete this project for good" else "Delete Project", modifier = Modifier.padding(top = 24.dp).clip(RoundedCornerShape(6.dp)).border(1.dp, Color(0xFFFCA5A5), RoundedCornerShape(6.dp)).tapNoRipple {
                if (!confirm) confirm = true else scope.launch { runCatching { services.api.deleteProject(id) }.onSuccess { services.showToast("Project deleted"); onClose() }.onFailure { services.showToast("Couldn't delete this project") } }
            }.padding(horizontal = 12.dp, vertical = 8.dp), style = wsText(14f, 20f, 500, Color(0xFFDC2626)))
        }
    }
}

@Composable
private fun BuilderComments(chat: BuilderChat, services: AppServices) {
    val thread = remember(chat.info.projectId) { CommentThread(services, chat.info.projectId) }
    LaunchedEffect(thread) { thread.load() }
    CommentsList(thread, thread.items, services, Modifier.fillMaxSize(), sidePad = 8.dp)
}

@Composable
internal fun AssetsPane(chat: BuilderChat, services: AppServices) {
    val c = WsTheme.colors
    var entries by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var viewing by remember { mutableStateOf<Pair<String, String>?>(null) }
    var source by remember { mutableStateOf<String?>(null) }
    val shown = chat.sourceVersion ?: chat.version
    LaunchedEffect(chat.info.projectId, shown) {
        runCatching { services.api.revisionFileKeys(chat.info.projectId, shown) }.onSuccess { list ->
            entries = list.sortedBy { e -> e.first }
            if (chat.sourceVersion != null) { viewing = list.firstOrNull { it.first == "index.html" }; chat.sourceVersion = null }
        }
    }
    var sizes by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    LaunchedEffect(chat.info.projectId, shown) { runCatching { services.api.revisionFileSizes(chat.info.projectId, shown) }.onSuccess { sizes = it } }
    fun tok(path: String): String? {
        if (!Regex("\\.(html|css|js|jsx|ts|tsx|json|xml|svg|md|txt|yml|yaml|frag)$", RegexOption.IGNORE_CASE).containsMatchIn(path)) return null
        val n = ((sizes[path] ?: return null) / 3.5).let { kotlin.math.ceil(it).toLong() }
        return "[" + (if (n < 1000) "$n" else "${kotlin.math.round(n / 100.0) / 10.0}k") + " tok]"
    }
    LaunchedEffect(viewing) { source = null; viewing?.let { v -> source = runCatching { services.api.assetText(v.second) }.getOrElse { "Couldn't load this file." } } }
    val files = entries?.map { it.first }
    val grey = if (c.dark) Color(0xFFA1A1AA) else Color(0xFF6B7280)
    viewing?.let { v ->
        Column(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
            Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(24.dp).tapNoRipple { viewing = null }, contentAlignment = Alignment.Center) { LucideIcon(Lucide.ArrowLeft, 18.dp, c.titleStrong) }
                BasicText(v.first, maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(16f, 24f, 600, c.titleStrong))
            }
            BasicText(source ?: "…", modifier = Modifier.fillMaxSize().then(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())), style = wsText(12f, 18f, 400, c.text).copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace))
        }
        return
    }
    // site: the panel renders its lazy-load fallback, a bare `Loading...` with p-4, until it has content
    if (entries == null) { BasicText("Loading...", modifier = Modifier.padding(16.dp), style = wsText(16f, 24f, 400, c.text)); return }
    var uploading by remember { mutableStateOf(false) }
    val uploadScope = services.appScope
    var genSheet by remember { mutableStateOf<String?>(null) } // "image" | "voice"
    var generating by remember { mutableStateOf(false) }
    var creatingBlank by remember { mutableStateOf(false) }
    // site: an upload into a non-draft revision first starts a draft (`POST /projects/:id/revisions`) and moves the page to it
    suspend fun draftVersion(): Int {
        val rows = services.api.revisions(chat.info.projectId)
        var v = chat.version
        if (rows.firstOrNull { it.version == v }?.draft != true) { v = services.api.createDraftRevision(chat.info.projectId, v); chat.adopt(v) }
        return v
    }
    suspend fun addFile(name: String, mime: String, bytes: ByteArray) {
        val v = draftVersion()
        services.api.uploadAssets(chat.info.projectId, v, listOf(Triple(name, mime, bytes)))
        entries = services.api.revisionFileKeys(chat.info.projectId, v).sortedBy { e -> e.first }
    }
    // site: the Upload / Create tiles show only when the viewer can edit the project
    val canEdit by produceState(false, chat.info.projectId) { value = services.api.permissions(chat.info.projectId)?.get("can_edit") == true }
    var query by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf<String?>(null) }
    var gridView by remember { mutableStateOf(true) }
    var kinds by remember { mutableStateOf(setOf<String>()) }
    var filtersOpen by remember { mutableStateOf(false) }
    val all = files.orEmpty()
    // site: the Filters menu lists only the types present; membership is by content type, approximated here by extension
    val extOf = mapOf(
        "images" to setOf("png", "jpg", "jpeg", "gif", "webp", "avif", "bmp", "svg", "ico"),
        "sfx" to setOf("mp3", "wav", "ogg", "m4a", "aac", "flac"), "music" to setOf("mp3", "wav", "ogg", "m4a", "aac", "flac"),
        "3d" to setOf("gltf", "glb"), "fonts" to setOf("ttf", "otf", "woff", "woff2"),
        "code" to setOf("js", "ts", "jsx", "tsx", "css", "scss", "sass", "less", "html", "htm", "json", "xml", "yaml", "yml", "md", "txt", "py", "mjs"),
    )
    fun kindMatch(path: String, k: String) = path.substringAfterLast('.', "").lowercase() in (extOf[k] ?: emptySet())
    val present = listOf("images", "sfx", "music", "3d", "fonts", "code").filter { k -> all.any { kindMatch(it, k) } }
    val q = query.trim().lowercase()
    val scoped = all.filter { (folder == null || it.startsWith("$folder/")) && (q.isEmpty() || it.lowercase().contains(q)) && (kinds.isEmpty() || kinds.any { k -> kindMatch(it, k) }) }
    val inFolder = scoped.map { if (folder == null) it else it.removePrefix("$folder/") }
    val dirs = inFolder.filter { '/' in it }.map { it.substringBefore('/') }.distinct().sorted()
    val here = inFolder.filter { '/' !in it }
    val border = if (c.dark) Color(0xFF525252) else Color(0xFFD1D5DB)
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // site: `h2.text-base.font-semibold` "Project Assets (N)"
            BasicText("Project Assets" + if (all.isNotEmpty()) " (${all.size})" else "", style = wsText(16f, 24f, 600, c.text))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    Row(Modifier.height(34.dp).clip(CircleShape).border(1.dp, if (kinds.isNotEmpty()) Color.Transparent else border, CircleShape).background(if (kinds.isNotEmpty()) (if (c.dark) Color(0xFF262626) else Color(0xFFF3F4F6)) else Color.Transparent).tapNoRipple { filtersOpen = !filtersOpen }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        BasicText("Filters" + if (kinds.isNotEmpty()) " (${kinds.size})" else "", style = wsText(14f, 20f, 400, c.text))
                    }
                    if (filtersOpen) dev.segually.websim.ui.components.AnchoredPopup(dev.segually.websim.ui.components.MenuSide.Start, { filtersOpen = false }) {
                        Column(Modifier.popIn().width(180.dp).clip(RoundedCornerShape(8.dp)).background(if (c.dark) Color(0xFF262626) else Color.White).border(1.dp, if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB), RoundedCornerShape(8.dp)).padding(vertical = 4.dp)) {
                            present.forEach { k ->
                                val on = k in kinds
                                Row(Modifier.fillMaxWidth().tapNoRipple { kinds = if (on) kinds - k else kinds + k }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(Modifier.size(16.dp).clip(RoundedCornerShape(3.dp)).border(1.dp, border, RoundedCornerShape(3.dp)), contentAlignment = Alignment.Center) { if (on) Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF3B82F6))) }
                                    BasicText(k.replaceFirstChar { it.uppercase() }, style = wsText(14f, 20f, 400, c.text))
                                }
                            }
                            if (kinds.isNotEmpty()) BasicText("Clear All", modifier = Modifier.fillMaxWidth().tapNoRipple { kinds = emptySet() }.padding(horizontal = 12.dp, vertical = 8.dp), style = wsText(12f, 16f, 400, Color(0xFF2563EB)))
                        }
                    }
                }
                Box(Modifier.weight(1f).height(34.dp).clip(CircleShape).border(1.dp, border, CircleShape).padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LucideIcon(Lucide.Search, 14.dp, Color(0xFF9CA3AF))
                        Box(Modifier.weight(1f)) {
                            if (query.isEmpty()) BasicText("Filter files", style = wsText(14f, 20f, 400, Color(0xFF9CA3AF)))
                            BasicTextField(query, { query = it }, singleLine = true, textStyle = wsText(14f, 20f, 400, c.text), cursorBrush = SolidColor(c.text), modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
                Row(Modifier.clip(CircleShape).border(1.dp, border, CircleShape).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(true to Lucide.LayoutGrid, false to Lucide.List).forEach { (g, icon) ->
                        val on = gridView == g
                        Box(Modifier.size(28.dp).clip(CircleShape).background(if (on) (if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB)) else Color.Transparent).tapNoRipple { gridView = g }, contentAlignment = Alignment.Center) {
                            LucideIcon(icon, 16.dp, if (on) c.text else grey)
                        }
                    }
                }
            }
            if (folder != null) BasicText("← ${folder}/", modifier = Modifier.tapNoRipple { folder = null }.padding(vertical = 4.dp), style = wsText(14f, 20f, 500, Color(0xFF3B82F6)))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(if (c.dark) Color(0xFF262626) else Color(0xFFE5E7EB)))
        if (q.isNotEmpty() && dirs.isEmpty() && here.isEmpty()) {
            BasicText("No files match “$query”.", modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp), style = wsText(14f, 20f, 400, grey).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center))
        }
        // site: grid-cols-[repeat(auto-fill,minmax(100px,1fr))] gap-2, 100×100 tiles
        androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
            androidx.compose.foundation.lazy.grid.GridCells.Adaptive(if (gridView) 100.dp else 4000.dp), Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(if (gridView) 8.dp else 4.dp),
        ) {
            if (canEdit) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(if (gridView) 1 else maxLineSpan) }) {
                // site: `button[aria-label="Upload file"]`, 100×100 tile in grid view, full-width row in list view; Tailwind blue-50/300/600 (dark: blue-900/20, 700, 400)
                val bg = if (c.dark) Color(0x331E3A8A) else Color(0xFFEFF6FF)
                val edge = if (c.dark) Color(0xFF1D4ED8) else Color(0xFF93C5FD)
                val ink = if (c.dark) Color(0xFF60A5FA) else Color(0xFF2563EB)
                val pick = {
                    if (!uploading) services.api.platform.pickFile { f ->
                        if (f != null) {
                            uploading = true
                            val path = if (folder == null) f.name else "$folder/${f.name}"
                            uploadScope.launch {
                                runCatching {
                                    val rows = services.api.revisions(chat.info.projectId)
                                    var v = chat.version
                                    if (rows.firstOrNull { it.version == v }?.draft != true) { v = services.api.createDraftRevision(chat.info.projectId, v); chat.adopt(v) }
                                    services.api.uploadAssets(chat.info.projectId, v, listOf(Triple(path, f.mime, f.bytes)))
                                    services.api.revisionFileKeys(chat.info.projectId, v)
                                }.onSuccess { entries = it.sortedBy { e -> e.first }; services.showToast("Uploaded ${f.name}") }
                                    .onFailure { services.showToast(it.message ?: "Couldn't upload files") }
                                uploading = false
                            }
                        }
                    }
                    Unit
                }
                if (gridView) Box(Modifier.size(100.dp).clip(RoundedCornerShape(12.dp)).background(bg).border(1.dp, edge, RoundedCornerShape(12.dp)).tapNoRipple { pick() }, contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LucideIcon(Lucide.Upload, 24.dp, ink)
                        BasicText(if (uploading) "Uploading…" else "Upload", style = wsText(14f, 20f, 500, ink))
                    }
                } else Row(Modifier.padding(vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(bg).border(1.dp, edge, RoundedCornerShape(8.dp)).tapNoRipple { pick() }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LucideIcon(Lucide.Upload, 20.dp, ink)
                    BasicText(if (uploading) "Uploading…" else "Upload file", style = wsText(14f, 20f, 500, ink))
                }
            }
            if (canEdit) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(if (gridView) 1 else maxLineSpan) }) {
                AssetCreateTile(gridView, creatingBlank,
                    onImage = { genSheet = "image" }, onVoice = { genSheet = "voice" },
                    onBlank = {
                        creatingBlank = true
                        uploadScope.launch {
                            runCatching { addFile(if (folder == null) "blank-canvas-${kotlin.time.Clock.System.now().toEpochMilliseconds()}.png" else "$folder/blank-canvas-${kotlin.time.Clock.System.now().toEpochMilliseconds()}.png", "image/png", blankCanvasPng()) }
                                .onSuccess { services.showToast("Blank canvas created!", success = true) }
                                .onFailure { services.showToast("Failed to create blank canvas") }
                            creatingBlank = false
                        }
                    },
                    onRecord = { services.showToast("Recording isn’t available in this app yet") })
            }
            items(dirs.size) { i ->
                val d = dirs[i]
                val count = inFolder.count { it.startsWith("$d/") }
                val amber = if (c.dark) Color(0xFFFBBF24) else Color(0xFFF59E0B)
                val box = Color(if (c.dark) 0x33783F04 else 0xFFFFFBEB)
                val edge = if (c.dark) Color(0x99924000) else Color(0xFFFCD34D)
                val open = { folder = if (folder == null) d else "$folder/$d" }
                if (gridView) Column(Modifier.tapNoRipple { open() }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Column(Modifier.size(100.dp).clip(RoundedCornerShape(12.dp)).background(box).border(2.dp, edge, RoundedCornerShape(12.dp)).padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
                        LucideIcon(Lucide.Folder, 24.dp, amber)
                        BasicText(d, maxLines = 2, overflow = TextOverflow.Ellipsis, style = wsText(14f, 18f, 500, if (c.dark) Color(0xFFFCD34D) else Color(0xFFB45309)).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center))
                    }
                    BasicText("$count file${if (count == 1) "" else "s"}", modifier = Modifier.padding(top = 4.dp), style = wsText(12f, 16f, 400, grey))
                } else Row(Modifier.fillMaxWidth().tapNoRipple { open() }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(4.dp)).background(box).border(1.dp, edge, RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) { LucideIcon(Lucide.Folder, 20.dp, amber) }
                    Column { BasicText("$d/", style = wsText(14f, 20f, 500, c.text)); BasicText("$count file${if (count == 1) "" else "s"}", style = wsText(10f, 14f, 400, grey)) }
                }
            }
            items(here.size) { i ->
                val name = here[i]
                val path = if (folder == null) name else "$folder/$name"
                val ext = name.substringAfterLast('.', "").lowercase()
                // Tile tints are the site's `ProjectAssetSquare` map: <colour>-100 in light, <colour>-900/20 in dark.
                val tone = when (ext) {
                    "js", "jsx", "mjs" -> Tone(0xFFFEF9C3, 0x33713F12, 0xFFA16207, 0xFFFDE047)
                    "html", "htm", "xml" -> Tone(0xFFFFEDD5, 0x337C2D12, 0xFFC2410C, 0xFFFDBA74)
                    "css", "less", "ts", "tsx" -> Tone(0xFFDBEAFE, 0x331E3A8A, 0xFF1D4ED8, 0xFF93C5FD)
                    "scss", "sass" -> Tone(0xFFFCE7F3, 0x33831843, 0xFFBE185D, 0xFFF9A8D4)
                    "json", "jsonc" -> Tone(0xFFDCFCE7, 0x3314532D, 0xFF15803D, 0xFF86EFAC)
                    "svg" -> Tone(0xFFF3E8FF, 0x33581C87, 0xFF7E22CE, 0xFFD8B4FE)
                    "yml", "yaml" -> Tone(0xFFFEE2E2, 0x337F1D1D, 0xFFB91C1C, 0xFFFCA5A5)
                    else -> Tone(0xFFF3F4F6, 0x33111827, 0xFF4B5563, 0xFF9CA3AF)
                }
                val tile = Color(if (c.dark) tone.darkBg else tone.lightBg); val ink = Color(if (c.dark) tone.darkInk else tone.lightInk)
                val mark = when (ext) { "js", "mjs" -> "JS"; "html" -> "</>"; "css" -> "#"; "json" -> "{}"; else -> ext.uppercase().take(4) }
                val open = { entries?.firstOrNull { it.first == path }?.let { viewing = it }; Unit }
                if (gridView) Column(Modifier.tapNoRipple { open() }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(100.dp).clip(RoundedCornerShape(12.dp)).background(tile), contentAlignment = Alignment.Center) {
                        // site: text files show a tiny preview of their content behind the type mark
                        val key = entries?.firstOrNull { it.first == path }?.second
                        val preview by produceState<String?>(null, key) { value = if (key != null && tok(path) != null) runCatching { services.api.assetText(key).take(600) }.getOrNull() else null }
                        preview?.let { BasicText(it, modifier = Modifier.fillMaxSize().padding(4.dp), overflow = TextOverflow.Clip, style = wsText(3f, 4f, 400, ink.copy(alpha = 0.55f)).copy(fontFamily = FontFamily.Monospace)) }
                        // site (`ProjectAssetSquare`): image files show the picture, object-contain, on `checkerboard-sm` for png/webp
                        val isImg = ext in setOf("png", "jpg", "jpeg", "gif", "webp", "avif", "bmp")
                        val pic = if (isImg && key != null) dev.segually.websim.data.rememberImage(services.images, "https://project-assets.websim.com/$key") else null
                        if (pic != null) androidx.compose.foundation.Image(pic, name, (if (ext == "png" || ext == "webp") Modifier.fillMaxSize().checkerboard(c.dark) else Modifier.fillMaxSize()), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
                        else BasicText(mark, style = wsText(22f, 28f, 700, ink))
                    }
                    BasicText(name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp).widthIn(max = 100.dp), style = wsText(12f, 16f, 400, grey))
                    tok(path)?.let { BasicText(it, style = wsText(9f, 12f, 400, if (c.dark) Color(0xFF6B7280) else Color(0xFF9CA3AF))) }
                } else Row(Modifier.fillMaxWidth().tapNoRipple { open() }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(4.dp)).background(tile), contentAlignment = Alignment.Center) { BasicText(mark, style = wsText(12f, 16f, 700, ink)) }
                    Column { BasicText(name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(14f, 20f, 500, c.text))
                        tok(path)?.let { BasicText(it, style = wsText(10f, 14f, 400, if (c.dark) Color(0xFF6B7280) else Color(0xFF9CA3AF))) } }
                }
            }
        }
    }
    genSheet?.let { kind ->
        val voice = kind == "voice"
        AssetGenSheet(voice, services, entries.orEmpty(), generating, onClose = { genSheet = null }) { prompt, transparent, ref, sample ->
            generating = true
            genSheet = null
            uploadScope.launch {
                runCatching {
                    draftVersion()
                    val bytes = services.api.generateAsset(chat.info.projectId, voice, prompt, transparent, ref, sample)
                    val name = generatedAssetName(prompt, if (voice) "wav" else if (transparent) "png" else "jpg", folder)
                    addFile(name, if (voice) "audio/wav" else if (transparent) "image/png" else "image/jpeg", bytes)
                }.onSuccess { services.showToast(if (voice) "Voice line generated!" else "Image generated!", success = true) }
                    .onFailure { services.showToast(it.message ?: "Failed to generate asset") }
                generating = false
            }
        }
    }
    }
}

@Suppress("unused") private val keepAlign = BiasAlignment(0f, 0f)

/** The "+N −M" pair under a history entry (`b.additions` / `b.deletions` in the site's bundle), hidden when nothing changed. */
@Composable
private fun EditStats(projectId: String, version: Int, services: AppServices) {
    var stats by remember(projectId, version) { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(projectId, version) { runCatching { services.api.editStats(projectId, version) }.onSuccess { stats = it } }
    val (add, del) = stats ?: return
    if (add + del == 0) return
    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        BasicText("+$add", style = wsText(12f, 16f, 500, if (WsTheme.colors.dark) Color(0xFF4ADE80) else Color(0xFF16A34A)))
        BasicText("\u2212$del", style = wsText(12f, 16f, 500, if (WsTheme.colors.dark) Color(0xFFF87171) else Color(0xFFDC2626)))
    }
}

/** The site's builder model picker (`BuilderModelPicker`): credit-billed agents, filtered by `session_ready.models`. */
private data class AgentOption(val id: String, val label: String, val diamonds: Int)
private val agentCatalog = listOf(
    AgentOption("openai/gpt-6-luna", "Websim Agent", 1),
    AgentOption("anthropic/claude-haiku-5.5", "Websim Pro Agent", 1),
    AgentOption("openai/gpt-6.1-sol", "Websim Max Agent", 3),
    AgentOption("x-ai/grok-4.5", "Grok 4.5", 1),
    AgentOption("google/gemini-3.5-flash", "Gemini 3.5 Flash", 1),
    AgentOption("google/gemini-3.5-flash-lite", "Gemini 3.5 Flash Lite", 1),
    AgentOption("google/gemini-3.1-flash-lite", "Gemini 3.1 Flash Lite", 1),
    AgentOption("anthropic/claude-opus-5.5", "Websim Opus Agent", 4),
)

@Composable
private fun AgentPicker(chat: BuilderChat, services: AppServices) {
    val c = WsTheme.colors
    val grey = if (c.dark) Color(0xFFA1A1AA) else Color(0xFF6B7280)
    var open by remember { mutableStateOf(false) }
    val local = chat.info.local
    val current = chat.model ?: if (local) "agent" else agentCatalog[0].id
    val options = remember(chat.availableModels, current, local) {
        if (local) return@remember chat.availableModels.ifEmpty { listOf(current) }.map { AgentOption(it, it.substringAfterLast('/'), 0) }
        val base = if (chat.availableModels.isEmpty()) agentCatalog.take(3) else agentCatalog.filter { it.id in chat.availableModels }
        if (base.any { it.id == current }) base else base + (agentCatalog.firstOrNull { it.id == current } ?: AgentOption(current, current.substringAfter('/'), 1))
    }
    val label = options.firstOrNull { it.id == current }?.label ?: "Websim Agent"
    Box {
        Row(Modifier.tapNoRipple { if (!chat.busy && !(local && chat.availableModels.size < 2)) open = true }.padding(4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(if (local) (if (chat.info.remote) "Remote · $label" else "Local · $label") else label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = if (local) 180.dp else 128.dp), style = wsText(12f, 16f, 400, grey))
            if (!local || chat.availableModels.size > 1) LucideIcon(Lucide.ChevronDown, 12.dp, grey)
        }
        if (open) dev.segually.websim.ui.components.AnchoredPopup(dev.segually.websim.ui.components.MenuSide.End, { open = false }) {
            Column(Modifier.popIn().width(if (local) 280.dp else 220.dp).then(if (local) Modifier.heightIn(max = 360.dp).verticalScroll(androidx.compose.foundation.rememberScrollState()) else Modifier).clip(RoundedCornerShape(8.dp)).background(if (c.dark) Color(0xFF171717) else Color.White).border(1.dp, if (c.dark) Color(0xFF3F3F46) else Color(0xFFE5E7EB), RoundedCornerShape(8.dp)).padding(4.dp)) {
                options.forEach { o ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(if (o.id == current) (if (c.dark) Color(0x14FFFFFF) else Color(0xFFF4F4F5)) else Color.Transparent).tapNoRipple { open = false; chat.setModel(o.id) { services.showToast(it) } }.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicText(o.label.removePrefix("Websim "), modifier = Modifier.weight(1f), style = wsText(14f, 20f, 400, c.text))
                        if (!local) {
                            BasicText("${o.diamonds}", style = wsText(12f, 16f, 400, grey))
                            LucideIcon(WsIcons.Credits, 10.dp, grey)
                        }
                    }
                }
            }
        }
    }
}

private class Tone(val lightBg: Long, val darkBg: Long, val lightInk: Long, val darkInk: Long)

/** The site's `.checkerboard-sm`: 4dp cells, the odd ones grey (#e0e0e0 on white; #4a4a4a on #333 in dark). */
private fun Modifier.checkerboard(dark: Boolean): Modifier = this.drawBehind {
    val cell = 4.dp.toPx()
    drawRect(if (dark) Color(0xFF333333) else Color.White)
    val grey = if (dark) Color(0xFF4A4A4A) else Color(0xFFE0E0E0)
    val nx = kotlin.math.ceil(size.width / cell).toInt(); val ny = kotlin.math.ceil(size.height / cell).toInt()
    for (i in 0 until nx) for (j in 0 until ny) if ((i + j) % 2 == 1) drawRect(grey, androidx.compose.ui.geometry.Offset(i * cell, j * cell), androidx.compose.ui.geometry.Size(cell, cell))
}

/** Shown the instant "Create" is pressed, while the session is being made: skeletons, plus a composer whose text is queued. */
@Composable
fun BuilderShell(services: AppServices, landscape: Boolean, topInset: Dp, bottomInset: Dp) {
    val c = WsTheme.colors
    val bg = if (c.dark) Color(0xFF09090B) else Color(0xFFF4F4F5)
    val line = if (c.dark) Color(0xFF262626) else Color(0xFFE5E7EB)
    val bone = if (c.dark) Color(0xFF27272A) else Color(0xFFE4E4E7)
    @Composable fun Panel(mod: Modifier) {
        Column(mod) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.fillMaxWidth(0.7f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(bone))
                Box(Modifier.fillMaxWidth(0.5f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(bone))
            }
            Column(Modifier.fillMaxWidth().padding(8.dp).clip(RoundedCornerShape(12.dp)).background(if (c.dark) Color(0xFF171717) else Color.White).border(1.dp, line, RoundedCornerShape(12.dp))) {
                Box(Modifier.fillMaxWidth().height(52.dp).padding(12.dp)) {
                    if (services.queuedPrompt.isEmpty()) BasicText("What would you like to build?", style = wsText(16f, 24f, 400, c.placeholder))
                    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
                    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                    BasicTextField(services.queuedPrompt, { services.queuedPrompt = it }, textStyle = wsText(16f, 24f, 400, c.text), cursorBrush = SolidColor(c.text), modifier = Modifier.fillMaxSize().focusRequester(focus))
                }
                Spacer(Modifier.height(36.dp))
            }
        }
    }
    Column(Modifier.fillMaxSize().background(bg).padding(top = topInset).windowInsetsPadding(WindowInsets(bottom = bottomInset).union(WindowInsets.ime))) {
        if (landscape && LocalInDock.current) {
            RegisterPanel(PanelKind.Builder) { Box(Modifier.fillMaxSize().background(bg)) { Panel(Modifier.fillMaxSize()) } }
            LaunchedEffect(Unit) { DesktopDock.showBuilder() }
            Box(Modifier.fillMaxSize())
        } else if (landscape) Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight())
            Panel(Modifier.width(400.dp).fillMaxHeight().border(1.dp, line))
        } else Panel(Modifier.fillMaxSize())
    }
}

