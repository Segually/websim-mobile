package dev.segually.websim.ui.screens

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
import dev.segually.websim.data.MockData
import dev.segually.websim.theme.WsColors
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.components.BottomNav
import dev.segually.websim.ui.components.BrandLockup
import dev.segually.websim.ui.components.CompactCaption
import dev.segually.websim.ui.components.HotChip
import dev.segually.websim.ui.components.LogInButton
import dev.segually.websim.ui.components.ProjectCaption
import dev.segually.websim.ui.components.ProjectThumb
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
) {
    val c = WsTheme.colors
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
                    items(MockData.featured, key = { it.id }) { p ->
                        Column(Modifier.width(cardWidth)) {
                            ProjectThumb(p, Modifier.fillMaxWidth().aspectRatio(16 / 9f))
                            ProjectCaption(p)
                        }
                    }
                }
            }
            item {
                Box(Modifier.padding(start = 8.dp, top = 38.dp, bottom = 16.dp)) { HotChip() }
            }
            items(MockData.grid.chunked(2), key = { it.first().id }) { row ->
                Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { p ->
                        Column(Modifier.weight(1f)) {
                            ProjectThumb(p, Modifier.fillMaxWidth().aspectRatio(4 / 3f))
                            CompactCaption(p)
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicText("Show more", style = wsText(14f, 20f, 600, c.link))
                        LucideIcon(Lucide.ChevronDown, 16.dp, c.link)
                    }
                }
            }
        }
        BottomNav(bottomInset)
    }
}
