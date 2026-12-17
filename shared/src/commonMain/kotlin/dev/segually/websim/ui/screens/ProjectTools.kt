package dev.segually.websim.ui.screens

import dev.segually.websim.ui.components.popIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import com.composables.icons.lucide.ChartColumn
import com.composables.icons.lucide.Database
import com.composables.icons.lucide.Download
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.Code
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.EllipsisVertical
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.Flag
import com.composables.icons.lucide.GitFork
import com.composables.icons.lucide.Hammer
import com.composables.icons.lucide.History
import com.composables.icons.lucide.LayoutGrid
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MessageSquareText
import com.composables.icons.lucide.Settings
import dev.segually.websim.data.AppServices
import dev.segually.websim.data.BuilderChat
import dev.segually.websim.data.BuilderInfo
import dev.segually.websim.data.ProjectEntry
import dev.segually.websim.data.rememberImage
import dev.segually.websim.data.thumbnailSource
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.components.tapNoRipple
import kotlinx.coroutines.launch

/** The site's project-tools column (`Ci` in the layout bundle): thumbnail, Build/History, Assets, Comments, Settings, ⋮, 52dp wide. */
@Composable
fun ProjectToolsRail(entry: ProjectEntry, services: AppServices) {
    val p = entry.project ?: return
    val dark = WsTheme.colors.dark
    val mine = services.me != null && services.me == p.createdBy?.username
    val version = entry.revision?.version ?: p.currentVersion ?: 1
    var assets by remember(p.id) { mutableStateOf(0) }
    LaunchedEffect(p.id, version) { runCatching { services.api.revisionFileKeys(p.id, version) }.onSuccess { assets = it.size } }
    val scope = rememberCoroutineScope()
    val line = if (dark) Color.White.copy(alpha = 0.1f) else Color(0xFFE5E7EB)
    val shape = RoundedCornerShape(16.dp)
    val vertical = LocalRailVertical.current
    RailStack(Modifier.then(if (vertical) Modifier.padding(vertical = 4.dp).width(52.dp) else Modifier.padding(horizontal = 4.dp).height(52.dp)).clip(shape).background(if (dark) Color.White.copy(alpha = 0.1f) else Color(0xFFF3F4F6))) {
        val thumb = rememberImage(services.images, entry.thumbnailSource?.let { services.images.thumbnailUrl(it) })
        val pin = services.pinFor(p.id)
        PinHoverCard(p.title, p.createdBy?.avatarUrl, if (pin != null) "Unpin" else "Pin", services, onAction = { if (pin != null) services.unpin(pin) else services.pinProject(entry) }) {
        val thumbShape = if (vertical) RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp) else RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp)
        Box(railItemModifier().clip(thumbShape).border(1.dp, line, thumbShape).background(Color.White)
            .tapNoRipple { if (services.projectTab != null) services.projectTab = if (mine) "build" else "comments" }) {
            if (thumb != null) Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        }
        if (mine) ToolButton("Build", Lucide.Hammer, DesktopDock.isShown(PanelKind.Build), null) { services.projectTab = "build" }
        else ToolButton("History", Lucide.History, DesktopDock.isShown(PanelKind.History), null) { services.toggleTab("history") }
        ToolButton("Assets", Lucide.LayoutGrid, DesktopDock.isShown(PanelKind.Assets), assets.takeIf { it > 0 }) { services.toggleTab("assets") }
        ToolButton("Comments", Lucide.MessageSquareText, DesktopDock.isShown(PanelKind.Comments), p.stats.comments.takeIf { it > 0 }?.toInt()) { services.toggleTab("comments") }
        if (mine) ToolButton("Settings", Lucide.Settings, DesktopDock.isShown(PanelKind.ProjectSettings), null) { services.toggleTab("settings") }
        if (services.visitedTabs.contains("source")) ToolButton("View Source", Lucide.Code, DesktopDock.isShown(PanelKind.Source), null) { services.toggleTab("source") }
        if (services.visitedTabs.contains("stats")) ToolButton("Analytics", Lucide.ChartColumn, DesktopDock.isShown(PanelKind.Analytics), null) { services.toggleTab("stats") }
        ToolsMenu(entry, services, mine)
    }
}

