package dev.segually.websim.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.X
import dev.segually.websim.data.AppServices
import dev.segually.websim.platform.Preferences
import dev.segually.websim.platform.ProjectOverlay
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.components.tapNoRipple
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Where the desktop rail sits (drag its empty space to move it, like the Windows taskbar). */
enum class RailEdge { Left, Right, Top, Bottom; val vertical: Boolean get() = this == Left || this == Right }

/** Where a group of panels lives: against one of the four sides of the page, or floating above it. */
enum class DockZone {
    /** Left / Right: full-height columns. Top / Bottom: bands across the whole window. */
    Left, Right, Top, Bottom,
    /** The corners and middle: a column's own top or bottom, or the page's own top or bottom between the columns. */
    TopLeft, TopCenter, TopRight, BottomLeft, BottomCenter, BottomRight,
    Float;
    val key: String get() = when (this) { Left -> "L"; Right -> "R"; Top -> "T"; Bottom -> "B"; TopLeft -> "TL"; TopCenter -> "TC"; TopRight -> "TR"; BottomLeft -> "BL"; BottomCenter -> "BC"; BottomRight -> "BR"; Float -> "F" }
}

/** Content a page hands to the dock for one of its panels. */
class PanelEntry(val owner: Any, val content: @Composable () -> Unit)

/** True inside [DesktopShell]: pages hand their side panels to the dock instead of drawing them. */
val LocalInDock = androidx.compose.runtime.compositionLocalOf { false }

/** Hands [content] to the dock as panel [kind] while this is composed. */
@Composable
fun RegisterPanel(kind: PanelKind, content: @Composable () -> Unit) {
    val owner = remember { Any() }
    val latest = rememberUpdatedState(content)
    androidx.compose.runtime.DisposableEffect(kind, owner) {
        DesktopDock.contents[kind] = PanelEntry(owner) { latest.value() }
        onDispose { if (DesktopDock.contents[kind]?.owner === owner) DesktopDock.contents.remove(kind) }
    }
}

/** The tab key `AppServices.projectTab` uses for each project panel. */
fun PanelKind.tabKey(): String? = when (this) {
    PanelKind.Comments -> "comments"; PanelKind.Build -> "build"; PanelKind.History -> "history"; PanelKind.Assets -> "assets"
    PanelKind.ProjectSettings -> "settings"; PanelKind.Source -> "source"; PanelKind.Analytics -> "stats"
    else -> null
}
private fun kindOfTab(key: String) = PanelKind.entries.firstOrNull { it.tabKey() == key }

/**
 * Panels that share a place are one tab group, whether or not each is showing: one shows, the others are tabs on its
 * (hidden until you reach for it) tab bar. Moving the group moves them all; a single tab can be dragged out on its own.
 */
class DockGroup(key: String, zone: DockZone) {
    var key by mutableStateOf(key)
    var zone by mutableStateOf(zone)
    val tabs = mutableStateListOf<PanelKind>()
    var active by mutableStateOf<PanelKind?>(null)
    var shown by mutableStateOf(false)
    /** The floating window, dp, relative to the shell. */
    var fx by mutableStateOf(80f)
    var fy by mutableStateOf(80f)
    var fw by mutableStateOf(380f)
    var fh by mutableStateOf(520f)
}

/** The desktop layout's movable rail and dockable panel groups. Layout is saved with the app's preferences. */
object DesktopDock {
    private var store: Preferences? = null
    private var savedRail by mutableStateOf(RailEdge.Right)
    /** Developer setting "Panel docking" off: the rail and every panel stay on the right, nothing can be dragged. */
    val locked: Boolean get() = !dev.segually.websim.data.DevSettings.docking
    val railEdge: RailEdge get() = if (locked) RailEdge.Right else savedRail
    val groups = mutableStateListOf<DockGroup>()
    /** Panels pages have handed over (the project's tabs while one is open, the builder chat while building). */
    val contents = mutableStateMapOf<PanelKind, PanelEntry>()
    var services: AppServices? = null
    private var nextFloat = 1
    private val home = mutableMapOf<PanelKind, String>()
    /** Width of the left/right groups and height of the top/bottom ones, dp. */
    val sizes = mutableStateMapOf<DockZone, Float>().apply { DockZone.entries.forEach { put(it, if (it == DockZone.Left || it == DockZone.Right) 400f else 300f) } }
    var last by mutableStateOf(PanelKind.Projects); private set

    /** The rail is being dragged; the shell previews where it will land. */
    var railPreview by mutableStateOf<RailEdge?>(null)
    /** A panel is being dragged or resized: the page's embedded browser steps aside so it can't swallow the pointer. */
    var interacting by mutableStateOf(false)
    var dragging by mutableStateOf<String?>(null)
    var dockPreview by mutableStateOf<DockZone?>(null)
    var ghost by mutableStateOf<Pair<String, Offset>?>(null)
    /** The shell's top-left in the window (px) and size (dp); drags report window positions. */
    var shellOrigin = Offset.Zero
    var shellWidthDp = 1000f
    var shellHeightDp = 700f
    internal var dragFrom = Offset.Zero
    internal var dragMoved = false

    init { rebuild() }

    private fun zoneKey(z: DockZone) = if (z == DockZone.Float) "F${nextFloat++}" else z.key
    private fun zoneOfKey(k: String) = DockZone.entries.firstOrNull { it != DockZone.Float && it.key == k } ?: DockZone.Float

