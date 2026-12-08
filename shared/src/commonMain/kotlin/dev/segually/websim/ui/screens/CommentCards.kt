package dev.segually.websim.ui.screens

import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.fillMaxHeight

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ChartBar
import com.composables.icons.lucide.CircleCheck
import com.composables.icons.lucide.Lock
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Pin
import com.composables.icons.lucide.Trophy
import dev.segually.websim.data.ApiComment
import dev.segually.websim.data.AppServices
import dev.segually.websim.data.PollCard
import dev.segually.websim.data.PollState
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.components.tapNoRipple
import dev.segually.websim.ui.plainGlyphs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Radix `variant="soft"` size-1 badge colours, measured from the live site (light, dark). */
internal enum class BadgeKind(val lightBg: Color, val lightFg: Color, val darkBg: Color, val darkFg: Color) {
    Gold(Color(0x18756000), Color(0xB4362100), Color(0x15F8ECBB), Color(0xC8FEE7C6)),
    Purple(Color(0x128E00F1), Color(0xBA52009A), Color(0x2DC150FF), Color(0xFFD19DFF)),
    Blue(Color(0x19008FF5), Color(0xF2006DCB), Color(0x3A0077FF), Color(0xFF70B8FF)),
    Gray(Color(0x0F000033), Color(0x9F000714), Color(0x14DDEAF8), Color(0xB5F1F7FE)),
    Green(Color(0x1900A433), Color(0xDE00713F), Color(0x1E22FF99), Color(0xD446FEA5)),
}

@Composable
internal fun SoftBadge(text: String, kind: BadgeKind, mono: Boolean = false) {
    val dark = WsTheme.colors.dark
    Box(Modifier.height(20.dp).clip(RoundedCornerShape(3.dp)).background(if (dark) kind.darkBg else kind.lightBg).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
        BasicText(text, maxLines = 1, style = wsText(12f, 16f, 500, if (dark) kind.darkFg else kind.lightFg))
    }
}

/** The green `♦ amount` chip a tip comment carries in its header. */
@Composable
internal fun TipChip(amount: Int) {
    val dark = WsTheme.colors.dark
    val fg = if (dark) BadgeKind.Green.darkFg else BadgeKind.Green.lightFg
    Box(Modifier.height(20.dp).clip(RoundedCornerShape(3.dp)).background(if (dark) BadgeKind.Green.darkBg else BadgeKind.Green.lightBg).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
        BasicText(buildAnnotatedString {
            append("$amount")
            withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append("♦".plainGlyphs()) }
        }, maxLines = 1, style = wsText(12f, 16f, 500, fg))
    }
}

/** `data-tipped-comment` wrapper: green gradient, 1px emerald border + ring (measured). */
@Composable
internal fun Modifier.tipped(on: Boolean): Modifier {
    if (!on) return this
    val dark = WsTheme.colors.dark
    val brush = if (dark) Brush.horizontalGradient(listOf(Color(30, 41, 59).copy(alpha = 0.6f), Color(5, 46, 22).copy(alpha = 0.4f), Color(30, 41, 59).copy(alpha = 0.6f)))
    else Brush.horizontalGradient(listOf(Color(240, 253, 244).copy(alpha = 0.35f), Color(236, 253, 245).copy(alpha = 0.25f), Color(240, 253, 244).copy(alpha = 0.35f)))
    val border = if (dark) Color(22, 101, 52).copy(alpha = 0.3f) else Color(110, 231, 183).copy(alpha = 0.5f)
    val ring = if (dark) Color(21, 128, 61).copy(alpha = 0.2f) else Color(52, 211, 153).copy(alpha = 0.15f)
    val shape = RoundedCornerShape(12.dp)
    return this.padding(vertical = 4.dp).background(brush, shape).border(1.dp, border, shape).border(1.dp, ring, shape).padding(horizontal = 8.dp, vertical = 4.dp)
}

