package dev.segually.websim.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChevronUp
import com.composables.icons.lucide.Lucide
import dev.segually.websim.data.AppServices
import dev.segually.websim.data.PagedFeed
import dev.segually.websim.data.compactCount
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.components.tapNoRipple
import kotlinx.coroutines.launch

/**
 * Developer setting "Feed style: Swipe": the site's TikTok-style feed, one project per screen. Only the page that has settled runs
 * the project (a browser per page would not fit in memory); its neighbours show their thumbnail. A running project keeps its own
 * touches, so paging from the bar below it (swipe, or the arrows) always works.
 */
@Composable
internal fun SwipeFeed(feed: PagedFeed, services: AppServices, modifier: Modifier) {
    val c = WsTheme.colors
    val items = feed.items
    if (items.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) {
            if (feed.loading) dev.segually.websim.ui.components.PlayerSkeleton(Modifier.fillMaxSize())
            else BasicText(feed.error ?: "Nothing here yet.", style = wsText(14f, 20f, 400, c.muted))
        }
        return
    }
    // A new feed (another chip) starts at its first project.
    key(feed) {
        val pager = rememberPagerState { feed.items.size }
        val scope = rememberCoroutineScope()
        val covered = LocalVideoCovered.current
        LaunchedEffect(pager, feed) { snapshotFlow { pager.currentPage }.collect { if (it >= feed.items.size - 3) feed.loadMore() } }
        VerticalPager(pager, modifier, key = { feed.items.getOrNull(it)?.project?.id ?: it }) { page ->
            val e = feed.items.getOrNull(page) ?: return@VerticalPager
            val p = e.project
            Column(Modifier.fillMaxSize().background(if (c.dark) androidx.compose.ui.graphics.Color(0xFF111111) else androidx.compose.ui.graphics.Color(0xFFF3F4F6))) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (page == pager.settledPage && !covered) ProjectPlayer(e, services, Modifier.fillMaxSize(), ContentScale.Fit)
                    else PlayerThumb(e, services, Modifier.fillMaxSize(), ContentScale.Fit)
                }
                Row(Modifier.fillMaxWidth().height(56.dp).background(c.page).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f).tapNoRipple { services.openProject = e }) {
                        BasicText(p?.title?.ifBlank { null } ?: "Untitled", maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(14f, 20f, 600, c.titleStrong))
                        BasicText(listOfNotNull(p?.createdBy?.username?.let { "@$it" }, p?.stats?.let { "${compactCount(it.views)} views" }).joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(12f, 16f, 400, c.muted))
                    }
                    Box(Modifier.size(36.dp).tapNoRipple { if (page > 0) scope.launch { pager.animateScrollToPage(page - 1) } }, contentAlignment = Alignment.Center) { LucideIcon(Lucide.ChevronUp, 20.dp, if (page > 0) c.text else c.muted) }
                    Box(Modifier.size(36.dp).tapNoRipple { if (page < feed.items.lastIndex) scope.launch { pager.animateScrollToPage(page + 1) } }, contentAlignment = Alignment.Center) { LucideIcon(Lucide.ChevronDown, 20.dp, if (page < feed.items.lastIndex) c.text else c.muted) }
                }
            }
        }
    }
}