    /** Groups from where each panel last lived; panels never moved share the right-hand group. */
    private fun rebuild() {
        groups.clear()
        PanelKind.entries.forEach { k ->
            val key = if (locked) "R" else home[k] ?: "R"
            val g = groups.firstOrNull { it.key == key } ?: DockGroup(key, zoneOfKey(key)).also { groups.add(it) }
            g.tabs.add(k)
        }
    }

    fun groupOf(k: PanelKind): DockGroup = groups.first { k in it.tabs }
    fun groupAt(z: DockZone) = groups.firstOrNull { it.zone == z }
    /** A panel exists when its content does (the project's tabs only while a project is open). */
    fun available(k: PanelKind): Boolean = when (k) {
        PanelKind.Notifications, PanelKind.Likes, PanelKind.Projects -> true
        PanelKind.Source, PanelKind.Analytics -> contents.containsKey(k) && services?.visitedTabs?.contains(k.tabKey()) == true
        else -> contents.containsKey(k)
    }
    fun tabsOf(g: DockGroup) = g.tabs.filter { available(it) }
    fun isVisible(g: DockGroup) = g.shown && g.active?.let { available(it) } == true
    fun visibleAt(z: DockZone) = groups.firstOrNull { it.zone == z && isVisible(it) }
    fun isShown(k: PanelKind) = groups.any { isVisible(it) && it.active == k }
    val anyOpen: Boolean get() = groups.any { isVisible(it) }
    val anyFloating: Boolean get() = groups.any { it.zone == DockZone.Float && isVisible(it) }

    fun attach(prefs: Preferences?) {
        if (store === prefs) return
        store = prefs ?: return
        prefs.get("dock.rail")?.let { v -> RailEdge.entries.firstOrNull { it.name == v }?.let { savedRail = it } }
        PanelKind.entries.forEach { k -> prefs.get("dock.home.${k.name}")?.takeIf { v -> DockZone.entries.any { it != DockZone.Float && it.key == v } }?.let { home[k] = it } }
        DockZone.entries.filter { it != DockZone.Float }.forEach { z -> prefs.get("dock.size.${z.name}")?.toFloatOrNull()?.let { sizes[z] = it.coerceIn(160f, 1600f) } }
        rebuild()
    }

    fun moveRail(edge: RailEdge) { if (locked) return; savedRail = edge; store?.put("dock.rail", edge.name) }
    /** The developer setting changed: regroup (everything on the right while locked, the saved places otherwise), keeping what is open. */
    fun reflow() {
        val open = groups.filter { isVisible(it) }.mapNotNull { it.active }
        rebuild()
        open.forEach { k -> groupOf(k).let { g -> g.shown = true; g.active = k } }
    }
    fun save() {
        val s = store ?: return
        if (!locked) groups.forEach { g -> g.tabs.forEach { k -> s.put("dock.home.${k.name}", if (g.zone == DockZone.Float) "R" else g.key) } }
        sizes.forEach { (z, v) -> s.put("dock.size.${z.name}", v.toString()) }
    }

    private fun otherProjectTab(except: DockGroup?): String? = groups.firstOrNull { it !== except && isVisible(it) && it.active?.tabKey() != null }?.active?.tabKey()

    /** Brings [k] forward in its group and shows the group. */
    fun activate(g: DockGroup, k: PanelKind) {
        g.shown = true; g.active = k
        if (k != PanelKind.Builder) last = k
        val key = k.tabKey()
        if (key != null) services?.projectTab = key
        else if (services?.projectTab != null && otherProjectTab(null) == null) services?.projectTab = null
    }
    /** Hides the whole group (its panels stay in it). */
    fun hide(g: DockGroup) {
        val wasProject = isVisible(g) && g.active?.tabKey() != null
        g.shown = false
        if (wasProject) services?.projectTab = otherProjectTab(g)
    }

    /** The rail's buttons: show the panel where it lives; the shown one hides; one behind another tab comes forward. */
    fun toggle(k: PanelKind) {
        val g = groupOf(k)
        if (isVisible(g) && g.active == k) hide(g) else activate(g, k)
        save()
    }
    fun toggleProjectTab(key: String) { kindOfTab(key)?.let { toggle(it) } }
    fun closeAll() { groups.toList().forEach { hide(it) } }
    fun toggleAny() { if (anyOpen) closeAll() else { activate(groupOf(last), last); save() } }
    fun raise(g: DockGroup) { if (groups.lastOrNull() !== g && groups.remove(g)) groups.add(g) }

    /** The page's project tab changed (the rail, the pinned list, a link inside a page…): show it. */
    fun applyProjectTab(tab: String?) {
        if (tab == null) { groups.forEach { if (isVisible(it) && it.active?.tabKey() != null) it.shown = false }; return }
        val k = kindOfTab(tab) ?: return
        val g = groupOf(k)
        if (g.shown && g.active == k) return
        g.shown = true; g.active = k
    }
    /** The builder page appeared: its chat panel shows where it lives. */
    fun showBuilder() { val g = groupOf(PanelKind.Builder); g.shown = true; g.active = PanelKind.Builder }

    private fun dropEmpty(g: DockGroup) { if (g.tabs.isEmpty()) groups.remove(g) }