private fun leftLabel(ms: Long): String {
    val t = ms / 60000
    if (t < 1) return "<1m"
    val d = t / 1440; val h = t % 1440 / 60
    return if (d > 0) "${d}d ${h}h" else if (h > 0) "${h}h ${t % 60}m" else "${t}m"
}

/** The site's `dee` poll card (v2): radio rows while open, result bars once closed. */
@Composable
internal fun PollCardView(poll: PollCard, comment: ApiComment, services: AppServices) {
    val dark = WsTheme.colors.dark
    val scope = rememberCoroutineScope()
    val pid = comment.projectId ?: return
    var state by remember(comment.id) { mutableStateOf<PollState?>(null) }
    var failed by remember(comment.id) { mutableStateOf(false) }
    var now by remember(comment.id) { mutableStateOf(kotlin.time.Clock.System.now().toEpochMilliseconds()) }
    val expires = poll.expiresAt?.let { runCatching { kotlinx.datetime.Instant.parse(it).toEpochMilliseconds() }.getOrNull() }
    LaunchedEffect(comment.id) { runCatching { services.api.poll(pid, comment.id) }.onSuccess { state = it }.onFailure { failed = true } }
    val closed = state?.closed == true || (expires != null && expires <= now)
    LaunchedEffect(comment.id, closed) { while (expires != null && !closed) { delay(30_000); now = kotlin.time.Clock.System.now().toEpochMilliseconds() } }
    val counts = state?.counts
    val total = state?.total ?: 0
    val mine = state?.myVote
    val top = counts?.maxOrNull() ?: 0
    val signedIn = (services.userId != null)
    val canVote = signedIn && !closed && !failed
    val ink = if (dark) Color(0xFFF3F4F6) else Color(0xFF111827)
    val soft = if (dark) Color(0xFFA3A3A3) else Color(0xFF6B7280)
    val line = if (dark) Color(0xFF404040) else Color(0xFFE5E7EB)
    val blue = if (dark) Color(0xFF60A5FA) else Color(0xFF2563EB)
    Column(
        Modifier.padding(top = 8.dp, bottom = 4.dp).widthIn(max = 448.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (dark) Color(0xFF171717) else Color.White).border(1.dp, line, RoundedCornerShape(12.dp)).padding(12.dp),
    ) {
        if (closed) Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            LucideIcon(Lucide.Lock, 12.dp, soft)
            BasicText("Poll closed", style = wsText(12f, 16f, 500, soft))
        }
        Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.padding(top = 2.dp)) { LucideIcon(Lucide.ChartBar, 16.dp, if (dark) Color(0xFF737373) else Color(0xFF9CA3AF)) }
            BasicText(poll.question, style = wsText(15f, 20.6f, 600, ink))
        }
        val labels = poll.options
        if (closed) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                labels.forEachIndexed { i, label ->
                    val n = counts?.getOrNull(i) ?: 0
                    val pct = if (total > 0) (n * 100f / total).roundToInt() else 0
                    val win = counts != null && total > 0 && n == top
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.weight(2f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (mine == i) LucideIcon(Lucide.CircleCheck, 14.dp, blue)
                            BasicText(label, modifier = Modifier.weight(1f, fill = false), style = wsText(14f, 20f, if (win) 600 else 400, if (win) ink else (if (dark) Color(0xFFA3A3A3) else Color(0xFF4B5563))))
                            if (win) LucideIcon(Lucide.Trophy, 14.dp, Color(0xFFF59E0B))
                        }
                        Box(Modifier.weight(3f).height(8.dp).clip(CircleShape).background(if (dark) Color(0xFF262626) else Color(0xFFF3F4F6))) {
                            Box(Modifier.fillMaxWidth(if (counts != null) pct / 100f else 0f).height(8.dp).clip(CircleShape).background(if (win) Color(0xFF3B82F6) else (if (dark) Color(0xFF525252) else Color(0xFFD1D5DB))))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (counts != null) {
                                BasicText("$pct%", modifier = Modifier.widthIn(min = 32.dp), style = wsText(12f, 16f, 400, if (dark) Color(0xFFD1D5DB) else Color(0xFF4B5563)).copy(textAlign = androidx.compose.ui.text.style.TextAlign.End))
                                BasicText("$n ${if (n == 1) "vote" else "votes"}", style = wsText(12f, 16f, 400, soft))
                            }
                        }
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                labels.forEachIndexed { i, label ->
                    val sel = mine == i
                    val n = counts?.getOrNull(i) ?: 0
                    val pct = if (total > 0) (n * 100f / total).roundToInt() else 0
                    val shape = RoundedCornerShape(8.dp)
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = 38.dp).clip(shape).border(1.dp, if (sel) (if (dark) Color(0xFF60A5FA) else Color(0xFF3B82F6)) else line, shape)
                            .tapNoRipple { if (canVote && !sel) { val before = state; state = before?.withVote(i); scope.launch { runCatching { services.api.votePoll(pid, comment.id, i) }.onSuccess { state = it }.onFailure { state = before } } } },
                    ) {
                        Box(Modifier.matchParentSize()) { Box(Modifier.fillMaxWidth(if (counts != null) pct / 100f else 0f).fillMaxHeight().background(if (sel) (if (dark) Color(0x3360A5FA) else Color(0x263B82F6)) else (if (dark) Color(0xFF262626) else Color(0xFFF3F4F6)))) }
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                                if (sel) LucideIcon(Lucide.CircleCheck, 16.dp, blue)
                                else Box(Modifier.size(14.dp).border(1.dp, if (dark) Color(0xFF737373) else Color(0xFF9CA3AF), CircleShape))
                            }
                            BasicText(label, modifier = Modifier.weight(1f), style = wsText(14f, 20f, if (sel) 500 else 400, ink))
                            if (counts != null) BasicText("$pct%", style = wsText(14f, 20f, 400, if (dark) Color(0xFFD1D5DB) else Color(0xFF4B5563)))
                        }
                    }
                }
            }
        }
        val foot = buildList {
            add("$total ${if (total == 1) "vote" else "votes"}")
            add(if (closed) "Final results" else if (expires != null) "${leftLabel(expires - now)} left" else "Open")
            if (!closed && counts == null && mine == null && !failed) add(if (canVote) "Vote to see results" else "Results when it closes")
            if (!closed && mine != null) add("Tap another option to change your vote")
            if (failed) add("Results unavailable")
        }
        BasicText(foot.joinToString("  ·  "), modifier = Modifier.padding(top = 10.dp), style = wsText(12f, 16f, 400, if (dark) Color(0xFFA3A3A3) else Color(0xFF6B7280)))
    }
}

