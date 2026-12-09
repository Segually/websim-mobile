package dev.segually.websim.ui.screens

import dev.segually.websim.ui.components.popIn
import dev.segually.websim.ui.components.enterToSubmit
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import com.composables.icons.lucide.ChevronDown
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
import androidx.compose.ui.unit.sp
import com.composables.icons.lucide.Coffee
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.CircleQuestionMark
import com.composables.icons.lucide.Settings
import com.composables.icons.lucide.Volume2
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.Gift
import com.composables.icons.lucide.Sparkles
import com.composables.icons.lucide.Hammer
import com.composables.icons.lucide.ShoppingBag
import com.composables.icons.lucide.Video
import com.composables.icons.lucide.HandHeart
import com.composables.icons.lucide.Globe
import com.composables.icons.lucide.CalendarCheck
import com.composables.icons.lucide.Info
import com.composables.icons.lucide.X
import dev.segually.websim.data.AppServices
import kotlinx.coroutines.launch
import dev.segually.websim.data.EarningsData
import dev.segually.websim.data.PlanData
import dev.segually.websim.data.thumbnailSource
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
        "settings" -> SettingsPage(services, landscape, topInset, bottomInset, onClose)
        "credits" -> CreditsPanel(services, landscape, topInset, bottomInset, onClose)
        "developer" -> DeveloperPage(services, topInset, bottomInset, onClose)
    }
}

private fun num(n: Long): String = n.toString().reversed().chunked(3).joinToString(",").reversed()

@Composable
private fun CreatorDashboard(services: AppServices, topInset: Dp, bottomInset: Dp, onClose: () -> Unit) {
    val c = WsTheme.colors
    var period by remember { mutableStateOf("all_time") }
    var data by remember { mutableStateOf<EarningsData?>(services.peek("earnings:all_time")) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(period) {
        failed = false
        services.peek<EarningsData>("earnings:$period")?.let { data = it }
        val fresh = services.fetchCached("earnings:$period") { services.api.creatorEarnings(period) }
        if (fresh != null) data = fresh else if (data == null) failed = true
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
                        Box(Modifier.size(44.dp).background(if (c.dark) Color(0xFF262626) else Color(0xFFF3F4F6))) { if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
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
    var prices by remember { mutableStateOf<PlanData?>(services.peek("planData")) }
    LaunchedEffect(Unit) { services.fetchCached("planData") { services.api.planData() }?.let { prices = it } }
    val green = Color(0xFF059669)
    val dk = WsTheme.colors.dark
    val head = if (dk) Color(0xFFFAFAFA) else Color(0xFF09090B)
    val muted = if (dk) Color(0xFFA1A1AA) else Color(0xFF6B7280)
    val perk = if (dk) Color(0xFFA1A1AA) else Color(0xFF4B5563)
    val subInk = if (dk) Color(0xB3A1A1AA) else Color(0xFF9CA3AF)
    Column(Modifier.fillMaxSize().background(if (dk) Color(0xFF111113) else Color(0xFFF7FCF9)).padding(top = topInset).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = bottomInset + 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp).tapNoRipple(onClose), verticalAlignment = Alignment.CenterVertically) {
            BasicText("← Back", style = wsText(14f, 20f, 400, if (dk) Color(0xFFFAFAFA) else Color(0xFF111827)))
        }
        BasicText("Take your creativity further", modifier = Modifier.padding(top = 24.dp), style = wsText(30f, 36f, 700, head).copy(textAlign = TextAlign.Center))
        BasicText("Unlock more usage, more features, and the world's smartest AI.", modifier = Modifier.padding(top = 8.dp, bottom = 24.dp), style = wsText(16f, 24f, 400, muted).copy(textAlign = TextAlign.Center))
        val current = services.plan ?: "free"
        PlanCards.forEach { p ->
            val price = prices?.pricesByInterval?.month?.firstOrNull { it.productCode == p.code }?.monthlyAmount
            val shape = RoundedCornerShape(16.dp)
            Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(bottom = 16.dp).clip(shape).background(if (p.popular) (if (dk) Color(0x1A10B981) else Color(0xFFECFDF5)) else if (dk) Color.Transparent else Color.White).border(if (p.popular) 2.dp else 1.dp, if (p.popular) (if (dk) Color(0xFF059669) else Color(0xFF6EE7B7)) else if (dk) Color(0xFF27272A) else Color(0xFFE5E7EB), shape).padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(p.name, modifier = Modifier.weight(1f), style = wsText(18f, 28f, 600, head))
                    if (p.popular) BasicText("Popular", modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF16A34A)).padding(horizontal = 10.dp, vertical = 2.dp), style = wsText(12f, 16f, 600, Color.White))
                }
                BasicText(p.tag, style = wsText(14f, 20f, 400, if (p.popular) green else muted))
                Row(Modifier.padding(vertical = 16.dp), verticalAlignment = Alignment.Bottom) {
                    BasicText(if (price != null) "$${price / 100}" else if (p.code == "free") "$0" else "…", style = wsText(36f, 40f, 700, if (p.popular) green else head))
                    BasicText(" /month", modifier = Modifier.padding(bottom = 6.dp), style = wsText(14f, 20f, 400, muted))
                }
                p.perks.forEach { (t, sub) ->
                    val hot = t.startsWith("Access to premium")
                    Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(20.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (hot) (if (dk) Color(0x3310B981) else Color(0xFFD1FAE5)) else if (dk) Color(0x8027272A) else Color(0xFFF4F4F5)), contentAlignment = Alignment.Center) {
                            LucideIcon(Lucide.Check, 12.dp, if (hot) (if (dk) Color(0xFF34D399) else green) else muted)
                        }
                        Column {
                            BasicText(t, style = wsText(14f, 20f, if (hot) 500 else 400, if (hot) head else perk))
                            if (sub != null) BasicText(sub, style = wsText(12f, 16f, 400, subInk))
                        }
                    }
                }
                Box(
                    Modifier.padding(top = 12.dp).fillMaxWidth().height(40.dp).clip(RoundedCornerShape(8.dp)).background(if (p.popular) green else if (dk) Color(0xFFFAFAFA) else Color(0xFF09090B)).tapNoRipple {
                        if (p.code == "free" || p.code == current) onClose() else services.showToast("Subscribe on websim.com/plan")
                    },
                    contentAlignment = Alignment.Center,
                ) { BasicText(if (p.code == current && p.code != "free") "Current plan" else p.cta, style = wsText(14f, 20f, 600, if (dk && !p.popular) Color(0xFF09090B) else Color.White)) }
            }
        }
    }
}