    /** Moves a whole group (all its panels, showing or not) to [zone], joining the group already there; [at] is the drop point for a floating one, shell dp. */
    fun moveGroup(g: DockGroup, zone: DockZone, at: Offset?) {
        if (locked) return
        if (zone == g.zone && zone != DockZone.Float) return
        if (zone == DockZone.Float) {
            if (g.zone != DockZone.Float) { g.zone = DockZone.Float; g.key = zoneKey(zone) }
            at?.let { g.fx = it.x - g.fw / 2; g.fy = it.y - 15f }
            raise(g); return
        }
        val existing = groupAt(zone)
        if (existing == null) { g.zone = zone; g.key = zoneKey(zone) }
        else {
            g.tabs.forEach { if (it !in existing.tabs) existing.tabs.add(it) }
            if (g.shown) { existing.shown = true; existing.active = g.active ?: existing.active }
            groups.remove(g)
        }
    }
    /** Moves one panel on its own. */
    fun moveTab(g: DockGroup, k: PanelKind, zone: DockZone, at: Offset?) {
        if (locked) return
        if (tabsOf(g).size <= 1 && g.tabs.size == 1) { moveGroup(g, zone, at); return }
        if (zone == g.zone && zone != DockZone.Float) return
        g.tabs.remove(k)
        val wasActive = g.active == k
        if (wasActive) g.active = tabsOf(g).firstOrNull() ?: g.tabs.firstOrNull()
        val target = if (zone == DockZone.Float) null else groupAt(zone)
        val dest = target ?: DockGroup(zoneKey(zone), zone).also {
            if (zone == DockZone.Float) { val n = groups.count { f -> f.zone == DockZone.Float }; it.fx = at?.let { p -> p.x - it.fw / 2 } ?: (80f + 24f * n); it.fy = at?.let { p -> p.y - 15f } ?: (80f + 24f * n) }
            groups.add(it)
        }
        dest.tabs.add(k)
        if (wasActive && g.shown) { dest.shown = true; dest.active = k }
        dropEmpty(g)
    }

    /** Menus that grow out of the rail's avatar / credits button: where they sit inside the window. */
    fun menuAlignment(): Alignment = when (railEdge) {
        RailEdge.Right -> Alignment.BottomEnd
        RailEdge.Left -> Alignment.BottomStart
        RailEdge.Top -> Alignment.TopEnd
        RailEdge.Bottom -> Alignment.BottomEnd
    }
    fun menuPadding(thickness: Dp, endInset: Dp, startInset: Dp, topInset: Dp, bottomInset: Dp, gap: Dp = 10.dp): androidx.compose.foundation.layout.PaddingValues = when (railEdge) {
        RailEdge.Right -> androidx.compose.foundation.layout.PaddingValues(end = thickness + endInset + 1.5.dp, bottom = gap + bottomInset)
        RailEdge.Left -> androidx.compose.foundation.layout.PaddingValues(start = thickness + startInset + 1.5.dp, bottom = gap + bottomInset)
        RailEdge.Top -> androidx.compose.foundation.layout.PaddingValues(end = gap + endInset, top = thickness + topInset + 1.5.dp)
        RailEdge.Bottom -> androidx.compose.foundation.layout.PaddingValues(end = gap + endInset, bottom = thickness + bottomInset + 1.5.dp)
    }
}

/** What the page inside the shell may use: its width and the window insets it still touches. */
class DockArea(val width: Dp, val top: Dp, val bottom: Dp, val start: Dp, val end: Dp)

val RailThickness = 60.dp
private val MinContentW = 360.dp
private val MinContentH = 240.dp

/** Whether the rail runs top to bottom (left/right edge) or left to right (top/bottom edge). */
val LocalRailVertical = androidx.compose.runtime.compositionLocalOf { true }

/** A 48dp tool button's size along the rail. */
@Composable
fun railItemModifier(): Modifier = if (LocalRailVertical.current) Modifier.fillMaxWidth().height(48.dp) else Modifier.width(48.dp).fillMaxHeight()

/** A column on a vertical rail, a row on a horizontal one. */
@Composable
fun RailStack(modifier: Modifier = Modifier, spacing: Dp = 0.dp, content: @Composable () -> Unit) {
    if (LocalRailVertical.current) Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(spacing)) { content() }
    else Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing)) { content() }
}

/**
 * The signed-in desktop frame: the rail on any edge, panel groups docked on any side of the page, floating groups above it.
 * Everything that is a "page" (home, builder, profile, project) lives in [content] and so sits beside them, not under.
 */
