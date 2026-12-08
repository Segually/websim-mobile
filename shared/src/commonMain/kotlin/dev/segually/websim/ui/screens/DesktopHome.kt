package dev.segually.websim.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.lazy.rememberLazyListState
import dev.segually.websim.data.AppServices
import dev.segually.websim.data.PagedFeed
import dev.segually.websim.data.ProjectEntry
import dev.segually.websim.ui.components.ProjectCardThumb
import dev.segually.websim.ui.components.RealCaption
import dev.segually.websim.ui.components.UserAvatarImage
import dev.segually.websim.ui.components.tapNoRipple
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.Lucide
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.WsRadius
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.components.BrandLockup
import dev.segually.websim.ui.components.CreateButton
import dev.segually.websim.ui.components.HotChip
import dev.segually.websim.ui.components.LogInButton
import dev.segually.websim.ui.components.PlayButton
import dev.segually.websim.ui.components.SearchPill

private val HeroWidth = 544.dp
private val HeroHeight = 306.dp

// Coverflow neighbours: horizontal offset of the card centre from the screen centre, and scale.
private val Neighbours = listOf(280.dp to 0.74f, 438.dp to 0.58f, 557.dp to 0.45f)

/** Landscape layout on any device: the site's desktop design. */
@Composable
fun DesktopHome(
    width: Dp,
    topInset: Dp,
    startInset: Dp,
    endInset: Dp,
    account: @Composable () -> Unit,
    onLogIn: () -> Unit,
    loggedIn: Boolean,
    services: AppServices,
) {
    val scope = rememberCoroutineScope()
    val heroes by produceState(emptyList<ProjectEntry>(), services) { value = runCatching { services.api.merged() }.getOrDefault(emptyList()) }
    val grid = remember(services) { PagedFeed(scope, "hot:d") { c -> services.api.publicHot(false, c?.toInt() ?: 0) }.also { it.loadMore() } }
    val listState = rememberLazyListState()
    LoadMoreOnEnd(listState, grid)
    val columns = when {
        width >= 1280.dp -> 4
        width >= 1024.dp -> 3
        else -> 2
    }
    val searchMax = when {
        width >= 1024.dp -> 450.dp
        width >= 768.dp -> 400.dp
        else -> 350.dp
    }
    val n = heroes.size
    val gridRows = grid.items.chunked(columns)
    val c = WsTheme.colors
    // Re-created once the first page lands (a list first measured empty stayed blank until the window was resized).
    androidx.compose.runtime.key(gridRows.isEmpty()) {
    LazyColumn(Modifier.fillMaxSize().background(c.page), state = listState) {
        item {
            Column(Modifier.fillMaxWidth().padding(top = topInset)) {
                Box(Modifier.fillMaxWidth().padding(start = startInset, end = endInset), contentAlignment = Alignment.TopCenter) {
                Row(
                    Modifier.widthIn(max = 1280.dp).fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BrandLockup()
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        SearchPill(Modifier.widthIn(max = searchMax).fillMaxWidth())
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (loggedIn) account() else LogInButton(onLogIn, pill = true)
                        CreateButton()
                    }
                }
                }
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(1.dp).background(c.divider))
            }
        }
        if (n > 0) item {
            Box(Modifier.fillMaxWidth().padding(top = 20.dp).height(HeroHeight)) {
                // Far cards first so nearer ones overlap them.
                for (k in Neighbours.indices.reversed()) {
                    val (dx, scale) = Neighbours[k]
                    for (sign in listOf(-1, 1)) {
                        val project = heroes[((k + 1) * sign + n * 4) % n]
                        val w = HeroWidth * scale
                        val h = HeroHeight * scale
                        ProjectCardThumb(
                            project, services.images,
                            Modifier.offset(x = width / 2 + dx * sign - w / 2, y = (HeroHeight - h) / 2).size(w, h),
                            radius = WsRadius.Carousel,
                            borderColor = c.heroSideBorder,
                            showStats = false,
                        )
                    }
                }
                ProjectCardThumb(
                    heroes[0], services.images,
                    Modifier.offset(x = (width - HeroWidth) / 2).size(HeroWidth, HeroHeight).tapNoRipple { services.openProject = heroes[0] },
                    radius = WsRadius.Carousel,
                    borderColor = c.heroBorder,
                )
                Box(Modifier.offset(x = 20.dp, y = (HeroHeight - 40.dp) / 2).size(40.dp), contentAlignment = Alignment.Center) {
                    LucideIcon(Lucide.ChevronLeft, 24.dp, c.muted)
                }
                Box(Modifier.offset(x = width - 60.dp, y = (HeroHeight - 40.dp) / 2).size(40.dp), contentAlignment = Alignment.Center) {
                    LucideIcon(Lucide.ChevronRight, 24.dp, c.muted)
                }
            }
        }
        if (n > 0) item {
            val p = heroes[0].project!!
            Box(Modifier.fillMaxWidth().padding(top = 14.dp), contentAlignment = Alignment.TopCenter) {
                Row(Modifier.size(HeroWidth, 40.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    UserAvatarImage(services.images, p.createdBy?.avatarUrl, 38.dp)
                    Column(Modifier.weight(1f)) {
                        BasicText(p.title?.takeIf { it.isNotBlank() } ?: "Untitled", maxLines = 1, style = wsText(17f, 21.25f, 700, c.titleStrong))
                        BasicText("@${p.createdBy?.username ?: ""}", maxLines = 1, style = wsText(13f, 16.25f, 400, c.muted))
                    }
                    PlayButton()
                }
            }
        }
        item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) { Box(Modifier.widthIn(max = 1280.dp).fillMaxWidth().padding(start = 8.dp, top = 40.dp, bottom = 16.dp)) { HotChip() } } }
        items(gridRows, key = { it.first().project!!.id }) { row ->
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Row(Modifier.widthIn(max = 1280.dp).fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                row.forEach { p ->
                    Column(Modifier.weight(1f)) {
                        ProjectCardThumb(p, services.images, Modifier.tapNoRipple { services.openProject = p }.fillMaxWidth().aspectRatio(16 / 9f))
                        RealCaption(p, services.images, compact = false, modifier = Modifier.tapNoRipple { services.openProject = p })
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
            }
        }
        if (grid.loading) item {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                dev.segually.websim.ui.components.ProjectGridSkeleton(columns, rows = if (grid.items.isEmpty()) 3 else 1, gap = 20.dp, modifier = Modifier.widthIn(max = 1280.dp).padding(start = 8.dp, end = 8.dp, bottom = 20.dp))
            }
        }
    }
    }
}