private fun AppServices.toggleTab(t: String) { if (!DesktopDock.isShown(kindFor(t)) ) visitedTabs += t; DesktopDock.toggleProjectTab(t) }

private fun kindFor(t: String) = PanelKind.entries.first { it.tabKey() == t }

@Composable
private fun ToolButton(label: String, icon: ImageVector, active: Boolean, badge: Int?, onClick: () -> Unit) {
    val dark = WsTheme.colors.dark
    val ink = if (active) (if (dark) Color.White.copy(alpha = 0.8f) else Color(0xFF111827)) else (if (dark) Color.White.copy(alpha = 0.7f) else Color(0xFF4B5563))
    val activeBg by androidx.compose.animation.animateColorAsState(if (active) (if (dark) Color(0xFF525252) else Color(0xFFD1D5DB)) else Color.Transparent, androidx.compose.animation.core.tween(200, easing = dev.segually.websim.ui.components.SiteEase))
    Box(railItemModifier().clip(RoundedCornerShape(16.dp)).background(activeBg).tapNoRipple(onClick), contentAlignment = Alignment.Center) {
        LucideIcon(icon, 20.dp, ink)
        if (badge != null) Box(
            Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 4.dp).height(16.dp).widthIn16().clip(RoundedCornerShape(8.dp))
                .background(if (dark) Color.White.copy(alpha = 0.1f) else Color(0xFFF3F4F6)).border(0.5.dp, if (dark) Color.White.copy(alpha = 0.25f) else Color(0xFFD1D5DB), RoundedCornerShape(8.dp)).padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) { BasicText(if (badge > 99) "99+" else "$badge", style = wsText(10f, 12f, 500, if (dark) Color.White.copy(alpha = 0.8f) else Color(0xFF374151))) }
    }
}

private fun Modifier.widthIn16(): Modifier = this.then(Modifier.defaultMinSize(minWidth = 16.dp))