@Composable
fun DesktopShell(
    services: AppServices,
    account: AccountUi,
    topInset: Dp, bottomInset: Dp, startInset: Dp, endInset: Dp,
    content: @Composable (DockArea) -> Unit,
) {
    val edge = DesktopDock.railEdge
    DesktopDock.services = services
    LaunchedEffect(services.projectTab) { DesktopDock.applyProjectTab(services.projectTab) }
    // Moving the page's browser out of the way while the rail or a panel is being dragged.
    if (DesktopDock.railPreview != null || DesktopDock.interacting) ProjectOverlay.Cover()
    // A floating panel can't be drawn over the embedded browser, so the browser steps aside while one is open.
    if (DesktopDock.anyFloating) ProjectOverlay.Cover()
    var shellPos by remember { mutableStateOf(Offset.Zero) }
    var shellSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize().onGloballyPositioned { shellPos = it.positionInRoot(); DesktopDock.shellOrigin = shellPos; shellSize = it.size }) {
        val inner = @Composable {
            Box(Modifier.fillMaxSize()) { GroupArea(services, edge, topInset, bottomInset, startInset, endInset, density.density, content) }
        }
        val rail = @Composable {
            val onDrag: (Offset?) -> Unit = { root ->
                if (root == null) {
                    DesktopDock.railPreview?.let { DesktopDock.moveRail(it) }
                    DesktopDock.railPreview = null
                } else {
                    val p = root - shellPos
                    val w = shellSize.width.toFloat(); val h = shellSize.height.toFloat()
                    val d = listOf(RailEdge.Left to p.x, RailEdge.Right to w - p.x, RailEdge.Top to p.y, RailEdge.Bottom to h - p.y)
                    DesktopDock.railPreview = d.minByOrNull { it.second }?.first
                }
            }
            DesktopRail(services, account, edge, topInset, bottomInset, startInset, endInset, onDrag)
        }
        when (edge) {
            RailEdge.Right -> Row(Modifier.fillMaxSize()) { Box(Modifier.weight(1f).fillMaxHeight()) { inner() }; rail() }
            RailEdge.Left -> Row(Modifier.fillMaxSize()) { rail(); Box(Modifier.weight(1f).fillMaxHeight()) { inner() } }
            RailEdge.Top -> Column(Modifier.fillMaxSize()) { rail(); Box(Modifier.weight(1f).fillMaxWidth()) { inner() } }
            RailEdge.Bottom -> Column(Modifier.fillMaxSize()) { Box(Modifier.weight(1f).fillMaxWidth()) { inner() }; rail() }
        }
        // Floating groups sit above everything in the shell.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            DesktopDock.shellWidthDp = maxWidth.value; DesktopDock.shellHeightDp = maxHeight.value
            DesktopDock.groups.toList().forEach { g ->
                if (g.zone == DockZone.Float && DesktopDock.isVisible(g)) androidx.compose.runtime.key(g.key) { FloatingGroup(g, services, maxWidth, maxHeight, density.density) }
            }
            DockDropPreview()
        }
        DesktopDock.ghost?.let { (label, p) ->
            val c = WsTheme.colors
            Box(Modifier.offset((p.x - 70).dp, (p.y - 15).dp).size(140.dp, 30.dp).shadow(8.dp, RoundedCornerShape(6.dp)).clip(RoundedCornerShape(6.dp)).background(if (c.dark) Color(0xFF262626) else Color.White).border(1.dp, Color(0xFF3B82F6), RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                BasicText(label, maxLines = 1, style = wsText(12f, 16f, 600, c.text))
            }
        }
        // Where the rail will land.
        DesktopDock.railPreview?.let { target ->
            val shade = Color(0xFF3B82F6).copy(alpha = 0.25f)
            val m = when (target) {
                RailEdge.Left -> Modifier.align(Alignment.CenterStart).width(RailThickness).fillMaxHeight()
                RailEdge.Right -> Modifier.align(Alignment.CenterEnd).width(RailThickness).fillMaxHeight()
                RailEdge.Top -> Modifier.align(Alignment.TopCenter).height(RailThickness).fillMaxWidth()
                RailEdge.Bottom -> Modifier.align(Alignment.BottomCenter).height(RailThickness).fillMaxWidth()
            }
            Box(m.background(shade).border(2.dp, Color(0xFF3B82F6)))
        }
    }
}

