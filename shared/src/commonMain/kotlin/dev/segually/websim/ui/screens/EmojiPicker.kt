package dev.segually.websim.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.foundation.text.BasicText
import com.composables.icons.lucide.Apple
import com.composables.icons.lucide.Car
import com.composables.icons.lucide.Clock
import com.composables.icons.lucide.Dog
import com.composables.icons.lucide.Flag
import com.composables.icons.lucide.Lightbulb
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.Shapes
import com.composables.icons.lucide.Smile
import com.composables.icons.lucide.Trophy
import dev.segually.websim.data.AppServices
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.components.tapNoRipple
import dev.segually.websim.theme.wsText
import androidx.compose.foundation.lazy.items
import kotlinx.coroutines.launch

/** The emoji-mart defaults the site shows under "Frequently used" before anything has been picked. */
private val FrequentDefaults = listOf("x", "heart", "+1", "grinning", "kissing_heart", "heart_eyes", "laughing", "stuck_out_tongue_winking_eye", "sweat_smile")

private val CategoryTitles = mapOf(
    "frequent" to "Frequently used", "people" to "Smileys & People", "nature" to "Animals & Nature", "foods" to "Food & Drink",
    "activity" to "Activity", "places" to "Travel & Places", "objects" to "Objects", "symbols" to "Symbols", "flags" to "Flags",
)

