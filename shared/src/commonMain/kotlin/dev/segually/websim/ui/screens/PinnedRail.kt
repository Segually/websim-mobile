package dev.segually.websim.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.segually.websim.data.ApiPin
import dev.segually.websim.data.AppServices
import dev.segually.websim.data.ProjectEntry
import dev.segually.websim.data.rememberImage
import dev.segually.websim.data.thumbnailSource
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.components.AnchoredPopup
import dev.segually.websim.ui.components.MenuSide
import dev.segually.websim.ui.components.UserAvatarImage
import dev.segually.websim.ui.components.popIn
import dev.segually.websim.ui.components.tapNoRipple
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * The desktop rail's pinned projects (the site's `PinnedList`): 32×32 thumbnails 16 apart, a 4×16 bar on the one you are
 * in, a hover card with "Unpin", and drag to reorder (dnd-kit in the site). Click opens the project; clicking the open
 * one toggles its sidebar. Only the desktop layout has this rail; the site's mobile layout has no pinned list.
 */
@Composable
fun PinnedRail(services: AppServices) {
    val pins = services.pinned
    if (pins.isEmpty()) return
    val currentId = services.openProject?.project?.id
    val dark = WsTheme.colors.dark
    val pitch = with(androidx.compose.ui.platform.LocalDensity.current) { 48.dp.toPx() }
    val vertical = LocalRailVertical.current
    val stackModifier = if (vertical) Modifier.fillMaxWidth().padding(top = 8.dp) else Modifier.fillMaxHeight().padding(start = 8.dp)
    val items: @Composable () -> Unit = {
        pins.forEachIndexed { index, pin ->
            var drag by remember(pin.id) { mutableFloatStateOf(0f) }
            var dragging by remember(pin.id) { mutableStateOf(false) }
            Box(
                (if (vertical) Modifier.fillMaxWidth().height(32.dp) else Modifier.fillMaxHeight().width(32.dp)).zIndex(if (dragging) 1f else 0f)
                    .graphicsLayer { if (vertical) translationY = drag else translationX = drag; alpha = if (dragging) 0.9f else 1f }
                    .pointerInput(pin.id, pins.size, vertical) {
                        detectDragGestures(
                            onDragStart = { dragging = true },
                            onDragEnd = {
                                val target = (index + (drag / pitch).roundToInt()).coerceIn(0, pins.lastIndex)
                                dragging = false; drag = 0f
                                if (target != index) services.movePin(pin, target)
                            },
                            onDragCancel = { dragging = false; drag = 0f },
                            onDrag = { change, amount -> change.consume(); drag += if (vertical) amount.y else amount.x },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                PinHoverCard(pin.project.title, pin.project.createdBy?.avatarUrl, "Unpin", services, enabled = !dragging, onAction = { services.unpin(pin) }) {
                    PinnedTile(pin.entry, services, current = pin.project.id == currentId)
                }
                if (pin.project.id == currentId && !dragging) Box(
                    (if (vertical) Modifier.align(Alignment.CenterEnd).offset(x = 2.dp).size(width = 4.dp, height = 16.dp) else Modifier.align(Alignment.BottomCenter).offset(y = 2.dp).size(width = 16.dp, height = 4.dp)).clip(CircleShape)
                        .background(if (dark) Color(0xFFF5F5F5) else Color(0xFF171717)),
                )
            }
        }
    }
    RailStack(stackModifier, spacing = 16.dp) { items() }
}

@Composable
private fun PinnedTile(entry: ProjectEntry, services: AppServices, current: Boolean) {
    val thumb = rememberImage(services.images, entry.thumbnailSource?.let { services.images.thumbnailUrl(it) })
    Box(
        Modifier.size(32.dp).clip(RoundedCornerShape(6.dp)).background(Color.White).tapNoRipple {
            if (current) services.projectTab = if (services.projectTab != null) null else "comments"
            else services.openProject = entry
        },
    ) { if (thumb != null) Image(thumb, null, Modifier.size(32.dp), contentScale = ContentScale.Crop, filterQuality = androidx.compose.ui.graphics.FilterQuality.High) }
}

/**
 * The site's `ki` hover card: opens left of its trigger 100 ms after the pointer arrives, stays while the pointer is over
 * the card, and shows the creator's avatar, the title and a Pin / Unpin button.
 */
@Composable
fun PinHoverCard(title: String?, avatarUrl: String?, action: String, services: AppServices, enabled: Boolean = true, onAction: () -> Unit, content: @Composable () -> Unit) {
    val c = WsTheme.colors
    val tile = remember { MutableInteractionSource() }
    val card = remember { MutableInteractionSource() }
    val overTile by tile.collectIsHoveredAsState()
    val overCard by card.collectIsHoveredAsState()
    var open by remember { mutableStateOf(false) }
    val want = enabled && (overTile || overCard)
    LaunchedEffect(want) { if (want) { delay(100); open = true } else { delay(150); open = false } }
    Box(Modifier.hoverable(tile)) {
        content()
        if (open) AnchoredPopup(MenuSide.BesideCenter, { open = false }) {
            val shape = RoundedCornerShape(8.dp)
            Row(
                Modifier.popIn().hoverable(card).shadow(8.dp, shape).clip(shape).background(if (c.dark) Color(0xFF1B1B1D) else Color.White)
                    .border(1.dp, if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB), shape).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                UserAvatarImage(services.images, avatarUrl, 24.dp)
                BasicText(title ?: "", maxLines = 1, modifier = Modifier.widthIn(max = 260.dp), style = wsText(16f, 24f, 400, c.titleStrong))
                Box(
                    Modifier.height(24.dp).clip(RoundedCornerShape(6.dp)).border(1.dp, Color(0xFF2563EB), RoundedCornerShape(6.dp))
                        .tapNoRipple { open = false; onAction() }.padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) { BasicText(action, style = wsText(12f, 16f, 500, Color(0xFF2563EB))) }
            }
        }
    }
}