/** The area beside the rail: docked groups on the four sides (top and bottom span the full width), the page in the middle. */
@Composable
private fun GroupArea(
    services: AppServices, edge: RailEdge,
    topInset: Dp, bottomInset: Dp, startInset: Dp, endInset: Dp,
    d: Float,
    content: @Composable (DockArea) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        fun g(z: DockZone) = DesktopDock.visibleAt(z)
        val gL = g(DockZone.Left); val gR = g(DockZone.Right); val gT = g(DockZone.Top); val gB = g(DockZone.Bottom)
        val gTL = g(DockZone.TopLeft); val gBL = g(DockZone.BottomLeft); val gTR = g(DockZone.TopRight); val gBR = g(DockZone.BottomRight)
        val gTC = g(DockZone.TopCenter); val gBC = g(DockZone.BottomCenter)
        val leftCol = gL != null || gTL != null || gBL != null
        val rightCol = gR != null || gTR != null || gBR != null
        // The page keeps a minimum size; the groups give way.
        var wBudget = (maxWidth - MinContentW).coerceAtLeast(0.dp)
        fun side(z: DockZone): Dp = (DesktopDock.sizes[z] ?: 400f).dp.coerceAtMost(wBudget).also { wBudget -= it }
        val wL = if (leftCol) side(DockZone.Left) else 0.dp
        val wR = if (rightCol) side(DockZone.Right) else 0.dp
        var hBudget = (maxHeight - MinContentH).coerceAtLeast(0.dp)
        fun band(z: DockZone): Dp = (DesktopDock.sizes[z] ?: 300f).dp.coerceAtMost(hBudget).also { hBudget -= it }
        val hT = if (gT != null) band(DockZone.Top) else 0.dp
        val hB = if (gB != null) band(DockZone.Bottom) else 0.dp
        val rowH = maxHeight - hT - hB
        // Heights of the corner and middle groups inside the row between the bands.
        fun inRow(z: DockZone, others: Int): Dp = (DesktopDock.sizes[z] ?: 300f).dp.coerceAtMost(((rowH - 120.dp) / others).coerceAtLeast(0.dp))
        // The rail already took its side's inset; whatever touches a window edge without the rail or a group keeps it.
        val topOpen = edge != RailEdge.Top && gT == null
        val bottomOpen = edge != RailEdge.Bottom && gB == null
        val area = DockArea(
            width = maxWidth - wL - wR,
            top = if (topOpen && gTC == null) topInset else 0.dp,
            bottom = if (bottomOpen && gBC == null) bottomInset else 0.dp,
            start = if (edge == RailEdge.Left || leftCol) 0.dp else startInset,
            end = if (edge == RailEdge.Right || rightCol) 0.dp else endInset,
        )
        /** A column or the middle: [top], [fill] and [bottom] stacked; the one that fills takes what the others leave. */
        @Composable
        fun Stack(modifier: Modifier, top: DockGroup?, fill: DockGroup?, bottom: DockGroup?, topZone: DockZone, bottomZone: DockZone) {
            val n = listOfNotNull(top, bottom).size.coerceAtLeast(1)
            Column(modifier) {
                listOf(top to topZone, fill to null, bottom to bottomZone).forEach { (grp, z) ->
                    if (grp == null) return@forEach
                    val first = grp === (top ?: fill ?: bottom); val last = grp === (bottom ?: fill ?: top)
                    val pad = Modifier.padding(top = if (first && topOpen) topInset else 0.dp, bottom = if (last && bottomOpen) bottomInset else 0.dp)
                    val sized = if (z == null) Modifier.weight(1f).fillMaxWidth() else Modifier.fillMaxWidth().height(inRow(z, n))
                    GroupFrame(grp, services, sized.then(pad), d)
                }
            }
        }
        Column(Modifier.fillMaxSize()) {
            if (gT != null) GroupFrame(gT, services, Modifier.fillMaxWidth().height(hT).padding(top = if (edge != RailEdge.Top) topInset else 0.dp), d)
            Row(Modifier.weight(1f).fillMaxWidth()) {
                if (leftCol) {
                    val fill = gL ?: gBL ?: gTL
                    Stack(Modifier.width(wL).fillMaxHeight(), gTL.takeIf { it !== fill }, fill, gBL.takeIf { it !== fill }, DockZone.TopLeft, DockZone.BottomLeft)
                }
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    if (gTC != null) GroupFrame(gTC, services, Modifier.fillMaxWidth().height(inRow(DockZone.TopCenter, listOfNotNull(gTC, gBC).size)).padding(top = if (topOpen) topInset else 0.dp), d)
                    Box(Modifier.weight(1f).fillMaxWidth()) { androidx.compose.runtime.CompositionLocalProvider(LocalInDock provides true) { content(area) } }
                    if (gBC != null) GroupFrame(gBC, services, Modifier.fillMaxWidth().height(inRow(DockZone.BottomCenter, listOfNotNull(gTC, gBC).size)).padding(bottom = if (bottomOpen) bottomInset else 0.dp), d)
                }
                if (rightCol) {
                    val fill = gR ?: gBR ?: gTR
                    Stack(Modifier.width(wR).fillMaxHeight(), gTR.takeIf { it !== fill }, fill, gBR.takeIf { it !== fill }, DockZone.TopRight, DockZone.BottomRight)
                }
            }
            if (gB != null) GroupFrame(gB, services, Modifier.fillMaxWidth().height(hB).padding(bottom = if (edge != RailEdge.Bottom) bottomInset else 0.dp), d)
        }
    }
}

private fun panelTitle(k: PanelKind) = when (k) {
    PanelKind.Notifications -> "Notifications"; PanelKind.Likes -> "Likes"; PanelKind.Projects -> "Projects"; PanelKind.Comments -> "Comments"
    PanelKind.Build -> "Build"; PanelKind.History -> "History"; PanelKind.Assets -> "Assets"; PanelKind.ProjectSettings -> "Settings"
    PanelKind.Source -> "Source"; PanelKind.Analytics -> "Analytics"; PanelKind.Builder -> "Builder"
}

@Composable
private fun PanelBody(k: PanelKind, services: AppServices) {
    when (k) {
        PanelKind.Notifications -> NotificationsPanel(services, onClose = { DesktopDock.toggle(k) }, header = false)
        PanelKind.Likes -> LikesPanel(services)
        PanelKind.Projects -> ProjectsPanel(services)
        else -> DesktopDock.contents[k]?.content?.invoke()
    }
}

/** Window position (px) → shell coordinates in dp. */
private fun toShell(p: Offset, d: Float) = Offset((p.x - DesktopDock.shellOrigin.x) / d, (p.y - DesktopDock.shellOrigin.y) / d)

/**
 * Where a dragged panel would dock. Right against a window edge: that whole side (a column, or a band across everything).
 * A little further in from the top or bottom: the left, middle or right third of that edge, which only takes that column
 * or the page's own width.
 */
private fun zoneAt(p: Offset): DockZone? {
    val strip = 28f; val band = 130f
    val w = DesktopDock.shellWidthDp; val h = DesktopDock.shellHeightDp
    val edges = listOf(DockZone.Left to p.x, DockZone.Right to w - p.x, DockZone.Top to p.y, DockZone.Bottom to h - p.y).filter { it.second < strip }
    edges.minByOrNull { it.second }?.let { return it.first }
    val col = when { p.x < w / 3 -> 0; p.x < w * 2 / 3 -> 1; else -> 2 }
    return when {
        p.y < band && p.y <= h - p.y -> listOf(DockZone.TopLeft, DockZone.TopCenter, DockZone.TopRight)[col]
        h - p.y < band -> listOf(DockZone.BottomLeft, DockZone.BottomCenter, DockZone.BottomRight)[col]
        else -> null
    }
}