/** The ⋮ ("share") menu from `SnowmanButton`: View Source, Analytics, Settings, History, then Copy URL, Open fullpage, Remix, Report. */
@Composable
private fun ToolsMenu(entry: ProjectEntry, services: AppServices, mine: Boolean) {
    val c = WsTheme.colors
    val p = entry.project ?: return
    val scope = rememberCoroutineScope()
    var downloadJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var open by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val version = entry.revision?.version ?: p.currentVersion
    var canDelete by remember(p.id) { mutableStateOf(services.peek<Map<String, Boolean>>("perms:${p.id}")?.get("can_delete") ?: mine) }
    var hasData by remember(p.id, version) { mutableStateOf(services.peek<Boolean>("hasBackend:${p.id}:$version") ?: false) }
    var showData by remember(p.id) { mutableStateOf(false) }
    // The site opens the backend database in a large dialog over the page, not in the sidebar.
    if (showData) dev.segually.websim.platform.ProjectOverlay.Cover()
    if (showData) androidx.compose.ui.window.Popup(alignment = Alignment.Center, onDismissRequest = { showData = false }, properties = androidx.compose.ui.window.PopupProperties(focusable = true)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)).padding(8.dp)) {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(if (c.dark) Color(0xFF171717) else Color.White)) { ProjectDatabasePane(p.id, p.title, services, Modifier.fillMaxSize()) { showData = false } }
        }
    }
    LaunchedEffect(p.id, version) {
        val perms = services.api.permissions(p.id)
        perms?.get("can_delete")?.let { canDelete = it }
        // Backend databases belong to the owner's editors: the site offers View Data when the revision has a server.js and the user can edit.
        if (version != null && (perms?.get("can_edit") ?: mine)) hasData = runCatching { services.api.hasBackend(p.id, version) }.getOrDefault(false).also { services.putCache("hasBackend:${p.id}:$version", it) }
    }
    val url = "https://websim.com/p/${p.id}"
    Box(railItemModifier().clip(RoundedCornerShape(16.dp)).tapNoRipple { open = true }, contentAlignment = Alignment.Center) {
        LucideIcon(Lucide.EllipsisVertical, 20.dp, if (c.dark) Color.White.copy(alpha = 0.7f) else Color(0xFF4B5563))
        if (open) dev.segually.websim.ui.components.AnchoredPopup(dev.segually.websim.ui.components.MenuSide.Beside, { open = false }) {
            Column(Modifier.popIn().width(200.dp).clip(RoundedCornerShape(8.dp)).background(if (c.dark) Color(0xFF1B1B1D) else Color.White).border(1.dp, if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB), RoundedCornerShape(8.dp)).padding(vertical = 4.dp)) {
                @Composable fun Item(label: String, icon: ImageVector, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().tapNoRipple { open = false; onClick() }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LucideIcon(icon, 16.dp, c.text); BasicText(label, style = wsText(14f, 20f, 400, c.text))
                }
                Item("View Source", Lucide.Code) { services.toggleTab("source") }
                if (hasData) Item("View Data", Lucide.Database) { showData = true }
                Item("Project Analytics", Lucide.ChartColumn) { services.toggleTab("stats") }
                if (mine) Item("Project Settings", Lucide.Settings) { services.toggleTab("settings") }
                Item("History", Lucide.History) { services.toggleTab("history") }
                Box(Modifier.fillMaxWidth().height(1.dp).background(if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB)))
                Item("Copy URL", Lucide.Copy) { clipboard.setText(androidx.compose.ui.text.AnnotatedString(url)); services.showToast("Link copied to clipboard") }
                Item("Open fullpage", Lucide.ExternalLink) { services.api.openExternal(url) }
                if (p.currentVersion != null) Item("Remix Project", Lucide.GitFork) { scope.launch { services.startBuilder(p.id, p.currentVersion, remix = true) } }
                if (version != null) Item(if (downloading) "Cancel download" else "Download", Lucide.Download) {
                    if (downloading) { downloadJob?.cancel(); downloading = false } else {
                        downloading = true
                        downloadJob = scope.launch {
                            try {
                                val (bytes, skipped) = services.api.projectZip(p.id, version)
                                val name = "${(p.title ?: "").replace(Regex("[^a-zA-Z0-9]"), "_").lowercase().ifEmpty { "project" }}_by_${p.createdBy?.username ?: "user"}.zip"
                                if (services.api.platform.saveFile(bytes, name, "application/zip")) {
                                    services.showToast(if (skipped > 0) "$skipped ${if (skipped == 1) "file isn’t" else "files aren’t"} in the zip: see SKIPPED.txt in it" else "Saved $name")
                                } else services.showToast("Couldn't save the zip")
                            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { services.showToast(e.message ?: "Couldn't download the project") }
                            finally { downloading = false }
                        }
                    }
                }
                if (canDelete && version != null) Item("Delete", Lucide.Trash2) { confirmDelete = true }
                Item("Report project", Lucide.Flag) { reporting = true }
            }
        }
    }
    if (reporting) ReportProjectDialog(p, services) { reporting = false }
    if (confirmDelete && version != null) ConfirmDialog(
        "Are you sure you want to delete this revision? This action cannot be undone.", "Delete",
        onCancel = { confirmDelete = false },
        onConfirm = {
            confirmDelete = false
            scope.launch {
                runCatching { services.api.deleteRevision(p.id, version) }
                    .onSuccess { services.ensureProject(p.id, force = true); services.projectCache[p.id]?.let { services.openProject = it } ?: run { services.openProject = null } }
                    .onFailure { services.showToast(it.message ?: "Couldn't delete the revision") }
            }
        },
    )
}