@Composable
private fun SettingsPage(services: AppServices, landscape: Boolean, topInset: Dp, bottomInset: Dp, onClose: () -> Unit) {
    val c = WsTheme.colors
    val name = services.userName
    val avatar = services.userAvatarBitmap
    val plan = when (val p = services.plan) { null, "free" -> "Free"; "basic" -> "Starter"; else -> p } // the site shows product_code raw, "basic" as Starter, "Free" when none
    val grey = if (c.dark) Color(0xFF9CA3AF) else Color(0xFF6B7280)
    val shape = RoundedCornerShape(8.dp)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var settings by remember { mutableStateOf<dev.segually.websim.data.UserSettings?>(services.peek("userSettings")) }
    var balance by remember { mutableStateOf<Long?>(services.peek<dev.segually.websim.data.Balances>("balances")?.let { it.credit + it.subscriptionCredit }) }
    var apps by remember { mutableStateOf<List<dev.segually.websim.data.ConnectedApp>?>(services.peek("connectedApps")) }
    var themeMenu by remember { mutableStateOf(false) }
    var identities by remember { mutableStateOf<List<String>>(services.peek("identities") ?: emptyList()) }
    var integrations by remember { mutableStateOf<Map<String, Boolean>>(services.peek("integrations") ?: emptyMap()) }
    var subs by remember { mutableStateOf<List<Pair<String, dev.segually.websim.data.ApiProject?>>?>(services.peek("subscriptions")) }
    var showAll by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var creditsTip by remember { mutableStateOf(false) }
    var chatgptDialog by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var nameOk by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.coroutineScope {
            launch { services.fetchCached("identities") { services.api.identities() }?.let { identities = it } }
            launch { services.fetchCached("integrations") { services.api.integrationStatus() }?.let { integrations = it } }
            launch { services.fetchCached("userSettings") { services.api.userSettings() }?.let { settings = it } }
            launch { services.fetchCached("balances") { services.api.balances() }?.let { balance = it.credit + it.subscriptionCredit } }
            launch { services.fetchCached("connectedApps") { services.api.connectedApps() }?.let { apps = it } }
            launch { services.fetchCached("subscriptions") { services.api.projectSubscriptions() }?.let { subs = it } }
        }
    }
    fun linkProvider(p: dev.segually.websim.auth.AuthProvider) { scope.launch { services.api.linkIdentity(p)?.let { services.showToast(it) } } }
    fun save(field: String, value: Boolean?, text: String? = null) {
        val before = settings
        scope.launch {
            runCatching { services.api.patchSettings(field, value, text) }.onSuccess { settings = it }.onFailure { settings = before; services.showToast("Couldn't save setting") }
        }
    }
    @Composable fun Section(title: String) = BasicText(title, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp), style = wsText(16f, 24f, 600, c.titleStrong))
    @Composable fun Switch(on: Boolean, onChange: (Boolean) -> Unit) {
        Box(Modifier.size(width = 40.dp, height = 24.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (on) (if (c.dark) Color(0xFF2563EB) else Color(0xFF3B82F6)) else if (c.dark) Color(0xFF404040) else Color(0xFFD4D4D8)).tapNoRipple { onChange(!on) }.padding(2.dp)) {
            Box(Modifier.align(if (on) Alignment.CenterEnd else Alignment.CenterStart).size(20.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.White))
        }
    }
    @Composable fun Toggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(label, modifier = Modifier.weight(1f), style = wsText(14f, 20f, 400, c.text))
            Switch(on, onChange)
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).tapNoRipple(onClose).padding(top = topInset, bottom = bottomInset), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 448.dp).fillMaxWidth().padding(16.dp).clip(shape).background(if (c.dark) Color(0xFF09090B) else Color.White).border(1.dp, if (c.dark) Color(0xFF27272A) else Color(0xFFE4E4E7), shape).tapNoRipple { }.verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LucideIcon(Lucide.Settings, 18.dp, c.titleStrong)
                Spacer(Modifier.width(8.dp))
                BasicText("Settings", modifier = Modifier.weight(1f), style = wsText(18f, 28f, 600, c.titleStrong))
                Box(Modifier.size(24.dp).tapNoRipple(onClose), contentAlignment = Alignment.Center) { LucideIcon(Lucide.X, 16.dp, grey) }
            }
            Column(Modifier.padding(top = 20.dp).fillMaxWidth().clip(shape).background(if (c.dark) Color(0x8027272A) else Color(0x80F4F4F5)).border(1.dp, if (c.dark) Color(0xFF27272A) else Color(0xFFE4E4E7), shape).padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(64.dp).clip(androidx.compose.foundation.shape.CircleShape)) { if (avatar != null) Image(avatar, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                BasicText("@${name ?: ""}", modifier = Modifier.weight(1f), style = wsText(18f, 28f, 400, c.text))
                if (!editing) Box(Modifier.size(28.dp).tapNoRipple { draft = name ?: ""; editing = true }, contentAlignment = Alignment.Center) { LucideIcon(Lucide.Pencil, 16.dp, grey) }
            }
            if (editing) {
                val canSave = draft != name && draft.isNotBlank()
                val save = {
                    if (canSave) scope.launch {
                        runCatching {
                            val (ok, free) = services.api.checkUsername(draft)
                            if (!ok) services.showToast("Invalid username") else if (!free) services.showToast("Username is taken") else {
                                services.api.setUsername(draft); services.userName = draft; editing = false
                            }
                        }.onFailure { services.showToast("Couldn't change username") }
                    }
                    Unit
                }
                val line = if (c.dark) Color(0xFF404040) else Color(0xFFD4D4D8)
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(6.dp)).border(1.dp, line, RoundedCornerShape(6.dp)).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
                        androidx.compose.foundation.text.BasicTextField(draft, { draft = it.trim() }, singleLine = true, textStyle = wsText(14f, 20f, 400, c.text), cursorBrush = androidx.compose.ui.graphics.SolidColor(c.text), modifier = Modifier.fillMaxWidth().enterToSubmit { save() })
                    }
                    BasicText("Cancel", modifier = Modifier.tapNoRipple { editing = false }.padding(horizontal = 6.dp, vertical = 6.dp), style = wsText(14f, 20f, 500, c.text))
                    BasicText("Save", modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(if (canSave) Color(0xFF3E63DD) else Color(0xFF9CA3AF)).tapNoRipple {
                        if (!canSave) return@tapNoRipple
                        scope.launch {
                            runCatching {
                                val (ok, free) = services.api.checkUsername(draft)
                                if (!ok) services.showToast("Invalid username") else if (!free) services.showToast("Username is taken") else {
                                    services.api.setUsername(draft); services.userName = draft; editing = false
                                }
                            }.onFailure { services.showToast("Couldn't change username") }
                        }
                    }.padding(horizontal = 10.dp, vertical = 6.dp), style = wsText(14f, 20f, 500, Color.White))
                }
            }
            }
            Column(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText("Credits", style = wsText(16f, 24f, 400, grey))
                    Box {
                        Box(Modifier.size(14.dp).tapNoRipple { creditsTip = !creditsTip }) { LucideIcon(Lucide.CircleQuestionMark, 14.dp, grey) }
                        if (creditsTip) dev.segually.websim.ui.components.AnchoredPopup(dev.segually.websim.ui.components.MenuSide.Center, { creditsTip = false }) {
                            BasicText("Credits come from daily claims and rewards. Everything you create spends credits based on what it actually uses.", modifier = Modifier.widthIn(max = 240.dp).clip(RoundedCornerShape(6.dp)).background(if (c.dark) Color(0xFF27272A) else Color(0xFF18181B)).padding(horizontal = 12.dp, vertical = 8.dp), style = wsText(12f, 16f, 400, Color.White))
                        }
                    }
                }
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(balance?.let { num(it) } ?: "…", style = wsText(30f, 36f, 700, c.titleStrong))
                    LucideIcon(WsIcons.Credits, 24.dp, c.titleStrong)
                }
            }
            Row(Modifier.padding(top = 20.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    BasicText("Current Plan", style = wsText(14f, 20f, 600, c.text))
                    BasicText(plan, style = wsText(12f, 16f, 400, grey))
                }
                BasicText("Manage Plan", modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(if (c.dark) Color(0xFF438EEF) else Color(0xFF3182ED)).tapNoRipple { services.openPage = "plan" }.padding(horizontal = 12.dp, vertical = 8.dp), style = wsText(14f, 20f, 500, Color.White))
            }
            Row(Modifier.padding(top = 16.dp).fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText("Theme", modifier = Modifier.weight(1f), style = wsText(14f, 20f, 600, c.text))
                Box {
                    Row(Modifier.width(96.dp).height(32.dp).clip(RoundedCornerShape(6.dp)).border(1.dp, if (c.dark) Color(0xFF404040) else Color(0xFFD4D4D8), RoundedCornerShape(6.dp)).tapNoRipple { themeMenu = true }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicText(dev.segually.websim.theme.ThemeChoice.mode.replaceFirstChar { it.uppercase() }, modifier = Modifier.weight(1f), style = wsText(14f, 20f, 400, c.text))
                        LucideIcon(Lucide.ChevronDown, 16.dp, grey)
                    }
                    if (themeMenu) dev.segually.websim.ui.components.AnchoredPopup(dev.segually.websim.ui.components.MenuSide.End, { themeMenu = false }) {
                        Column(Modifier.popIn().width(96.dp).clip(RoundedCornerShape(6.dp)).background(if (c.dark) Color(0xFF1B1B1D) else Color.White).border(1.dp, if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB), RoundedCornerShape(6.dp)).padding(4.dp)) {
                            listOf("light", "dark", "auto").forEach { m ->
                                BasicText(m.replaceFirstChar { it.uppercase() }, modifier = Modifier.fillMaxWidth().height(32.dp).tapNoRipple { dev.segually.websim.theme.ThemeChoice.mode = m; themeMenu = false }.padding(horizontal = 8.dp).wrapContentHeight(Alignment.CenterVertically), style = wsText(14f, 20f, 400, c.text))
                            }
                        }
                    }
                }
            }
            val st = settings
            Row(Modifier.padding(top = 8.dp).fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText("Chime", modifier = Modifier.weight(1f), style = wsText(14f, 20f, 600, c.text))
                if (st?.promptSfx != "off") st?.sfxAssetPath?.let { path -> Row(Modifier.weight(1.4f, fill = false).padding(end = 8.dp).tapNoRipple { services.api.playChime(path) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { LucideIcon(Lucide.Volume2, 14.dp, grey); BasicText(path.substringAfterLast('/'), maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(12f, 16f, 400, c.text)) } }
                Switch(st?.promptSfx != "off") { save("prompt_sfx", null, if (it) "on" else "off") }
            }
            Section("Email Notifications")
            Toggle("When usage limit refreshes", st?.usageRefreshEmails ?: true) { save("usage_refresh_emails", it) }
            Toggle("When your project is remixed", st?.remixEmails ?: true) { save("remix_emails", it) }
            Toggle("When you receive a comment", st?.replyEmails ?: true) { save("reply_emails", it) }
            Section("App Notifications")
            BasicText("Apps you've allowed to send notifications to your websim inbox.", style = wsText(14f, 20f, 400, grey))
            val subList = subs.orEmpty()
            if (subList.isEmpty()) BasicText("Apps you allow to notify you will appear here.", modifier = Modifier.padding(top = 8.dp), style = wsText(14f, 20f, 400, grey))
            else Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                subList.forEach { (pid, proj) ->
                    var on by remember(pid) { mutableStateOf(true) }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LaunchedEffect(pid) { services.ensureProject(pid) }
                        val src = proj?.thumbnail?.url ?: services.projectCache[pid]?.thumbnailSource
                        val img = dev.segually.websim.data.rememberImage(services.images, src?.let { services.images.thumbnailUrl(it) })
                        Box(Modifier.size(40.dp).clip(RoundedCornerShape(6.dp)).background(if (c.dark) Color(0xFF262626) else Color(0xFFF3F4F6))) { if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) }
                        BasicText(if (proj != null) proj.title?.ifBlank { null } ?: "Untitled" else "Unavailable project", maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f).tapNoRipple { if (proj != null) scope.launch { services.openProjectById(pid) } }, style = wsText(14f, 20f, 400, if (proj != null) c.text else grey))
                        Switch(on) { v -> on = v; scope.launch { runCatching { services.api.setSubscribed(pid, v) }.onFailure { on = !v; services.showToast(if (v) "Could not turn notifications back on" else "Could not mute this project") } } }
                    }
                }
            }
            services.api.background?.let { bg ->
                var on by remember { mutableStateOf(bg.isEnabled()) }
                // Android asks for permissions on its own screen, so look again when we come back.
                LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1000); on = bg.isEnabled() } }
                Row(Modifier.padding(top = 12.dp).fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(bg.label, modifier = Modifier.weight(1f), style = wsText(14f, 20f, 600, c.text))
                    Switch(on) { bg.setEnabled(it); on = if (it) bg.isEnabled() else false }
                }
            }
            Section("Identities")
            BasicText(if (showAll) "Show less" else "Show all", modifier = Modifier.padding(bottom = 8.dp).tapNoRipple { showAll = !showAll }, style = wsText(12f, 16f, 400, grey))
            val ruleBorder = if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB)
            @Composable fun ConnRow(name: String, connected: Boolean, detail: String? = null, action: String = "Connect", onTap: (() -> Unit)? = null) {
                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(6.dp)).background(if (c.dark) Color(0xFF262626) else Color(0xFFF3F4F6)), contentAlignment = Alignment.Center) { BasicText(name.take(1), style = wsText(16f, 24f, 600, c.text)) }
                    Column(Modifier.weight(1f)) {
                        BasicText(name, style = wsText(14f, 20f, 400, c.text))
                        if (detail != null) BasicText(detail, style = wsText(12f, 16f, 400, grey))
                    }
                    if (detail == null || connected) {
                        if (connected) Row(Modifier.then(if (onTap != null) Modifier.tapNoRipple(onTap) else Modifier), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            LucideIcon(Lucide.Check, 16.dp, Color(0xFF16A34A)); BasicText("Connected", style = wsText(14f, 20f, 400, c.text))
                        } else BasicText(action, modifier = Modifier.clip(RoundedCornerShape(4.dp)).tapNoRipple { if (onTap != null) onTap() else services.showToast("Connecting this account isn't available in the app yet") }.padding(horizontal = 8.dp, vertical = 6.dp), style = wsText(14f, 20f, 500, c.text))
                    }
                }
            }
            Column(Modifier.fillMaxWidth().clip(shape).border(1.dp, ruleBorder, shape)) {
                ConnRow("Discord", "discord" in identities, onTap = { linkProvider(dev.segually.websim.auth.AuthProvider.Discord) })
                if (showAll) { Box(Modifier.fillMaxWidth().height(1.dp).background(ruleBorder)); ConnRow("Google", "google" in identities, onTap = { linkProvider(dev.segually.websim.auth.AuthProvider.Google) }) }
            }
            Section("Integrations")
            Column(Modifier.fillMaxWidth().clip(shape).border(1.dp, ruleBorder, shape)) {
                ConnRow("ChatGPT", integrations["chatgpt"] == true, onTap = { chatgptDialog = true })
                Box(Modifier.fillMaxWidth().height(1.dp).background(ruleBorder))
                ConnRow("Claude", integrations["claude"] == true, detail = if (integrations["claude"] == true) "Signed in" else "Not signed in. Choose “Use your Claude plan” in a build’s model picker.", onTap = { integrations = integrations + ("claude" to false); services.showToast("Signed out of Claude"); scope.launch { runCatching { services.api.claudeSignOut() }.onFailure { integrations = integrations + ("claude" to true); services.showToast("Failed to sign out of Claude") } } })
                Box(Modifier.fillMaxWidth().height(1.dp).background(ruleBorder))
                ConnRow("YouTube", integrations["youtube"] == true, action = "Connect YouTube", onTap = if (integrations["youtube"] == true) ({ integrations = integrations + ("youtube" to false); services.showToast("YouTube disconnected"); scope.launch { runCatching { services.api.youtubeUnlink() }.onFailure { integrations = integrations + ("youtube" to true); services.showToast("Failed to disconnect YouTube") } } }) else null)
                Box(Modifier.fillMaxWidth().height(1.dp).background(ruleBorder))
                ConnRow("TikTok", integrations["tiktok"] == true, onTap = {
                    scope.launch {
                        if (integrations["tiktok"] == true) { integrations = integrations + ("tiktok" to false); services.showToast("TikTok disconnected"); runCatching { services.api.tiktokUnlink() }.onFailure { integrations = integrations + ("tiktok" to true); services.showToast("Failed to disconnect TikTok") } }
                        else {
                            services.api.startTikTokConnect()?.let { services.showToast(it); return@launch }
                            repeat(60) { kotlinx.coroutines.delay(2000); if (runCatching { services.api.integrationStatus() }.getOrNull()?.get("tiktok") == true) { integrations = integrations + ("tiktok" to true); return@launch } }
                        }
                    }
                })
            }
            if (chatgptDialog) ChatGptDialog(services, integrations["chatgpt"] == true, onClose = { chatgptDialog = false }) { integrations = integrations + ("chatgpt" to it) }
            Section("Connected apps")
            BasicText("Apps you've connected to your Websim account, like ChatGPT. They can build and read projects as you until you revoke them.", style = wsText(14f, 20f, 400, grey))
            val list = apps
            BasicText(if (list == null) "…" else if (list.isEmpty()) "No apps are connected to your account." else list.joinToString { it.name ?: "App" }, modifier = Modifier.padding(top = 8.dp), style = wsText(14f, 20f, 400, grey))
            Section("Developer")
            BasicText("Developer settings", modifier = Modifier.clip(RoundedCornerShape(4.dp)).tapNoRipple { services.openPage = "developer" }.padding(vertical = 4.dp), style = wsText(14f, 20f, 500, if (c.dark) Color(0xFF60A5FA) else Color(0xFF2563EB)))
            Section("About")
            BasicText("An unofficial, community-built mobile app for websim.com. Open source (GPL-3.0).", style = wsText(14f, 20f, 400, grey))
            val uri = androidx.compose.ui.platform.LocalUriHandler.current
            BasicText("github.com/Segually/websim-mobile", modifier = Modifier.padding(top = 8.dp).tapNoRipple { runCatching { uri.openUri("https://github.com/Segually/websim-mobile") } }, style = wsText(14f, 20f, 500, if (c.dark) Color(0xFF60A5FA) else Color(0xFF2563EB)))
        }
    }
}