/** A drag handle: reports the pointer in window coordinates. */
@Composable
private fun Modifier.groupDrag(onStart: (Offset) -> Unit, onMove: (Offset, Offset) -> Unit, onEnd: (Offset) -> Unit): Modifier {
    var origin by remember { mutableStateOf(Offset.Zero) }
    var last by remember { mutableStateOf(Offset.Zero) }
    val s = rememberUpdatedState(onStart); val m = rememberUpdatedState(onMove); val e = rememberUpdatedState(onEnd)
    if (DesktopDock.locked) return this
    return this.onGloballyPositioned { origin = it.positionInRoot() }.pointerInput(Unit) {
        detectDragGestures(
            onDragStart = { last = origin + it; s.value(last) },
            onDragEnd = { e.value(last) }, onDragCancel = { e.value(last) },
            onDrag = { change, amount -> change.consume(); last = origin + change.position; m.value(last, amount) },
        )
    }
}

private fun dragStart(g: DockGroup, p: Offset, d: Float) {
    DesktopDock.interacting = true; DesktopDock.dragging = g.key
    DesktopDock.dragFrom = toShell(p, d); DesktopDock.dragMoved = false
    if (g.zone == DockZone.Float) DesktopDock.raise(g)
}

/** [k] is the tab being dragged, or null when it is the whole group. */
private fun dragMove(g: DockGroup, k: PanelKind?, p: Offset, delta: Offset, d: Float) {
    val sp = toShell(p, d)
    val whole = k == null || DesktopDock.tabsOf(g).size <= 1
    if (!DesktopDock.dragMoved) {
        if ((sp - DesktopDock.dragFrom).getDistance() < 24f) return
        DesktopDock.dragMoved = true
    }
    if (g.zone == DockZone.Float && whole && k == null) { g.fx += delta.x / d; g.fy += delta.y / d }
    else DesktopDock.ghost = (if (whole && DesktopDock.tabsOf(g).size > 1) "${DesktopDock.tabsOf(g).size} panels" else panelTitle(k ?: g.active ?: g.tabs.first())) to sp
    DesktopDock.dockPreview = zoneAt(sp)?.takeIf { !(whole && it == g.zone) }
}

private fun dragEnd(g: DockGroup, k: PanelKind?, p: Offset, d: Float) {
    val sp = toShell(p, d)
    val zone = zoneAt(sp)
    val moved = DesktopDock.dragMoved
    DesktopDock.interacting = false; DesktopDock.dragging = null; DesktopDock.ghost = null; DesktopDock.dockPreview = null; DesktopDock.dragMoved = false
    if (!moved) return
    val whole = k == null || DesktopDock.tabsOf(g).size <= 1
    if (whole) { if (g.zone == DockZone.Float) { if (zone != null) DesktopDock.moveGroup(g, zone, sp) } else DesktopDock.moveGroup(g, zone ?: DockZone.Float, sp) }
    else DesktopDock.moveTab(g, k!!, zone ?: DockZone.Float, sp)
    DesktopDock.save()
}