/** What the right-hand column shows for a rail tab other than Comments. */
@Composable
internal fun ProjectSidebarTab(tab: String, entry: ProjectEntry, services: AppServices, modifier: Modifier) {
    val p = entry.project ?: return
    val scope = rememberCoroutineScope()
    val version = entry.revision?.version ?: p.currentVersion ?: 1
    val chat = remember(p.id) { BuilderChat(services.api, scope, BuilderInfo(p.id, version, "", null)) }
    LaunchedEffect(tab, p.id) { if (tab == "source") chat.sourceVersion = version }
    Box(modifier) {
        androidx.compose.animation.Crossfade(tab, animationSpec = androidx.compose.animation.core.tween(150)) { tab ->
        when (tab) {
            "history" -> HistoryPane(chat, services) { services.projectTab = "source"; services.visitedTabs += "source" }
            "assets", "source" -> AssetsPane(chat, services)
            "settings" -> ProjectSettingsPane(chat, services) { services.openProject = null }
            "stats" -> ProjectStatsPane(p.id, p.stats.views, services)
            "build" -> BuildSidebar(p.id, version, services)
        }
        }
    }
}

/** The site confirms with the browser's native `confirm()`; this is its in-app equivalent. */
@Composable
private fun ConfirmDialog(message: String, action: String, onCancel: () -> Unit, onConfirm: () -> Unit) {
    dev.segually.websim.platform.ProjectOverlay.Cover()
    val c = WsTheme.colors
    androidx.compose.ui.window.Dialog(onDismissRequest = onCancel) {
        Column(Modifier.popIn().width(360.dp).clip(RoundedCornerShape(12.dp)).background(if (c.dark) Color(0xFF1B1B1D) else Color.White).padding(20.dp)) {
            BasicText(message, style = wsText(15f, 22f, 400, c.text))
            Row(Modifier.padding(top = 16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                Box(Modifier.height(36.dp).clip(RoundedCornerShape(6.dp)).background(if (c.dark) Color(0xFF262626) else Color(0xFFF0F0F3)).tapNoRipple(onCancel).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) { BasicText("Cancel", style = wsText(14f, 20f, 500, c.text)) }
                Box(Modifier.height(36.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFFE5484D)).tapNoRipple(onConfirm).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) { BasicText(action, style = wsText(14f, 20f, 500, Color.White)) }
            }
        }
    }
}

/**
 * The rail's Build tab. On desktop the site keeps the project page and shows the Build chat in the right column
 * (`useFeedEditAction`: `navigate(project, {state:{sidebarTab:"project/build", pinSidebar:true}})`); only mobile goes to `/edit`.
 */
@Composable
private fun BuildSidebar(projectId: String, version: Int, services: AppServices) {
    val scope = rememberCoroutineScope()
    var info by remember(projectId) { mutableStateOf<BuilderInfo?>(null) }
    var tab by remember(projectId) { mutableStateOf("build") }
    LaunchedEffect(projectId) {
        runCatching { services.builderSession(projectId, version) }
            .onSuccess { info = it }
            .onFailure { services.showToast("Couldn't start the builder"); services.projectTab = "comments" }
    }
    val i = info ?: return
    val chat = remember(i) { BuilderChat(services.api, scope, i) }
    androidx.compose.runtime.DisposableEffect(chat) { chat.start(); onDispose { chat.stop() } }
    LaunchedEffect(chat) { chat.adopt(version) }
    // The site shows the build session's live preview in the page's frame while this panel is open, and follows each new revision.
    FollowSavedRevisions(chat, services)
    // Local agent: when the revision in focus changes (a History row, the page's own switcher), the workspace is reset to it.
    val focused = services.openProject?.takeIf { it.project?.id == projectId }?.revision?.version
    LaunchedEffect(focused) { focused?.let { chat.reseed(it) } }
    val live = chat.livePreview()
    LaunchedEffect(live?.spec) { services.buildPreview = live }
    androidx.compose.runtime.DisposableEffect(projectId) { onDispose { services.buildPreview = null } }
    BuilderPanel(chat, services, tab) { tab = it }
}