/** The rail's Credits popover: balance and the reward rows (`GET /user/balances`, `GET /user/rewards`). */
@Composable
private fun CreditsPanel(services: AppServices, landscape: Boolean, topInset: Dp, bottomInset: Dp, onClose: () -> Unit) {
    val c = WsTheme.colors
    var balance by remember { mutableStateOf<Long?>(services.peek<dev.segually.websim.data.Balances>("balances")?.let { it.credit + it.subscriptionCredit }) }
    var rewards by remember { mutableStateOf<List<dev.segually.websim.data.Reward>>(services.peek("rewards") ?: emptyList()) }
    var about by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(Unit) {
        kotlinx.coroutines.coroutineScope {
            launch { services.fetchCached("balances") { services.api.balances() }?.let { balance = it.credit + it.subscriptionCredit } }
            launch { services.fetchCached("rewards") { services.api.rewards() }?.let { rewards = it } }
        }
    }
    val grey = if (c.dark) Color(0xFF9CA3AF) else Color(0xFF4B5563)
    val card = if (c.dark) Color(0xFF262626) else Color.White
    val border = if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB)
    val shape = RoundedCornerShape(8.dp)
    val daily = rewards.firstOrNull { it.type == "daily_claim" }
    val tip = rewards.firstOrNull { it.type == "tip" }
    val weekly = rewards.firstOrNull { it.type == "weekly_claim" }
    @Composable fun RewardRow(title: String, sub: String, amount: Long? = null, bold: Boolean = true, action: String? = null, onTap: (() -> Unit)? = null, dot: Boolean = false) {
        Box(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(shape).background(card).border(1.dp, border, shape).then(if (onTap != null) Modifier.tapNoRipple(onTap) else Modifier).padding(horizontal = 12.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    BasicText(title, style = wsText(14f, 20f, if (bold) 700 else 400, if (bold) c.text else grey))
                    if ('♦' in sub) Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicText(sub.substringBefore('♦'), style = wsText(12f, 16f, 400, grey))
                        LucideIcon(WsIcons.Credits, 12.dp, grey)
                        BasicText(sub.substringAfter('♦'), style = wsText(12f, 16f, 400, grey))
                    } else BasicText(sub, style = wsText(12f, 16f, 400, grey))
                }
                if (amount != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText("$amount", style = wsText(14f, 20f, if (bold) 700 else 400, if (bold) c.text else grey))
                    LucideIcon(WsIcons.Credits, 12.dp, if (bold) c.text else grey)
                }
                if (action != null) BasicText(action, modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(if (c.dark) Color(0x3C2F62FF) else Color(0x120047F1)).padding(horizontal = 8.dp, vertical = 4.dp), style = wsText(12f, 16f, 500, if (c.dark) Color(0xFF9EB1FF) else Color(0xC5002BB7)))
            }
            if (dot) Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0xFFEF4444)))
        }
    }
    var dimOn by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { dimOn = true }
    val dim by androidx.compose.animation.core.animateFloatAsState(if (dimOn) 0.4f else 0f, androidx.compose.animation.core.tween(150, easing = dev.segually.websim.ui.components.SiteEase))
    Box(Modifier.fillMaxSize().background(if (landscape) Color.Transparent else Color.Black.copy(alpha = dim)).tapNoRipple(onClose).padding(top = topInset, bottom = bottomInset), contentAlignment = if (landscape) DesktopDock.menuAlignment() else Alignment.Center) {
        Column(Modifier.popIn().then(if (landscape) Modifier.padding(DesktopDock.menuPadding(RailThickness + 8.dp, 0.dp, 0.dp, 0.dp, 0.dp)) else Modifier.padding(16.dp)).width(350.dp).clip(shape).background(if (c.dark) Color(0xFF1B1B1D) else Color.White).border(1.dp, border, shape).tapNoRipple { }.padding(16.dp)) {
            if (about) { AboutCredits(c, grey, border) { about = false }; return@Column }
            Box(Modifier.fillMaxWidth()) {
                BasicText("Credits", modifier = Modifier.fillMaxWidth(), style = wsText(16f, 24f, 400, c.text).copy(textAlign = TextAlign.Center))
                Box(Modifier.align(Alignment.CenterEnd).size(24.dp).tapNoRipple { about = true }, contentAlignment = Alignment.Center) { LucideIcon(Lucide.Info, 15.dp, grey) }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                BasicText(balance?.let { num(it) } ?: "…", style = wsText(30f, 36f, 700, c.titleStrong))
                LucideIcon(WsIcons.Credits, 24.dp, c.titleStrong)
            }
            if (weekly != null) {
                if (weekly.rewardAmount > 0) RewardRow("Weekly Plan Credits", "Claim your weekly plan credits", amount = weekly.rewardAmount, dot = true, onTap = {
                    scope.launch {
                        runCatching { services.api.claimReward("weekly_claim") }.onSuccess { r ->
                            rewards = rewards.map { old -> r.firstOrNull { it.type == old.type } ?: old }
                            services.refreshRewards()
                            runCatching { services.api.balances() }.onSuccess { balance = it.credit + it.subscriptionCredit }
                        }.onFailure { services.showToast("Couldn't claim credits") }
                    }
                })
                else if (weekly.nextClaimAt != null) RewardRow(
                    "Weekly Plan Credits",
                    if (weekly.nextClaimAmount <= 0) "Maxed out · spend credits before your next grant"
                    else "Next ${num(weekly.nextClaimAmount)} credits in " + (dev.segually.websim.data.parseInstant(weekly.nextClaimAt)?.let { untilLabel(it) } ?: ""),
                    bold = false,
                )
            }
            if (daily != null) {
                if (daily.canClaim && daily.rewardAmount > 0) RewardRow("Daily Credits", if (daily.currentStreak > 0) "Claim free credits · ${daily.currentStreak} day streak" else "Claim your free credits", amount = daily.rewardAmount, dot = true, onTap = {
                    scope.launch {
                        runCatching { services.api.claimReward("daily_claim") }.onSuccess { r ->
                            rewards = rewards.map { old -> r.firstOrNull { it.type == old.type } ?: old }
                            services.refreshRewards()
                            runCatching { services.api.balances() }.onSuccess { balance = it.credit + it.subscriptionCredit }
                        }.onFailure { services.showToast("Couldn't claim credits") }
                    }
                })
                else RewardRow("Daily Credits", daily.nextClaimAt?.let { at -> dev.segually.websim.data.parseInstant(at)?.let { "Next claim in " + untilLabel(it) } } ?: "Come back tomorrow", bold = false)
            }
            RewardRow("Tipped Credits", "Given by other users", amount = tip?.rewardAmount ?: 0, bold = (tip?.rewardAmount ?: 0) > 0, dot = (tip?.rewardAmount ?: 0) > 0, onTap = if ((tip?.rewardAmount ?: 0) > 0) ({
                // `POST /user/rewards/claim {type: "tip"}` moves the tipped credits into the balance (verified live: 250 → balance).
                scope.launch {
                    runCatching { services.api.claimReward("tip") }.onSuccess { r ->
                        rewards = rewards.map { old -> r.firstOrNull { it.type == old.type } ?: old }
                        services.refreshRewards()
                        runCatching { services.api.balances() }.onSuccess { balance = it.credit + it.subscriptionCredit }
                    }.onFailure { services.showToast("Couldn't claim credits") }
                }
            }) else null)
            // The site's "Learn more" is a link to /@websim/earn-with-videos (project i9y1z07ovqy78mzekmc8, read from its requests).
            RewardRow("Video Rewards Program", "Earn ♦ by sharing videos", action = "Learn more", onTap = {
                scope.launch {
                    services.ensureProject("i9y1z07ovqy78mzekmc8")
                    val entry = services.projectCache["i9y1z07ovqy78mzekmc8"]
                    if (entry != null) { onClose(); services.openProject = entry } else services.showToast("Couldn't open the page")
                }
            })
            RewardRow("Purchased Credits", "", bold = false, action = "Buy credits", onTap = { onClose(); services.openPage = "plan" })
            RewardRow("Upgrade Plan", "Get weekly credits and more features", action = "View plans", onTap = { onClose(); services.openPage = "plan" })
        }
    }
}

