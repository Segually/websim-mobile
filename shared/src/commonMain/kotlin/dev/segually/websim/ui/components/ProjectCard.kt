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
import androidx.compose.ui.graphics.graphicsLayer
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.ThumbsUp
import com.composables.icons.lucide.ThumbsDown
import com.composables.icons.lucide.Undo2
import dev.segually.websim.ui.components.siteHover
import dev.segually.websim.ui.components.tapNoRipple
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
    extraLikes: Int = 0,
    overlay: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {},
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
            if (s != null) RealStatPill(s.views, s.likes + extraLikes, Modifier.align(Alignment.BottomEnd).padding(5.dp))
        }
        overlay()
    }
}

/**
 * The desktop feed card (site `P0e`): the thumbnail's border turns blue while the card is hovered (`group-hover/land:border-blue-400 dark:…blue-500`,
 * `transition-colors`), and a "More like this / Less like this" pill shows bottom-left on hover (always while voted). "Less like this" covers the thumbnail with an Undo.
 */
@Composable
fun FeedCard(entry: ProjectEntry, services: dev.segually.websim.data.AppServices, thumbModifier: Modifier, modifier: Modifier = Modifier) {
    val c = WsTheme.colors
    val p = entry.project ?: return
    val hv = dev.segually.websim.ui.components.rememberSiteHover()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var vote by androidx.compose.runtime.remember(p.id) { androidx.compose.runtime.mutableStateOf<String?>(null) }
    var pending by androidx.compose.runtime.remember(p.id) { androidx.compose.runtime.mutableStateOf(false) }
    val border = hv.color(c.thumbBorder, if (c.dark) Color(0xFF3B82F6) else Color(0xFF60A5FA))
    fun cast(to: String) {
        if (pending) return
        val before = vote
        val next = if (before == to) null else to
        vote = next; pending = true
        scope.launch {
            val ok = runCatching {
                val site = entry.site?.id; val v = entry.revision?.version
                if (next == null) { if (to == "up") services.api.setLiked(p.id, false, site, v, false) else services.api.setDisliked(p.id, false, site, v, false) }
                else if (to == "up") services.api.setLiked(p.id, true, site, v, false) else services.api.setDisliked(p.id, true, site, v, false)
            }.isSuccess
            if (!ok) vote = before
            pending = false
        }
    }
    Column(modifier.siteHover(hv)) {
        ProjectCardThumb(entry, services.images, thumbModifier, borderColor = border, extraLikes = if (vote == "up") 1 else 0) {
            if (vote == "down") Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
                BasicText("Less like this", style = wsText(14f, 20f, 600, Color.White))
                val uh = dev.segually.websim.ui.components.rememberSiteHover()
                Row(Modifier.siteHover(uh).tapNoRipple { cast("down") }, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    val ink = uh.color(Color.White.copy(alpha = 0.7f), Color.White)
                    LucideIcon(Lucide.Undo2, 13.dp, ink)
                    BasicText("Undo", style = wsText(12f, 16f, 500, ink))
                }
            }
            val shown by androidx.compose.animation.core.animateFloatAsState(if (vote != null || hv.hovered) 1f else 0f, androidx.compose.animation.core.tween(150, easing = dev.segually.websim.ui.components.SiteEase))
            Row(Modifier.align(Alignment.BottomStart).padding(4.dp).graphicsLayer { alpha = shown }.clip(CircleShape).background(Color.Black.copy(alpha = 0.65f)), verticalAlignment = Alignment.CenterVertically) {
                val up = dev.segually.websim.ui.components.rememberSiteHover(); val down = dev.segually.websim.ui.components.rememberSiteHover()
                Box(Modifier.siteHover(up).tapNoRipple { cast("up") }.padding(start = 8.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)) {
                    LucideIcon(Lucide.ThumbsUp, 13.dp, if (vote == "up") Color(0xFF60A5FA) else up.color(Color.White, Color(0xFF60A5FA)), filled = vote == "up")
                }
                Box(Modifier.size(1.dp, 12.dp).background(Color.White.copy(alpha = 0.25f)))
                Box(Modifier.siteHover(down).tapNoRipple { cast("down") }.padding(start = 6.dp, end = 8.dp, top = 4.dp, bottom = 4.dp)) {
                    LucideIcon(Lucide.ThumbsDown, 13.dp, if (vote == "down") Color(0xFFF87171) else down.color(Color.White, Color(0xFFF87171)), filled = vote == "down")
                }
            }
        }
        RealCaption(entry, services.images, compact = false, modifier = Modifier.tapNoRipple { services.openProject = entry }) // the site's whole card is one link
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