@Composable
private fun TitleButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val dark = WsTheme.colors.dark
    Box(
        Modifier.size(20.dp).hoverable(src).clip(RoundedCornerShape(4.dp)).background(if (hovered) (if (dark) Color(0xFF2A2A2A) else Color(0xFFE5E7EB)) else Color.Transparent).tapNoRipple(onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** One group of panels: a tab bar on top (always there) and the active panel under it. */
@Composable
private fun GroupFrame(g: DockGroup, services: AppServices, modifier: Modifier, d: Float) {
    val c = WsTheme.colors
    Box(modifier.background(c.page)) {
        Column(Modifier.fillMaxSize()) {
            GroupTabBar(g, d)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                g.active?.let { a -> androidx.compose.runtime.key(a) { Box(Modifier.fillMaxSize()) { PanelBody(a, services) } } }
            }
        }
        if (g.zone != DockZone.Float) ZoneEdge(g.zone, d)
    }
}

/** Which edge of a group a resize handle sits on. */
private enum class Side { Start, End, Top, Bottom }

/** The draggable edges of a docked group next to the page; drag to resize ([DesktopDock.sizes] holds the widths of the columns and the heights of the rest). */
@Composable
private fun BoxScope.ZoneEdge(zone: DockZone, d: Float) {
    val col = when (zone) { DockZone.Left, DockZone.TopLeft, DockZone.BottomLeft -> DockZone.Left; DockZone.Right, DockZone.TopRight, DockZone.BottomRight -> DockZone.Right; else -> null }
    val outerLeft = col == DockZone.Left
    // Width of the column: its inner edge.
    if (col != null) ResizeEdge(if (outerLeft) Side.End else Side.Start, col, d)
    // Height: the edge facing the group's neighbour above or below.
    when (zone) {
        DockZone.Top -> ResizeEdge(Side.Bottom, zone, d)
        DockZone.Bottom -> ResizeEdge(Side.Top, zone, d)
        DockZone.TopLeft, DockZone.TopCenter, DockZone.TopRight -> ResizeEdge(Side.Bottom, zone, d)
        DockZone.BottomLeft, DockZone.BottomCenter, DockZone.BottomRight -> ResizeEdge(Side.Top, zone, d)
        else -> {}
    }
}

@Composable
private fun BoxScope.ResizeEdge(side: Side, key: DockZone, d: Float) {
    val c = WsTheme.colors
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    var active by remember { mutableStateOf(false) }
    val line = if (c.dark) Color.White.copy(alpha = 0.2f) else Color(0xFFE5E7EB)
    val place = when (side) {
        Side.End -> Modifier.align(Alignment.CenterEnd).width(5.dp).fillMaxHeight()
        Side.Start -> Modifier.align(Alignment.CenterStart).width(5.dp).fillMaxHeight()
        Side.Bottom -> Modifier.align(Alignment.BottomCenter).height(5.dp).fillMaxWidth()
        Side.Top -> Modifier.align(Alignment.TopCenter).height(5.dp).fillMaxWidth()
    }
    val sideways = side == Side.Start || side == Side.End
    Box(
        place.hoverable(src).pointerInput(side, key) {
            detectDragGestures(
                onDragStart = { active = true; DesktopDock.interacting = true },
                onDragEnd = { active = false; DesktopDock.interacting = false; DesktopDock.save() },
                onDragCancel = { active = false; DesktopDock.interacting = false; DesktopDock.save() },
                onDrag = { change, a ->
                    change.consume()
                    val delta = when (side) { Side.End -> a.x; Side.Start -> -a.x; Side.Bottom -> a.y; Side.Top -> -a.y } / d
                    DesktopDock.sizes[key] = ((DesktopDock.sizes[key] ?: 400f) + delta).coerceIn(160f, 1600f)
                },
            )
        },
        contentAlignment = Alignment.Center,
    ) {
        val lit = hovered || active
        val thick = if (lit) 3.dp else 1.dp
        Box((if (sideways) Modifier.width(thick).fillMaxHeight() else Modifier.height(thick).fillMaxWidth()).background(if (lit) Color(0xFF3B82F6) else line))
    }
}

@Composable
private fun GroupTabBar(g: DockGroup, d: Float) {
    val c = WsTheme.colors
    val line = if (c.dark) Color.White.copy(alpha = 0.12f) else Color(0xFFE5E7EB)
    Column(Modifier.fillMaxWidth().background(c.page)) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(38.dp).padding(horizontal = 6.dp)) {
          val room = maxWidth
          Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.widthIn(max = (room - 60.dp).coerceAtLeast(40.dp)).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                DesktopDock.tabsOf(g).forEach { k -> androidx.compose.runtime.key(k) { GroupTab(g, k, d) } }
            }
            // The empty part of the bar moves the whole group.
            Box(
                Modifier.weight(1f).fillMaxHeight().groupDrag(
                    onStart = { dragStart(g, it, d) },
                    onMove = { p, dd -> dragMove(g, null, p, dd, d) },
                    onEnd = { dragEnd(g, null, it, d) },
                ),
            )
            TitleButton({ DesktopDock.hide(g) }) { LucideIcon(Lucide.X, 14.dp, if (c.dark) Color(0xFF9CA3AF) else Color(0xFF6B7280)) }
          }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(line))
    }
}

@Composable
private fun GroupTab(g: DockGroup, k: PanelKind, d: Float) {
    val c = WsTheme.colors
    val on = g.active == k
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val ink = if (on) c.text else (if (c.dark) Color(0xFF9CA3AF) else Color(0xFF6B7280))
    val hover = if (c.dark) Color.White.copy(alpha = 0.08f) else Color(0xFFF3F4F6)
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier.height(30.dp).hoverable(src).clip(shape)
            .background(when { on -> if (c.dark) Color.White.copy(alpha = 0.12f) else Color(0xFFE5E7EB).copy(alpha = 0.7f); hovered -> hover; else -> Color.Transparent })
            .tapNoRipple { DesktopDock.activate(g, k) }
            .groupDrag(
                onStart = { dragStart(g, it, d) },
                onMove = { p, dd -> dragMove(g, k, p, dd, d) },
                onEnd = { dragEnd(g, k, it, d) },
            ).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(panelTitle(k), maxLines = 1, style = wsText(13f, 18f, if (on) 600 else 500, ink))
    }
}

@Composable
private fun FloatingGroup(g: DockGroup, services: AppServices, shellW: Dp, shellH: Dp, d: Float) {
    val c = WsTheme.colors
    // Keep it reachable if the window shrank.
    val w = g.fw.coerceAtMost(shellW.value).coerceAtLeast(260f.coerceAtMost(shellW.value))
    val h = g.fh.coerceAtMost(shellH.value).coerceAtLeast(200f.coerceAtMost(shellH.value))
    val x = g.fx.coerceIn(0f, (shellW.value - w).coerceAtLeast(0f))
    val y = g.fy.coerceIn(0f, (shellH.value - h).coerceAtLeast(0f))
    val shape = RoundedCornerShape(8.dp)
    val cur = rememberUpdatedState(floatArrayOf(x, y, w, h))
    Box(
        Modifier.offset { IntOffset((x * d).roundToInt(), (y * d).roundToInt()) }.size(w.dp, h.dp)
            .shadow(16.dp, shape).clip(shape).background(c.page).border(1.dp, if (c.dark) Color(0xFF404040) else Color(0xFFD1D5DB), shape)
            .pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (e.changes.any { it.pressed }) DesktopDock.raise(g) } } },
    ) {
        GroupFrame(g, services, Modifier.fillMaxSize(), d)
        // Resize from every edge and corner.
        val grip = 5.dp; val corner = 14.dp
        FloatHandle(Modifier.align(Alignment.CenterStart).width(grip).fillMaxHeight().padding(vertical = corner), -1, 0, g, cur, d)
        FloatHandle(Modifier.align(Alignment.CenterEnd).width(grip).fillMaxHeight().padding(vertical = corner), 1, 0, g, cur, d)
        FloatHandle(Modifier.align(Alignment.TopCenter).height(grip).fillMaxWidth().padding(horizontal = corner), 0, -1, g, cur, d)
        FloatHandle(Modifier.align(Alignment.BottomCenter).height(grip).fillMaxWidth().padding(horizontal = corner), 0, 1, g, cur, d)
        FloatHandle(Modifier.align(Alignment.TopStart).size(corner), -1, -1, g, cur, d)
        FloatHandle(Modifier.align(Alignment.TopEnd).size(corner), 1, -1, g, cur, d)
        FloatHandle(Modifier.align(Alignment.BottomStart).size(corner), -1, 1, g, cur, d)
        FloatHandle(Modifier.align(Alignment.BottomEnd).size(corner), 1, 1, g, cur, d)
    }
}