/** The site's countdown: "5h 12m" or "42m". */
private fun untilLabel(at: kotlinx.datetime.Instant): String {
    val minutes = ((at.toEpochMilliseconds() - kotlin.time.Clock.System.now().toEpochMilliseconds()).coerceAtLeast(0) / 60_000)
    val h = minutes / 60
    return if (h > 0) "${h}h ${minutes % 60}m" else "${minutes % 60}m"
}

/** The ⓘ view of the Credits popover ("About credits"): copy, icons and sizes read from the live page. */
@Composable
private fun AboutCredits(c: dev.segually.websim.theme.WsPalette, grey: Color, border: Color, onBack: () -> Unit) {
    val icon = if (c.dark) Color(0xFF9CA3AF) else Color(0xFF6B7280)
    val label = wsText(12f, 20f, 500, if (c.dark) Color(0xFFF1F7FE).copy(alpha = 0.71f) else Color(0xFF000714).copy(alpha = 0.624f)).copy(letterSpacing = 0.3.sp)
    val shape = RoundedCornerShape(8.dp)
    @Composable fun Group(title: String, rows: List<Pair<androidx.compose.ui.graphics.vector.ImageVector, String>>) {
        BasicText(title.uppercase(), modifier = Modifier.padding(top = 8.dp, bottom = 4.dp), style = label)
        Column(Modifier.fillMaxWidth().clip(shape).border(1.dp, border, shape).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            rows.forEach { (ic, text) ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.padding(top = 2.dp)) { LucideIcon(ic, 16.dp, icon) }
                    BasicText(text, style = wsText(14f, 20f, 400, c.text))
                }
            }
        }
    }
    Box(Modifier.fillMaxWidth()) {
        BasicText("About credits", modifier = Modifier.fillMaxWidth(), style = wsText(16f, 24f, 500, c.text).copy(textAlign = TextAlign.Center))
        Box(Modifier.align(Alignment.CenterEnd).size(24.dp).clip(RoundedCornerShape(4.dp)).background(if (c.dark) Color(0xFF262626) else Color(0xFFF3F4F6)).tapNoRipple(onBack), contentAlignment = Alignment.Center) { LucideIcon(Lucide.X, 14.dp, grey) }
    }
    Group("How to earn", listOf(
        Lucide.CalendarCheck to "Claim your daily credits",
        Lucide.Globe to "Time spent on your projects by visitors who arrived from outside websim. Shared across a project and its forks.",
        Lucide.HandHeart to "Tips from other users",
        Lucide.Video to "Sharing videos of your projects",
        Lucide.ShoppingBag to "Buying credits",
    ))
    Group("What they're for", listOf(
        Lucide.Hammer to "Building with the Websim Agent",
        Lucide.Sparkles to "Generating assets in your projects",
        Lucide.Gift to "Tipping your favourite creators",
    ))
    BasicText("Websim Credits are not a cryptocurrency or form of investment, and cannot be exchanged for legal tender.", modifier = Modifier.padding(top = 16.dp), style = wsText(12f, 20f, 400, if (c.dark) Color(0xFFF1F7FE).copy(alpha = 0.71f) else Color(0xFF000714).copy(alpha = 0.624f)))
}

