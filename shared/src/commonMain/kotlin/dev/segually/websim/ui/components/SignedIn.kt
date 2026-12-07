package dev.segually.websim.ui.components

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.composed
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChartColumn
import com.composables.icons.lucide.Gem
import com.composables.icons.lucide.House
import com.composables.icons.lucide.Heart
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.LogOut
import com.composables.icons.lucide.MessageSquare
import com.composables.icons.lucide.Newspaper
import com.composables.icons.lucide.Radio
import com.composables.icons.lucide.Settings
import com.composables.icons.lucide.Star
import com.composables.icons.lucide.Trophy
import com.composables.icons.lucide.TrendingUp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import dev.segually.websim.theme.WsRadius
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.signedIn
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.WsIcons

/**
 * A tap target with no ripple. Targets smaller than 44dp get an invisible margin of up to 8dp per side that also counts for pointer hits
 * (nothing is laid out differently), so small icons and text links are easy to hit.
 */
fun Modifier.tapNoRipple(onClick: () -> Unit): Modifier =
    this.then(TapTargetElement(onClick))
        .semantics { role = androidx.compose.ui.semantics.Role.Button; this.onClick { onClick(); true } }

private class TapTargetElement(val onClick: () -> Unit) : androidx.compose.ui.node.ModifierNodeElement<TapTargetNode>() {
    override fun create() = TapTargetNode(onClick)
    override fun update(node: TapTargetNode) { node.onClick = onClick }
    override fun equals(other: Any?) = other is TapTargetElement && other.onClick == onClick
    override fun hashCode() = onClick.hashCode()
}

private class TapTargetNode(var onClick: () -> Unit) : Modifier.Node(),
    androidx.compose.ui.node.PointerInputModifierNode, androidx.compose.ui.node.LayoutAwareModifierNode {
    private var size = androidx.compose.ui.unit.IntSize.Zero
    private var downAt: androidx.compose.ui.geometry.Offset? = null
    private var moved = false

    override fun onRemeasured(size: androidx.compose.ui.unit.IntSize) { this.size = size }

    override val touchBoundsExpansion: androidx.compose.ui.node.TouchBoundsExpansion
        get() {
            val d = requireDensity()
            val target = with(d) { 44.dp.roundToPx() }
            val maxGrow = with(d) { 8.dp.roundToPx() }
            val x = ((target - size.width) / 2).coerceIn(0, maxGrow)
            val y = ((target - size.height) / 2).coerceIn(0, maxGrow)
            return androidx.compose.ui.node.TouchBoundsExpansion.Absolute(x, y, x, y)
        }

    override fun onPointerEvent(pointerEvent: androidx.compose.ui.input.pointer.PointerEvent, pass: androidx.compose.ui.input.pointer.PointerEventPass, bounds: androidx.compose.ui.unit.IntSize) {
        if (pass != androidx.compose.ui.input.pointer.PointerEventPass.Main) return
        val change = pointerEvent.changes.firstOrNull() ?: return
        val slop = with(requireDensity()) { 8.dp.toPx() }
        when (pointerEvent.type) {
            androidx.compose.ui.input.pointer.PointerEventType.Press -> if (!change.isConsumed) { downAt = change.position; moved = false }
            androidx.compose.ui.input.pointer.PointerEventType.Move -> { val d = downAt; if (d != null && (change.position - d).getDistance() > slop || change.isConsumed) moved = true }
            androidx.compose.ui.input.pointer.PointerEventType.Release -> {
                val d = downAt
                if (d != null && !moved && !change.isConsumed) { change.consume(); onClick() }
                downAt = null
            }
            else -> {}
        }
    }

    override fun onCancelPointerInput() { downAt = null }
}

/** The site's text boxes: Enter submits, Shift+Enter makes a new line (`key==="Enter"&&!shiftKey`), Escape leaves the box. */
@Composable
fun Modifier.enterToSubmit(onSubmit: () -> Unit): Modifier {
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    return onPreviewKeyEvent { e ->
        if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) false
        else if (e.key == androidx.compose.ui.input.key.Key.Enter && !e.isShiftPressed) { onSubmit(); true }
        else if (e.key == androidx.compose.ui.input.key.Key.Escape) { focus.clearFocus(); true }
        else false
    }
}

/** The site's Tailwind easing, `cubic-bezier(0.4, 0, 0.2, 1)`. */
val SiteEase = androidx.compose.animation.core.CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

/** Pointer-hover state for a control (always false on touch). [ms] is the site's `transition-*` duration: 150 for `transition-colors`, 200 for `duration-200`, 0 where the site has none. */
class SiteHover(val source: androidx.compose.foundation.interaction.MutableInteractionSource, val hovered: Boolean, val ms: Int) {
    @Composable fun color(rest: Color, hover: Color): Color = androidx.compose.animation.animateColorAsState(if (hovered) hover else rest, tween(ms, easing = SiteEase)).value
}

