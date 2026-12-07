package dev.segually.websim.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Coffee
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.X
import dev.segually.websim.data.AppServices
import dev.segually.websim.data.EarningsData
import dev.segually.websim.data.PlanData
import dev.segually.websim.data.rememberImage
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.WsIcons
import dev.segually.websim.ui.components.tapNoRipple

/** The site's full pages reachable from the profile menu: `/dashboard/creator`, `/plan` and the Settings dialog. */
@Composable
fun SitePage(page: String, services: AppServices, landscape: Boolean, topInset: Dp, bottomInset: Dp, onClose: () -> Unit) {
    when (page) {
        "creator" -> CreatorDashboard(services, topInset, bottomInset, onClose)
        "plan" -> PlanPage(services, topInset, bottomInset, onClose)
        "settings" -> SettingsPage(services, topInset, bottomInset, onClose)
    }
}

private fun num(n: Long): String = n.toString().reversed().chunked(3).joinToString(",").reversed()

@Composable
private fun CreatorDashboard(services: AppServices, topInset: Dp, bottomInset: Dp, onClose: () -> Unit) {
    val c = WsTheme.colors
    var period by remember { mutableStateOf("all_time") }
    var data by remember { mutableStateOf<EarningsData?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(period) {
        failed = false
        runCatching { services.api.creatorEarnings(period) }.onSuccess { data = it }.onFailure { failed = true }
    }
    val bg = if (c.dark) Color(0xFF111113) else Color.White
    val card = if (c.dark) Color(0xFF18181B) else Color.White
    val border = if (c.dark) Color(0xFF3F3F46) else Color(0xFFE5E7EB)
    val grey = if (c.dark) Color(0xFF9CA3AF) else Color(0xFF6B7280)
    Column(Modifier.fillMaxSize().background(bg).padding(top = topInset).verticalScroll(rememberScrollState()).padding(16.dp).padding(bottom = bottomInset)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText("Creator Dashboard", modifier = Modifier.weight(1f), style = wsText(24f, 30f, 700, c.titleStrong))
            Row(Modifier.tapNoRipple(onClose), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                LucideIcon(Lucide.X, 16.dp, grey)
                BasicText("Close", style = wsText(14f, 20f, 400, grey))
            }
        }
        val d = data
        val shape = RoundedCornerShape(8.dp)
        when {
            failed -> Box(Modifier.fillMaxWidth().clip(shape).border(1.dp, Color(0xFFFECACA), shape).padding(24.dp), contentAlignment = Alignment.Center) {
                BasicText("Failed to load creator earnings. Please try again later.", style = wsText(14f, 20f, 400, Color(0xFFEF4444)), modifier = Modifier.fillMaxWidth(), )
            }
            d == null -> BasicText("Loading…", style = wsText(14f, 20f, 400, grey))
            d.projects.isEmpty() -> Column(Modifier.fillMaxWidth().clip(shape).background(card).border(1.dp, border, shape).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                LucideIcon(Lucide.Coffee, 48.dp, Color(0xFF9CA3AF))
                BasicText("No earnings data found. Create and share your projects to start earning credits!", style = wsText(16f, 24f, 400, grey).copy(textAlign = TextAlign.Center))
                BasicText("Browse Projects for Inspiration", modifier = Modifier.tapNoRipple(onClose), style = wsText(16f, 24f, 400, Color(0xFF3B82F6)))
            }
            else -> {
                Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText("Analytics Overview", modifier = Modifier.weight(1f), style = wsText(18f, 24f, 700, c.titleStrong))
                    val labels = listOf("last_day" to "Last 24 Hours", "last_week" to "Last 7 Days", "last_month" to "Last 30 Days", "all_time" to "All Time")
                    BasicText(labels.first { it.first == period }.second + " ▾", modifier = Modifier.clip(RoundedCornerShape(6.dp)).border(1.dp, border, RoundedCornerShape(6.dp)).tapNoRipple {
                        period = labels[(labels.indexOfFirst { it.first == period } + 1) % labels.size].first
                    }.padding(horizontal = 12.dp, vertical = 6.dp), style = wsText(14f, 20f, 400, c.text))
                }
                listOf(
                    Triple("Total Engagement", d.summary.totalOnPlatformEarnings + d.summary.totalOffPlatformEarnings, Color(0xFF16A34A)) to "From engagement on WebSim",
                    Triple("Total Tips", d.summary.totalTipEarnings, Color(0xFF9333EA)) to "From user tips on comments",
                    Triple("Total Earnings", d.summary.overallTotalEarnings, c.titleStrong) to "Across all your projects",
                ).forEach { (t, sub) ->
                    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(shape).background(card).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        BasicText(t.first, style = wsText(14f, 20f, 400, grey))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            BasicText(num(t.second), style = wsText(24f, 30f, 700, t.third))
                            LucideIcon(WsIcons.Credits, 16.dp, t.third)
                        }
                        BasicText(sub, style = wsText(12f, 16f, 400, grey))
                    }
                }
                BasicText("Projects by Earnings", modifier = Modifier.padding(vertical = 16.dp), style = wsText(18f, 24f, 700, c.titleStrong))
                d.projects.forEach { e ->
                    val img = rememberImage(services.images, e.revision?.currentScreenshotUrl)
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).tapNoRipple { if (e.project != null) { onClose(); services.openProject = dev.segually.websim.data.ProjectEntry(project = e.project, revision = e.revision) } }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(44.dp).background(Color(0xFFF3F4F6))) { if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        Column(Modifier.weight(1f)) {
                            BasicText(e.project?.title?.takeIf { it.isNotBlank() } ?: "Untitled Project", maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(14f, 20f, 500, c.text))
                            BasicText("${num(e.earnings.views)} views · engagement ${num(e.earnings.onPlatformEarnings + e.earnings.offPlatformEarnings)} · tips ${num(e.earnings.tipEarnings)}", style = wsText(12f, 16f, 400, grey))
                        }
                        BasicText(num(e.earnings.totalEarnings), style = wsText(14f, 20f, 700, c.text))
                    }
                }
            }
        }
    }
}