/** ChatGPT connect (device-code sign-in) and disconnect confirm, as the site's `Dm` dialog and `Am` text. */
@Composable
private fun ChatGptDialog(services: AppServices, connected: Boolean, onClose: () -> Unit, onChanged: (Boolean) -> Unit) {
    dev.segually.websim.platform.ProjectOverlay.Cover()
    val c = WsTheme.colors
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var code by remember { mutableStateOf<dev.segually.websim.data.WebsimApi.DeviceCode?>(null) }
    var done by remember { mutableStateOf<String?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun begin() {
        err = null; code = null
        scope.launch {
            runCatching {
                val dc = services.api.openaiStart(); code = dc
                val until = kotlin.time.TimeSource.Monotonic.markNow() + kotlin.time.Duration.parse("15m")
                while (until.hasNotPassedNow()) {
                    kotlinx.coroutines.delay(dc.intervalSec * 1000L)
                    val r = services.api.openaiPoll(dc)
                    if (r != null) { done = listOfNotNull(r.first, r.second).joinToString(" · "); onChanged(true); return@runCatching }
                }
                error("That code expired — start the sign-in again.")
            }.onFailure { if (it !is kotlinx.coroutines.CancellationException) { err = it.message; code = null } }
        }
    }
    LaunchedEffect(Unit) { if (!connected) begin() }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose) {
        val shape = RoundedCornerShape(8.dp)
        Column(Modifier.popIn().widthIn(max = 380.dp).clip(shape).background(if (c.dark) Color(0xFF1B1B1D) else Color.White).border(1.dp, if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB), shape).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val grey = if (c.dark) Color(0xFF9CA3AF) else Color(0xFF4B5563)
            @Composable fun Btn(label: String, fill: Color?, fg: Color, onTap: () -> Unit) = BasicText(label, modifier = Modifier.clip(RoundedCornerShape(4.dp)).then(if (fill != null) Modifier.background(fill) else Modifier.border(1.dp, if (c.dark) Color(0xFF404040) else Color(0xFFD4D4D8), RoundedCornerShape(4.dp))).tapNoRipple(onTap).padding(horizontal = 12.dp, vertical = 8.dp), style = wsText(14f, 20f, 500, fg))
            if (connected && done == null) {
                BasicText("Disconnect ChatGPT", style = wsText(18f, 28f, 600, c.text))
                BasicText("Disconnect stops builds that have access to your ChatGPT account, even if they're currently using another model. Other builds keep running.", style = wsText(14f, 20f, 400, grey))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    Btn("Cancel", null, c.text) { onClose() }
                    Btn(if (busy) "Disconnecting…" else "Disconnect ChatGPT", Color(0xFFE5484D), Color.White) {
                        if (!busy) { busy = true; onChanged(false); onClose(); scope.launch { runCatching { services.api.openaiDisconnect() }.onFailure { onChanged(true); services.showToast("Failed to disconnect ChatGPT") } } }
                    }
                }
            } else if (done != null) {
                BasicText("ChatGPT connected", style = wsText(18f, 28f, 600, c.text))
                if (done!!.isNotBlank()) BasicText(done!!, style = wsText(14f, 20f, 400, grey))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { Btn("Done", Color(0xFF3E63DD), Color.White) { onClose() } }
            } else {
                BasicText("Connect your ChatGPT account", style = wsText(18f, 28f, 600, c.text))
                val dc = code
                if (err != null) {
                    BasicText(err!!, style = wsText(14f, 20f, 400, Color(0xFFE5484D)))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) { Btn("Close", null, c.text) { onClose() }; Btn("Try again", Color(0xFF3E63DD), Color.White) { begin() } }
                } else if (dc == null) BasicText("Starting…", style = wsText(14f, 20f, 400, grey))
                else {
                    BasicText("Open ${dc.verificationUrl} on any device and enter this code to approve the connection.", style = wsText(14f, 20f, 400, grey))
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(if (c.dark) Color(0xFF262626) else Color(0xFFF3F4F6)).tapNoRipple { clipboard.setText(androidx.compose.ui.text.AnnotatedString(dc.userCode)); services.showToast("Code copied") }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicText(dc.userCode, modifier = Modifier.weight(1f), style = wsText(20f, 28f, 600, c.text).copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, letterSpacing = 2.sp))
                        LucideIcon(Lucide.Copy, 16.dp, grey)
                    }
                    BasicText("Waiting for approval…", style = wsText(12f, 16f, 400, grey))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { Btn("Cancel", null, c.text) { onClose() } }
                }
            }
        }
    }
}
