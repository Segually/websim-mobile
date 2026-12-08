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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.Lucide
import dev.segually.websim.theme.WsColors
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.components.BottomNav
import dev.segually.websim.ui.components.BrandLockup
import dev.segually.websim.ui.components.HotChip
import dev.segually.websim.ui.components.LogInButton
import dev.segually.websim.ui.components.SearchPill

/** Portrait layout (the site's mobile design). */
@Composable
fun MobileHome(
    width: Dp,
    topInset: Dp,
    bottomInset: Dp,
    account: @Composable () -> Unit,
    onLogIn: () -> Unit,
    loggedIn: Boolean,
    services: AppServices,
) {
    val c = WsTheme.colors
    val scope = rememberCoroutineScope()
    val heroes by produceState(emptyList<ProjectEntry>(), services) { value = runCatching { services.api.merged() }.getOrDefault(emptyList()) }
    val grid = remember(services) { PagedFeed(scope, "hot:m") { cur -> services.api.publicHot(true, cur?.toInt() ?: 0) }.also { it.loadMore() } }
    Column(Modifier.fillMaxSize().background(c.page)) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            item {
                Column(Modifier.fillMaxWidth().background(c.header).padding(top = topInset)) {
                    Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            BrandLockup()
                            if (loggedIn) account() else LogInButton(onLogIn, pill = false)
                        }
                        SearchPill(Modifier.fillMaxWidth())
                        Spacer(Modifier.height(0.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.divider))
                }
            }
            item {
                val cardWidth = (width - 16.dp) * 0.82f
                LazyRow(
                    Modifier.padding(top = 12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(heroes, key = { it.project!!.id }) { p ->
                        Column(Modifier.width(cardWidth)) {
                            ProjectCardThumb(p, services.images, Modifier.tapNoRipple { services.openProject = p }.fillMaxWidth().aspectRatio(16 / 9f))
                            RealCaption(p, services.images, compact = false, modifier = Modifier.tapNoRipple { services.openProject = p })
                        }
                    }
                }
            }
            item {
                Box(Modifier.padding(start = 8.dp, top = 38.dp, bottom = 16.dp)) { HotChip() }
            }
            items(grid.items.chunked(2), key = { it.first().project!!.id }) { row ->
                Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { p ->
                        Column(Modifier.weight(1f)) {
                            ProjectCardThumb(p, services.images, Modifier.tapNoRipple { services.openProject = p }.fillMaxWidth().aspectRatio(4 / 3f))
                            RealCaption(p, services.images, compact = true, modifier = Modifier.tapNoRipple { services.openProject = p })
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            if (grid.loading) item { dev.segually.websim.ui.components.ProjectGridSkeleton(2, rows = if (grid.items.isEmpty()) 3 else 1, gap = 10.dp, modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 10.dp)) }
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    Row(Modifier.tapNoRipple { grid.loadMore() }.padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicText("Show more", style = wsText(14f, 20f, 600, c.link))
                        LucideIcon(Lucide.ChevronDown, 16.dp, c.link)
                    }
                }
            }
        }
        BottomNav(bottomInset)
    }
}