/** True while a list is scrolling: hover changes are held until it settles, as a browser does, so cards sliding under a still cursor don't flash their hover styles. */
val LocalHoverFrozen = androidx.compose.runtime.compositionLocalOf { false }

@Composable fun rememberSiteHover(ms: Int = 150): SiteHover {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val frozen = LocalHoverFrozen.current
    var held by remember { mutableStateOf(false) }
    androidx.compose.runtime.SideEffect { if (!frozen) held = hovered }
    return SiteHover(source, if (frozen) held else hovered, ms)
}

fun Modifier.siteHover(h: SiteHover): Modifier = hoverable(h.source)

/** Loads the signed-in user's profile picture through [load]; null until it arrives. */
@Composable
fun rememberAvatar(url: String?, load: suspend (String) -> ImageBitmap?): ImageBitmap? {
    val state by produceState<ImageBitmap?>(null, url) { value = if (url == null) null else load(url) }
    return state
}

/** Profile picture: 1px ring + circular image (the site's `rounded-full border` wrapper). */
@Composable
fun ProfileAvatar(image: ImageBitmap?, size: Dp, modifier: Modifier = Modifier) {
    val c = WsTheme.colors
    Box(modifier.size(size).clip(CircleShape).border(1.dp, c.avatarBorder, CircleShape).padding(1.dp).clip(CircleShape).background(c.thumbBg)) {
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** Radix red solid badge. */
@Composable
fun CountBadge(text: String?, size: Dp, modifier: Modifier = Modifier) {
    val s = WsTheme.signedIn
    Box(modifier.size(size).clip(CircleShape).background(s.badge).border(1.dp, s.badgeBorder, CircleShape), contentAlignment = Alignment.Center) {
        if (text != null) BasicText(text, style = wsText(12f, 16f, 500, Color.White))
    }
}

@Composable
fun SegmentedControl(
    selected: Int,
    onSelect: (Int) -> Unit,
    desktop: Boolean,
    modifier: Modifier = Modifier,
) {
    val s = WsTheme.signedIn
    val outer = if (desktop) RoundedCornerShape(12.dp) else CircleShape
    val inner = if (desktop) RoundedCornerShape(7.dp) else CircleShape
    val itemW = if (desktop) 99.5.dp else 48.dp
    val itemH = if (desktop) 32.dp else 28.dp
    // The pill glides between the two options (not on the site: an added effect).
    val indicatorX by androidx.compose.animation.core.animateDpAsState(itemW * selected, tween(200, easing = SiteEase))
    Box(modifier.clip(outer).background(s.segBg).border(1.dp, s.segBorder, outer).padding(4.dp)) {
        Box(
            Modifier.offset(x = indicatorX).size(itemW, itemH)
                .border(1.dp, Color(0xFF3B82F6).copy(alpha = 0.7f), inner).clip(inner).background(s.segIndicatorBg),
        )
        Row {
            listOf(Lucide.House to "Home", Lucide.Newspaper to "Feed").forEachIndexed { i, (icon, label) ->
                val hv = rememberSiteHover()
                val dk = WsTheme.colors.dark
                val color = if (i == selected) s.segActive else hv.color(s.segInactive, if (dk) Color(0xFFE5E7EB) else Color(0xFF1F2937)) // site: hover:text-gray-200 / dark:… gray-800
                Row(
                    Modifier.size(itemW, itemH).siteHover(hv).tapNoRipple { onSelect(i) },
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LucideIcon(icon, if (desktop) 15.dp else 16.dp, color)
                    if (desktop) BasicText(label, style = wsText(14f, 20f, 600, color, -0.025f))
                }
            }
        }
    }
}

data class Chip(val label: String, val icon: ImageVector)

val FeedChips = listOf(
    Chip("Hot", Lucide.TrendingUp),
    Chip("Multiplayer", Lucide.Radio),
    Chip("New", Lucide.Newspaper),
    Chip("Featured", Lucide.Star),
    Chip("For You", Lucide.Heart),
    Chip("Top", Lucide.Trophy),
)

@Composable
fun FilterChip(chip: Chip, selected: Boolean, live: Boolean = false, suffix: String? = null, onClick: () -> Unit) {
    val s = WsTheme.signedIn
    val hv = rememberSiteHover()
    val chipHover = hv.color(s.chipBg, if (WsTheme.colors.dark) Color(0xFF404040) else Color(0xFFE5E7EB)) // site: hover:bg-neutral-700 / hover:bg-gray-200
    Row(
        Modifier.height(32.dp).clip(CircleShape).siteHover(hv).background(if (selected) s.chipSelBg else chipHover)
            .border(1.dp, if (selected) s.chipSelBorder else s.chipBorder, CircleShape)
            .tapNoRipple(onClick).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LucideIcon(chip.icon, 14.dp, if (selected && live) (if (WsTheme.colors.dark) Color(0xFFF87171) else Color(0xFFEF4444)) else if (selected) s.chipSelIcon else s.chipIcon)
        BasicText(chip.label + (suffix?.let { " · $it" } ?: ""), maxLines = 1, style = wsText(14f, 20f, 400, if (selected) s.chipSelText else s.chipText))
        if (suffix != null) LucideIcon(Lucide.ChevronDown, 14.dp, if (selected) s.chipSelIcon else s.chipIcon)
    }
}

private class MenuEntry(val icon: ImageVector?, val label: String, val note: String? = null, val dot: Boolean = false, val logout: Boolean = false, val cancels: String? = null)

/** Desktop menu: "Manage Plan" only on max; mobile menu: "Manage Plan" for every paid plan (both from the site's bundle). */
private fun entries(mobile: Boolean, plan: String?, cancels: String?) = buildList {
    val name = plan
    val manage = if (mobile) name != null && !name.equals("free", true) else name.equals("max", true)
    add(MenuEntry(Lucide.Gem, if (manage) "Manage Plan" else "Upgrade Plan", name?.let { "($it)" }, cancels = if (mobile) cancels else null))
    add(MenuEntry(Lucide.ChartColumn, "Creator Dashboard"))
    add(MenuEntry(Lucide.MessageSquare, "Feedback"))
    if (mobile) add(MenuEntry(null, "Credits", dot = true))
    add(MenuEntry(Lucide.Settings, "Settings"))
    add(MenuEntry(Lucide.LogOut, "Logout", logout = true))
}

/** The account popover. Logout and Feedback work; the other entries are placeholders. */
@Composable
fun ProfileMenu(username: String, avatar: ImageBitmap?, mobile: Boolean, onLogout: () -> Unit, modifier: Modifier = Modifier, onFeedback: () -> Unit = {}, onProfile: () -> Unit = {}, onEntry: (String) -> Unit = {}, plan: String? = null, planCancels: String? = null) {
    val s = WsTheme.signedIn
    val items = entries(mobile, plan, planCancels)
    if (mobile) {
        val shape = RoundedCornerShape(WsRadius.Default)
        Column(
            modifier.width(280.dp).shadow(10.dp, shape, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.25f))
                .clip(shape).background(s.menuBgMobile).border(1.dp, s.menuBorderMobile, shape).padding(4.dp),
        ) {
            Row(Modifier.fillMaxWidth().height(68.dp).tapNoRipple(onProfile).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                ProfileAvatar(avatar, 40.dp)
                Column {
                    BasicText(username, maxLines = 1, style = wsText(16f, 24f, 500, s.menuText))
                    BasicText("My Profile", style = wsText(14f, 20f, 400, s.menuSub))
                }
            }
            Column(Modifier.padding(top = 9.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items.forEach { e ->
                    Row(
                        Modifier.fillMaxWidth().clip(shape).tapNoRipple { if (e.logout) onLogout() else if (e.label == "Feedback") onFeedback() else onEntry(e.label) }.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box {
                            if (e.icon != null) LucideIcon(e.icon, 22.dp, s.menuIcon) else LucideIcon(WsIcons.Credits, 22.dp, s.menuIcon)
                            if (e.dot) CountBadge(null, 6.dp, Modifier.offset(x = 20.dp, y = (-4).dp))
                        }
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                BasicText(e.label, style = wsText(14f, 20f, 400, s.menuText))
                                if (e.note != null) BasicText(e.note, modifier = Modifier.padding(start = 4.dp), style = wsText(12f, 16f, 400, s.menuSub))
                            }
                            if (e.cancels != null) BasicText("Cancels ${e.cancels}", style = wsText(12f, 16f, 400, Color(0xFFD97706)))
                        }
                    }
                }
            }
        }
    } else {
        val shape = RoundedCornerShape(8.dp)
        Column(
            modifier.width(272.dp).shadow(14.dp, shape, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.25f))
                .clip(shape).background(s.menuBgDesktop).padding(4.dp),
        ) {
            Row(Modifier.fillMaxWidth().height(48.dp).tapNoRipple(onProfile).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ProfileAvatar(avatar, 32.dp)
                BasicText("My Profile", style = wsText(16f, 24f, 400, s.menuText))
            }
            Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items.forEach { e ->
                    Row(
                        Modifier.fillMaxWidth().height(40.dp).tapNoRipple { if (e.logout) onLogout() else if (e.label == "Feedback") onFeedback() else onEntry(e.label) }.padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LucideIcon(e.icon!!, 20.dp, s.menuIcon)
                        BasicText(e.label, style = wsText(16f, 24f, 400, s.menuText))
                        if (e.note != null) BasicText(e.note, modifier = Modifier.padding(start = 0.dp), style = wsText(12f, 16f, 400, s.menuSub))
                    }
                }
            }
        }
    }
}