/** The picker behind the reaction row's smile-plus button: 352 × 435 popover, search, category tabs, 9 emoji a row (measured on the site). */
@Composable
internal fun EmojiPickerPopup(services: AppServices, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val c = WsTheme.colors
    val scope = rememberCoroutineScope()
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { services.api.recentEmojis() }.onSuccess { services.recentEmojis = it } }
    val listState = rememberLazyListState()
    var query by remember { mutableStateOf("") }
    val shape = RoundedCornerShape(8.dp)
    val glyphs = services.emoji
    val sections: List<Pair<String, List<String>>> = remember(services.emojiCategories, glyphs.size, query, services.recentEmojis) {
        val frequent = (services.recentEmojis + FrequentDefaults).distinct().take(9)
        val all = listOf("frequent" to frequent) + services.emojiCategories
        if (query.isBlank()) all.map { (id, names) -> id to names.filter { it in glyphs } }
        else listOf("search" to services.emojiCategories.flatMap { it.second }.filter { query.trim().lowercase().replace(' ', '_') in it && it in glyphs })
    }
    val icons = listOf(Lucide.Clock, Lucide.Smile, Lucide.Dog, Lucide.Apple, Lucide.Trophy, Lucide.Car, Lucide.Lightbulb, Lucide.Shapes, Lucide.Flag)
    val bg = if (c.dark) Color(0xFF1B1B1D) else Color.White
    val border = if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB)
    val muted = if (c.dark) Color(0xFF9CA3AF) else Color(0xFF6B7280)
    val position = remember {
        object : androidx.compose.ui.window.PopupPositionProvider {
            override fun calculatePosition(anchorBounds: androidx.compose.ui.unit.IntRect, windowSize: androidx.compose.ui.unit.IntSize, layoutDirection: androidx.compose.ui.unit.LayoutDirection, popupContentSize: androidx.compose.ui.unit.IntSize): IntOffset {
                // Like Radix: below the button when it fits, otherwise above; kept inside the window horizontally.
                val below = anchorBounds.bottom + 4
                val y = if (below + popupContentSize.height <= windowSize.height) below else (anchorBounds.top - popupContentSize.height - 4).coerceAtLeast(0)
                val x = anchorBounds.left.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                return IntOffset(x, y)
            }
        }
    }
    Popup(popupPositionProvider = position, onDismissRequest = onDismiss) {
        Column(Modifier.width(352.dp).height(435.dp).shadow(12.dp, shape).clip(shape).background(bg).border(1.dp, border, shape)) {
            // category tabs
            Row(Modifier.fillMaxWidth().height(40.dp).drawBehind { drawRect(border, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }, verticalAlignment = Alignment.CenterVertically) {
                sections.takeIf { query.isBlank() }?.forEachIndexed { i, (id, _) ->
                    Box(Modifier.weight(1f).height(40.dp).tapNoRipple { scope.launch { listState.scrollToItem(sectionStart(sections, i)) } }, contentAlignment = Alignment.Center) {
                        LucideIcon(icons.getOrElse(i) { Lucide.Smile }, 20.dp, if (i == 0) Color(0xFF3E63DD) else muted)
                    }
                }
            }
            Row(Modifier.padding(12.dp).fillMaxWidth().height(36.dp).clip(RoundedCornerShape(8.dp)).background(if (c.dark) Color(0xFF262626) else Color(0xFFF3F4F6)).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LucideIcon(Lucide.Search, 16.dp, muted)
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) BasicText("Search", style = wsText(15f, 20f, 400, muted))
                    BasicTextField(query, { query = it }, singleLine = true, cursorBrush = SolidColor(c.text), textStyle = wsText(15f, 20f, 400, c.text), modifier = Modifier.fillMaxWidth())
                }
            }
            if (sections.all { it.second.isEmpty() }) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { BasicText(if (glyphs.isEmpty()) "…" else "No emoji found", style = wsText(14f, 20f, 400, muted)) }
            } else LazyColumn(Modifier.fillMaxSize().padding(horizontal = 6.dp), state = listState) {
                sections.forEach { (id, names) ->
                    if (names.isEmpty()) return@forEach
                    item("h-$id") { BasicText(if (id == "search") "Search Results" else CategoryTitles[id] ?: id, modifier = Modifier.padding(start = 6.dp, top = 8.dp, bottom = 4.dp), style = wsText(14f, 20f, 600, c.text)) }
                    items(names.chunked(9)) { row ->
                        Row {
                            row.forEach { n ->
                                Box(Modifier.size(36.dp).tapNoRipple { onPick(n) }, contentAlignment = Alignment.Center) {
                                    EmojiGlyph(services, n, 24.dp, c.text)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Index of a section's header in the flattened list (each non-empty section = 1 header + its rows of 9). */
private fun sectionStart(sections: List<Pair<String, List<String>>>, index: Int): Int =
    sections.take(index).sumOf { (_, n) -> if (n.isEmpty()) 0 else 1 + (n.size + 8) / 9 }

/** One emoji drawn from the site's Twemoji sprite sheet (61×61 cells of 66px, art inset by 1px); the native glyph shows until the sheet is in. */
@Composable
internal fun EmojiGlyph(services: AppServices, name: String, size: androidx.compose.ui.unit.Dp, tone: Color) {
    val sheet = dev.segually.websim.data.rememberImage(services.images, dev.segually.websim.data.EMOJI_SHEET_URL)
    val cell = services.emojiCells[name]
    if (sheet != null && cell != null) {
        // The sheet is shrunk when it is loaded (memory), so the cell grid is scaled by the same factor.
        val k = sheet.width.toFloat() / dev.segually.websim.data.EMOJI_SHEET_FULL
        androidx.compose.foundation.Canvas(Modifier.size(size)) {
            drawImage(
                sheet,
                srcOffset = androidx.compose.ui.unit.IntOffset(((cell.first * 66 + 1) * k).toInt(), ((cell.second * 66 + 1) * k).toInt()),
                srcSize = androidx.compose.ui.unit.IntSize((64 * k).toInt().coerceAtLeast(1), (64 * k).toInt().coerceAtLeast(1)),
                dstSize = androidx.compose.ui.unit.IntSize(this.size.width.toInt(), this.size.height.toInt()),
                filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium,
            )
        }
    } else BasicText(services.emoji[name] ?: "", style = wsText(size.value * 0.9f, size.value * 1.1f, 400, tone))
}