@Composable
internal fun PinnedMark(comment: ApiComment) {
    val c = WsTheme.colors
    LucideIcon(Lucide.Pin, 12.dp, if (c.dark) Color(0xFF9CA3AF) else Color(0xFF6B7280))
}

/** Header badges after the username: Creator / Admin. */
@Composable
internal fun AuthorBadge(comment: ApiComment, creatorId: String?) {
    val a = comment.author ?: return
    if (creatorId != null && a.id == creatorId) SoftBadge("Creator", BadgeKind.Gold)
    else if (a.isAdmin) SoftBadge("Admin", BadgeKind.Purple)
}

/** Header badges after the name: AI / App / tip chip, in the site's order. */
@Composable
internal fun SourceBadges(comment: ApiComment) {
    when (comment.source) { "api" -> SoftBadge("AI", BadgeKind.Blue); "project" -> SoftBadge("App", BadgeKind.Gray) }
}

/** The site's `hee`: a version-1 poll, voted with reactions (each option's emoji), shown as bars of the reaction counts. */
@Composable
internal fun LegacyPollCard(poll: PollCard, comment: ApiComment, services: AppServices, onToggle: (String) -> Unit) {
    val dark = WsTheme.colors.dark
    val me = services.userId
    val expires = poll.expiresAt?.let { runCatching { kotlinx.datetime.Instant.parse(it).toEpochMilliseconds() }.getOrNull() }
    var now by remember(comment.id) { mutableStateOf(kotlin.time.Clock.System.now().toEpochMilliseconds()) }
    val closed = expires != null && expires <= now
    LaunchedEffect(comment.id, closed) { while (expires != null && !closed) { delay(1000); now = kotlin.time.Clock.System.now().toEpochMilliseconds() } }
    val names = poll.emojis.map { (it ?: "").replace(":", "") }
    val rs = comment.reactions.filter { it.emoji.name in names }
    val total = rs.sumOf { it.userIds.size }
    val top = rs.maxOfOrNull { it.userIds.size } ?: 0
    val voted = me != null && rs.any { me in it.userIds }
    val locked = closed || me == null
    val ink = if (dark) Color(0xFFF3F4F6) else Color(0xFF111827)
    val soft = if (dark) Color(0xFFA3A3A3) else Color(0xFF6B7280)
    val shape = RoundedCornerShape(8.dp)
    Column(Modifier.padding(top = 4.dp).widthIn(max = 384.dp).fillMaxWidth().clip(shape).border(1.dp, if (dark) Color(0xFF404040) else Color(0xFFE5E7EB), shape).padding(8.dp)) {
        BasicText(poll.question, modifier = Modifier.padding(bottom = 8.dp), style = wsText(14f, 20f, 500, ink))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            poll.options.forEachIndexed { i, label ->
                val name = names[i]
                val users = rs.firstOrNull { it.emoji.name == name }?.userIds ?: emptyList()
                val pct = if (total > 0) (users.size * 100f / total).roundToInt() else 0
                val win = closed && total > 0 && users.size == top && top > 0
                val mine = me != null && me in users
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).then(if (!locked) Modifier.tapNoRipple { onToggle(name) } else Modifier.alpha(0.8f)).padding(4.dp)) {
                    Box(Modifier.matchParentSize()) { Box(Modifier.fillMaxWidth(pct / 100f).fillMaxHeight().background((if (win) Color(0xFF60A5FA) else Color(0xFF9CA3AF)).copy(alpha = 0.4f))) }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.padding(4.dp)) { EmojiGlyph(services, name, 16.dp, ink) }
                            BasicText(label, style = wsText(12f, 16f, if (win) 500 else 400, if (win) (if (dark) Color(0xFFDBEAFE) else Color(0xFF1E3A8A)) else ink))
                            if (mine) BasicText("✓", modifier = Modifier.padding(start = 4.dp), style = wsText(14f, 20f, 400, ink))
                        }
                        BasicText("$pct%", style = wsText(12f, 16f, 400, if (win) Color(0xFF2563EB) else soft))
                    }
                }
            }
        }
        val left = if (expires != null && !closed) (expires - now).let { ms -> val d = ms / 86_400_000; val h = ms % 86_400_000 / 3_600_000; val m = ms % 3_600_000 / 60_000; val sec = ms % 60_000 / 1000; if (d > 0) "${d}d ${h}h" else if (h > 0) "${h}h ${m}m" else if (m > 0) "${m}m ${sec}s" else "${sec}s" } else null
        Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(1.dp).background(if (dark) Color(0xFF374151) else Color(0xFFE5E7EB)))
        BasicText("$total ${if (total == 1) "vote" else "votes"}${if (closed) " • Final results" else if (left != null) " • $left left" else ""}", modifier = Modifier.padding(top = 4.dp), style = wsText(12f, 16f, 400, soft))
    }
}

/** The tally as it will read once this vote lands (shown before the server answers; replaced by its answer or rolled back). */
private fun PollState.withVote(i: Int): PollState = copy(
    counts = counts?.toMutableList()?.also { l ->
        myVote?.let { if (it in l.indices) l[it] = maxOf(0, l[it] - 1) }
        if (i in l.indices) l[i] = l[i] + 1
    },
    total = if (myVote == null) total + 1 else total,
    myVote = i,
)
