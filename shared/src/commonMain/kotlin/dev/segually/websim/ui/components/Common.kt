package dev.segually.websim.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.TrendingUp
import dev.segually.websim.data.MockProject
import dev.segually.websim.theme.WsColors
import dev.segually.websim.theme.WsRadius
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.WsIcons

private fun Modifier.tap(onClick: () -> Unit) =
    clickable(interactionSource = MutableInteractionSource(), indication = null, onClick = onClick)

@Composable
fun StatPill(views: String, likes: String?, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(CircleShape).background(WsColors.StatPill).padding(horizontal = 8.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            LucideIcon(WsIcons.PlaySmall, 12.dp, Color.White)
            BasicText(views, style = wsText(12f, 16f, 600, Color.White))
        }
        if (likes != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                LucideIcon(WsIcons.Heart, 13.dp, Color.White)
                BasicText(likes, style = wsText(12f, 16f, 600, Color.White))
            }
        }
    }
}

/** Project thumbnail: bordered card with a stat pill in the corner. Gradient stands in for the screenshot. */
@Composable
fun ProjectThumb(
    project: MockProject,
    modifier: Modifier = Modifier,
    radius: Dp = WsRadius.Card,
    borderColor: Color = Color.Unspecified,
    showStats: Boolean = true,
) {
    val c = WsTheme.colors
    val border = if (borderColor.isSpecified) borderColor else c.thumbBorder
    val outer: Shape = RoundedCornerShape(radius)
    val inner: Shape = RoundedCornerShape((radius - 1.dp).coerceAtLeast(0.dp))
    Box(modifier.clip(outer).background(c.thumbBg).border(1.dp, border, outer)) {
        Box(Modifier.fillMaxSize().padding(1.dp).clip(inner).background(Brush.verticalGradient(listOf(project.top, project.bottom))))
        if (showStats) {
            StatPill(project.views, project.likes, Modifier.align(Alignment.BottomEnd).padding(5.dp))
        }
    }
}

@Composable
fun Avatar(project: MockProject, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).border(1.dp, WsTheme.colors.avatarBorder, CircleShape).padding(1.dp).clip(CircleShape)
            .background(Brush.linearGradient(listOf(project.top, project.bottom))),
    )
}

/** Title + @handle under a thumbnail (carousel / desktop grid). */
@Composable
fun ProjectCaption(project: MockProject, titleSize: Float = 15f, titleLine: Float = 18.75f, weight: Int = 600, titleColor: Color = Color.Unspecified, avatarSize: Dp = 32.dp, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(top = 6.dp, start = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(project, avatarSize)
        Column(Modifier.weight(1f)) {
            BasicText(project.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(titleSize, titleLine, weight, if (titleColor.isSpecified) titleColor else WsTheme.colors.title, -0.025f))
            BasicText("@${project.handle}", maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(13f, 16.25f, 400, WsTheme.colors.muted))
        }
    }
}

/** Compact caption used in the 2-column mobile grid. */
@Composable
fun CompactCaption(project: MockProject, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(top = 4.dp, start = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(project, 20.dp)
        BasicText(project.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(13f, 16.25f, 600, WsTheme.colors.title, -0.025f))
    }
}

@Composable
fun HotChip(modifier: Modifier = Modifier) {
    val c = WsTheme.colors
    Row(
        modifier.height(32.dp).clip(CircleShape).background(c.hotBg).border(1.dp, WsColors.Blue500, CircleShape).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LucideIcon(Lucide.TrendingUp, 14.dp, c.hotIcon)
        BasicText("Hot", style = wsText(14f, 20f, 600, c.hotText))
    }
}

@Composable
fun SearchPill(modifier: Modifier = Modifier) {
    var query by remember { mutableStateOf("") }
    val c = WsTheme.colors
    Row(
        modifier.height(38.dp).clip(CircleShape).background(c.searchBg).border(1.dp, c.searchBorder, CircleShape).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LucideIcon(Lucide.Search, 16.dp, c.muted)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = wsText(16f, 20f),
                cursorBrush = SolidColor(c.text),
                modifier = Modifier.fillMaxWidth(),
            )
            if (query.isEmpty()) BasicText("Search...", style = wsText(16f, 20f, color = c.placeholder))
        }
    }
}

/** Outlined "Log In": 4.8px radius on the mobile header, pill on the desktop header. */
@Composable
fun LogInButton(onClick: () -> Unit, pill: Boolean, modifier: Modifier = Modifier) {
    val shape: Shape = if (pill) CircleShape else RoundedCornerShape(WsRadius.Default)
    Box(
        modifier.clip(shape).border(1.dp, WsColors.Blue500, shape).tap(onClick)
            .padding(horizontal = 12.dp, vertical = if (pill) 6.dp else 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText("Log In", style = wsText(14f, 20f, 500, WsColors.Blue500))
    }
}

@Composable
fun CreateButton(modifier: Modifier = Modifier) {
    Row(
        modifier.clip(CircleShape).background(WsColors.Blue500).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LucideIcon(Lucide.Plus, 20.dp, Color.White)
        BasicText("Create", style = wsText(14f, 20f, 500, Color.White))
    }
}

@Composable
fun PlayButton(modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(WsRadius.Default)).background(WsColors.Blue500).padding(horizontal = 32.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LucideIcon(WsIcons.PlayFilled, 16.dp, Color.White)
        BasicText("Play", style = wsText(14f, 20f, 600, Color.White))
    }
}

/** Placeholder avatar for the signed-in user (initial on a blue disc). */
@Composable
fun UserBadge(initial: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.size(34.dp).clip(CircleShape).background(WsColors.Blue500).tap(onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(initial.take(1).uppercase(), style = wsText(15f, 20f, 600, Color.White))
    }
}