private val TopRanges = listOf("day" to "Today", "week" to "Week", "month" to "Month", "all" to "All Time")

/** The Top chip: opens the site's range choices (Today / Week / Month / All Time); the chip reads "Top · Month ⌄" once chosen. */
@Composable
fun TopChip(selected: Boolean, range: String, onPick: (String) -> Unit) {
    val s = WsTheme.signedIn
    var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Box {
        FilterChip(FeedChips.last(), selected, suffix = if (selected) TopRanges.first { it.first == range }.second else null) { open = true }
        if (open) dev.segually.websim.ui.components.AnchoredPopup(dev.segually.websim.ui.components.MenuSide.Start, { open = false }) {
            val shape = RoundedCornerShape(8.dp)
            Column(Modifier.popIn().width(140.dp).shadow(10.dp, shape).clip(shape).background(s.menuBgDesktop).padding(4.dp)) {
                TopRanges.forEach { (key, label) ->
                    BasicText(label, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).tapNoRipple { open = false; onPick(key) }.padding(horizontal = 12.dp, vertical = 8.dp), style = wsText(14f, 20f, if (selected && key == range) 600 else 400, s.menuText))
                }
            }
        }
    }
}

/** Not on the site: dialogs fade and scale in (150ms, the site's easing) instead of appearing at once. */
@Composable
fun Modifier.popIn(): Modifier {
    val t = remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) { t.animateTo(1f, tween(150, easing = SiteEase)) }
    return graphicsLayer { alpha = t.value; val sc = 0.95f + 0.05f * t.value; scaleX = sc; scaleY = sc }
}