private class PlanCard(val name: String, val tag: String, val code: String, val perks: List<Pair<String, String?>>, val cta: String, val popular: Boolean = false)

private val PlanCards = listOf(
    PlanCard("Free", "Get started", "free", listOf("300 credits when you sign up" to "Covers your first Build agent prompts", "200 credits every day" to "Claim daily to keep your streak going", "Free-tier model access" to null, "Everything billed by usage" to "Credits are only spent on what a prompt actually uses"), "Continue"),
    PlanCard("Starter", "For casual creators", "basic", listOf("10,000 credits every week" to "Unused credits bank up, to 80,000", "Access to premium models" to null), "Choose Starter"),
    PlanCard("Pro", "For serious builders", "pro", listOf("30,000 credits every week" to "Unused credits bank up, to 240,000", "Access to premium models" to null, "Private projects" to null), "Choose Pro", popular = true),
    PlanCard("Max", "For power users", "max", listOf("60,000 credits every week" to "Unused credits bank up, to 480,000", "Access to premium models" to null, "Private projects" to null), "Choose Max"),
)

@Composable
private fun PlanPage(services: AppServices, topInset: Dp, bottomInset: Dp, onClose: () -> Unit) {
    var prices by remember { mutableStateOf<PlanData?>(null) }
    LaunchedEffect(Unit) { runCatching { services.api.planData() }.onSuccess { prices = it } }
    val green = Color(0xFF059669)
    Column(Modifier.fillMaxSize().background(Color(0xFFF7FCF9)).padding(top = topInset).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = bottomInset + 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp).tapNoRipple(onClose), verticalAlignment = Alignment.CenterVertically) {
            BasicText("← Back", style = wsText(14f, 20f, 400, Color(0xFF111827)))
        }
        BasicText("Take your creativity further", modifier = Modifier.padding(top = 24.dp), style = wsText(30f, 36f, 700, Color(0xFF09090B)).copy(textAlign = TextAlign.Center))
        BasicText("Unlock more usage, more features, and the world's smartest AI.", modifier = Modifier.padding(top = 8.dp, bottom = 24.dp), style = wsText(16f, 24f, 400, Color(0xFF6B7280)).copy(textAlign = TextAlign.Center))
        val current = services.plan ?: "free"
        PlanCards.forEach { p ->
            val price = prices?.pricesByInterval?.month?.firstOrNull { it.productCode == p.code }?.monthlyAmount
            val shape = RoundedCornerShape(16.dp)
            Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(bottom = 16.dp).clip(shape).background(if (p.popular) Color(0xFFECFDF5) else Color.White).border(if (p.popular) 2.dp else 1.dp, if (p.popular) Color(0xFF6EE7B7) else Color(0xFFE5E7EB), shape).padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(p.name, modifier = Modifier.weight(1f), style = wsText(18f, 28f, 600, Color(0xFF09090B)))
                    if (p.popular) BasicText("Popular", modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF16A34A)).padding(horizontal = 10.dp, vertical = 2.dp), style = wsText(12f, 16f, 600, Color.White))
                }
                BasicText(p.tag, style = wsText(14f, 20f, 400, if (p.popular) green else Color(0xFF6B7280)))
                Row(Modifier.padding(vertical = 16.dp), verticalAlignment = Alignment.Bottom) {
                    BasicText(if (price != null) "$${price / 100}" else if (p.code == "free") "$0" else "…", style = wsText(36f, 40f, 700, if (p.popular) green else Color(0xFF09090B)))
                    BasicText(" /month", modifier = Modifier.padding(bottom = 6.dp), style = wsText(14f, 20f, 400, Color(0xFF6B7280)))
                }
                p.perks.forEach { (t, sub) ->
                    Column(Modifier.padding(bottom = 10.dp)) {
                        BasicText("✓  $t", style = wsText(14f, 20f, 400, Color(0xFF4B5563)))
                        if (sub != null) BasicText(sub, modifier = Modifier.padding(start = 20.dp), style = wsText(12f, 16f, 400, Color(0xFF9CA3AF)))
                    }
                }
                Box(
                    Modifier.padding(top = 12.dp).fillMaxWidth().height(40.dp).clip(RoundedCornerShape(8.dp)).background(if (p.popular) green else Color(0xFF09090B)).tapNoRipple {
                        if (p.code == "free" || p.code == current) onClose() else services.showToast("Subscribe on websim.com/plan")
                    },
                    contentAlignment = Alignment.Center,
                ) { BasicText(if (p.code == current && p.code != "free") "Current plan" else p.cta, style = wsText(14f, 20f, 600, Color.White)) }
            }
        }
    }
}

