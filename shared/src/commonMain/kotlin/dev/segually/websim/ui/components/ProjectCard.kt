package dev.segually.websim.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.segually.websim.data.ImageLoader
import dev.segually.websim.data.ProjectEntry
import dev.segually.websim.data.compactCount
import dev.segually.websim.data.rememberImage
import dev.segually.websim.data.thumbnailSource
import dev.segually.websim.theme.WsColors
import dev.segually.websim.theme.WsRadius
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.WsIcons

/** The pill on a card's corner: views and likes, each only when above zero (as on the site). */
@Composable
fun RealStatPill(views: Long, likes: Long, modifier: Modifier = Modifier) {
    if (views <= 0 && likes <= 0) return
    Row(
        modifier.clip(CircleShape).background(WsColors.StatPill).padding(horizontal = 8.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (views > 0) Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            LucideIcon(WsIcons.PlaySmall, 12.dp, Color.White)
            BasicText(compactCount(views), style = wsText(12f, 16f, 600, Color.White))
        }
        if (likes > 0) Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            LucideIcon(WsIcons.Heart, 13.dp, Color.White)
            BasicText(compactCount(likes), style = wsText(12f, 16f, 600, Color.White))
        }
    }
}

/** Project thumbnail with the site's `object-cover object-top` crop. */
@Composable
fun ProjectCardThumb(
    entry: ProjectEntry,
    loader: ImageLoader,
    modifier: Modifier = Modifier,
    showStats: Boolean = true,
    radius: Dp = WsRadius.Card,
    borderColor: Color = Color.Unspecified,
) {
    val c = WsTheme.colors
    val shape = RoundedCornerShape(radius)
    val src = entry.thumbnailSource
    val image = rememberImage(loader, src?.let { loader.thumbnailUrl(it) })
    Box(modifier.clip(shape).background(c.thumbBg).border(1.dp, if (borderColor.isSpecified) borderColor else c.thumbBorder, shape)) {
        if (image != null) {
            Image(image, null, Modifier.fillMaxSize().padding(1.dp).clip(RoundedCornerShape((radius - 1.dp).coerceAtLeast(0.dp))), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
        }
        if (showStats) {
            val s = entry.project?.stats
            if (s != null) RealStatPill(s.views, s.likes, Modifier.align(Alignment.BottomEnd).padding(5.dp))
        }
    }
}

@Composable
fun UserAvatarImage(loader: ImageLoader, url: String?, size: Dp, modifier: Modifier = Modifier) {
    val image = rememberImage(loader, url?.let { loader.avatarUrl(it) })
    ProfileAvatar(image, size, modifier)
}

/** Title + @handle under a desktop card (avatar 32). */
@Composable
fun RealCaption(entry: ProjectEntry, loader: ImageLoader, compact: Boolean, modifier: Modifier = Modifier) {
    val p = entry.project ?: return
    val c = WsTheme.colors
    val name = p.title?.takeIf { it.isNotBlank() } ?: "Untitled"
    if (compact) {
        Row(modifier.fillMaxWidth().padding(top = 4.dp, start = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            UserAvatarImage(loader, p.createdBy?.avatarUrl, 20.dp)
            BasicText(name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), style = wsText(13f, 16.25f, 600, c.title, -0.025f))
        }
    } else {
        Row(modifier.fillMaxWidth().padding(top = 6.dp, start = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            UserAvatarImage(loader, p.createdBy?.avatarUrl, 32.dp)
            Column(Modifier.weight(1f)) {
                BasicText(name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(15f, 18.75f, 600, c.title, -0.025f))
                BasicText("@${p.createdBy?.username ?: ""}", maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(13f, 16.25f, 400, c.muted))
            }
        }
    }
}