enum class MenuSide { Start, End, Center, Beside, BesideCenter }

/**
 * A menu anchored to the Box it is declared in: opens below the anchor (above when there is no room), edge-aligned to it,
 * and clamped inside the window. [MenuSide.Beside] puts it next to the anchor instead (for side rails).
 */
@Composable
fun AnchoredPopup(side: MenuSide, onDismissRequest: () -> Unit, content: @Composable () -> Unit) {
    // click menus can open over an embedded project (which paints above Compose); a hover card is too brief to be worth hiding it for
    dev.segually.websim.platform.ProjectOverlay.Cover(side != MenuSide.BesideCenter)
    val gap = with(androidx.compose.ui.platform.LocalDensity.current) { 4.dp.roundToPx() }
    val provider = remember(side, gap) {
        object : androidx.compose.ui.window.PopupPositionProvider {
            override fun calculatePosition(anchorBounds: androidx.compose.ui.unit.IntRect, windowSize: androidx.compose.ui.unit.IntSize, layoutDirection: androidx.compose.ui.unit.LayoutDirection, popupContentSize: androidx.compose.ui.unit.IntSize): androidx.compose.ui.unit.IntOffset {
                val w = popupContentSize.width; val h = popupContentSize.height
                if (side == MenuSide.Beside) {
                    val x = if (anchorBounds.left - w - gap >= 0) anchorBounds.left - w - gap else anchorBounds.right + gap
                    val y = (anchorBounds.bottom - h).coerceIn(0, (windowSize.height - h).coerceAtLeast(0))
                    return androidx.compose.ui.unit.IntOffset(x.coerceIn(0, (windowSize.width - w).coerceAtLeast(0)), y)
                }
                if (side == MenuSide.BesideCenter) {
                    // Radix hover card, side="left": to the left of the anchor, centred on it (right side when there is no room)
                    val x = if (anchorBounds.left - w - gap >= 0) anchorBounds.left - w - gap else anchorBounds.right + gap
                    val y = (anchorBounds.top + (anchorBounds.height - h) / 2).coerceIn(0, (windowSize.height - h).coerceAtLeast(0))
                    return androidx.compose.ui.unit.IntOffset(x.coerceIn(0, (windowSize.width - w).coerceAtLeast(0)), y)
                }
                val x = when (side) {
                    MenuSide.Start -> anchorBounds.left
                    MenuSide.End -> anchorBounds.right - w
                    else -> anchorBounds.left + (anchorBounds.width - w) / 2
                }.coerceIn(0, (windowSize.width - w).coerceAtLeast(0))
                val below = anchorBounds.bottom + gap
                val y = if (below + h <= windowSize.height) below else (anchorBounds.top - h - gap).coerceAtLeast(0)
                return androidx.compose.ui.unit.IntOffset(x, y)
            }
        }
    }
    androidx.compose.ui.window.Popup(popupPositionProvider = provider, onDismissRequest = onDismissRequest, content = content)
}