/** One resize handle of a floating group; [sx]/[sy] say which side it moves (-1 left/top, 1 right/bottom, 0 none). */
@Composable
private fun FloatHandle(modifier: Modifier, sx: Int, sy: Int, g: DockGroup, cur: androidx.compose.runtime.State<FloatArray>, d: Float) {
    val start = remember { FloatArray(6) }
    val minW = 260f; val minH = 200f
    Box(
        modifier.pointerInput(sx, sy) {
            detectDragGestures(
                onDragStart = { val v = cur.value; for (i in 0..3) start[i] = v[i]; start[4] = 0f; start[5] = 0f; DesktopDock.interacting = true },
                onDragEnd = { DesktopDock.interacting = false },
                onDragCancel = { DesktopDock.interacting = false },
                onDrag = { change, amount ->
                    change.consume()
                    start[4] += amount.x / d; start[5] += amount.y / d
                    val dx = start[4]; val dy = start[5]
                    g.fx = start[0]; g.fy = start[1]; g.fw = start[2]; g.fh = start[3]
                    if (sx == 1) g.fw = (start[2] + dx).coerceAtLeast(minW)
                    if (sx == -1) { val nw = (start[2] - dx).coerceAtLeast(minW); g.fx = start[0] + (start[2] - nw); g.fw = nw }
                    if (sy == 1) g.fh = (start[3] + dy).coerceAtLeast(minH)
                    if (sy == -1) { val nh = (start[3] - dy).coerceAtLeast(minH); g.fy = start[1] + (start[3] - nh); g.fh = nh }
                },
            )
        },
    )
}

/** The highlight shown while a panel is dragged: the region it would take. */
@Composable
private fun BoxWithConstraintsScope.DockDropPreview() {
    val zone = DesktopDock.dockPreview ?: return
    if (zone == DockZone.Float) return
    fun sz(z: DockZone) = (DesktopDock.sizes[z] ?: 300f).dp
    val leftOn = DockZone.entries.any { it in listOf(DockZone.Left, DockZone.TopLeft, DockZone.BottomLeft) && DesktopDock.visibleAt(it) != null }
    val rightOn = DockZone.entries.any { it in listOf(DockZone.Right, DockZone.TopRight, DockZone.BottomRight) && DesktopDock.visibleAt(it) != null }
    val colL = sz(DockZone.Left).coerceAtMost(maxWidth / 2); val colR = sz(DockZone.Right).coerceAtMost(maxWidth / 2)
    val inL = if (leftOn) colL else 0.dp; val inR = if (rightOn) colR else 0.dp
    val halfH = maxHeight / 2
    // x, y, width, height
    val r: List<Dp> = when (zone) {
        DockZone.Left -> listOf(0.dp, 0.dp, colL, maxHeight)
        DockZone.Right -> listOf(maxWidth - colR, 0.dp, colR, maxHeight)
        DockZone.Top -> listOf(0.dp, 0.dp, maxWidth, sz(zone).coerceAtMost(halfH))
        DockZone.Bottom -> sz(zone).coerceAtMost(halfH).let { listOf(0.dp, maxHeight - it, maxWidth, it) }
        DockZone.TopLeft -> listOf(0.dp, 0.dp, colL, sz(zone).coerceAtMost(halfH))
        DockZone.BottomLeft -> sz(zone).coerceAtMost(halfH).let { listOf(0.dp, maxHeight - it, colL, it) }
        DockZone.TopRight -> listOf(maxWidth - colR, 0.dp, colR, sz(zone).coerceAtMost(halfH))
        DockZone.BottomRight -> sz(zone).coerceAtMost(halfH).let { listOf(maxWidth - colR, maxHeight - it, colR, it) }
        DockZone.TopCenter -> listOf(inL, 0.dp, maxWidth - inL - inR, sz(zone).coerceAtMost(halfH))
        else -> sz(zone).coerceAtMost(halfH).let { listOf(inL, maxHeight - it, maxWidth - inL - inR, it) }
    }
    val shade = Color(0xFF3B82F6).copy(alpha = 0.2f)
    Box(Modifier.offset(r[0], r[1]).size(r[2], r[3]).background(shade).border(2.dp, Color(0xFF3B82F6)))
}