@Composable
private fun SettingsPage(services: AppServices, topInset: Dp, bottomInset: Dp, onClose: () -> Unit) {
    val c = WsTheme.colors
    val name = services.userName
    val avatar = services.userAvatarBitmap
    val plan = (services.plan ?: "free").replaceFirstChar { it.uppercase() }
    val grey = if (c.dark) Color(0xFF9CA3AF) else Color(0xFF6B7280)
    val shape = RoundedCornerShape(8.dp)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).tapNoRipple(onClose).padding(top = topInset, bottom = bottomInset), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 448.dp).fillMaxWidth().padding(16.dp).clip(shape).background(if (c.dark) Color(0xFF18181B) else Color.White).tapNoRipple { }.padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText("Settings", modifier = Modifier.weight(1f), style = wsText(18f, 28f, 600, c.titleStrong))
                Box(Modifier.size(24.dp).tapNoRipple(onClose), contentAlignment = Alignment.Center) { LucideIcon(Lucide.X, 16.dp, grey) }
            }
            Row(Modifier.padding(top = 20.dp).fillMaxWidth().clip(shape).border(1.dp, if (c.dark) Color(0xFF3F3F46) else Color(0xFFE5E7EB), shape).padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(64.dp).clip(androidx.compose.foundation.shape.CircleShape)) { if (avatar != null) Image(avatar, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                BasicText("@${name ?: ""}", style = wsText(18f, 28f, 400, c.text))
            }
            Row(Modifier.padding(top = 20.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    BasicText("Current Plan", style = wsText(14f, 20f, 600, c.text))
                    BasicText(plan, style = wsText(12f, 16f, 400, grey))
                }
                BasicText(if (services.plan == null || services.plan == "free") "Upgrade Plan" else "Manage Plan", modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFF3E63DD)).tapNoRipple { services.openPage = "plan" }.padding(horizontal = 12.dp, vertical = 8.dp), style = wsText(14f, 20f, 500, Color.White))
            }
        }
    }
}
