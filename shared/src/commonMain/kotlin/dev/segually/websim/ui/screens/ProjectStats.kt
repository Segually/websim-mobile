package dev.segually.websim.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.segually.websim.data.AppServices
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.plainGlyphs
import dev.segually.websim.ui.LucideIcon
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.ChartNoAxesColumn
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Clock
import com.composables.icons.lucide.Laptop
import com.composables.icons.lucide.Smartphone
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.contentOrNull

private sealed interface Stats { data object Loading : Stats; class Error(val message: String) : Stats; class Ok(val data: JsonObject) : Stats }

private fun JsonObject.num(k: String): Double = (this[k] as? JsonPrimitive)?.doubleOrNull ?: 0.0
private fun JsonObject.text(k: String): String = (this[k] as? JsonPrimitive)?.contentOrNull ?: ""
private fun JsonObject.list(k: String): List<JsonObject> = (this[k] as? JsonArray)?.mapNotNull { (it as? JsonObject) ?: ((it as? JsonArray)?.firstOrNull() as? JsonObject) } ?: emptyList()
/** Milliseconds shown as the largest whole unit only ("23s", "5m", "2h", "1d"), like the site's duration formatter. */
private fun axis(v: Double): String = if (v >= 1e6) "${(v / 1e6 * 10).toLong() / 10.0}M" else if (v >= 1e3) "${(v / 1e3 * 10).toLong() / 10.0}k" else "${v.toLong()}"
private fun dayLabel(iso: String): String { val p = iso.take(10).split("-"); return if (p.size == 3) "${p[1].toInt()}/${p[2].toInt()}" else iso }
private fun playtime(ms: Double): String { val t = (ms / 1000).toLong(); return when { t >= 86400 -> "${t / 86400}d"; t >= 3600 -> "${t / 3600}h"; t >= 60 -> "${t / 60}m"; else -> "${t}s" } }

/** The Analytics tab (`StatsPanel`): totals, cumulative views, device split, countries, referrers, engagement credits, tips. */
@Composable
internal fun ProjectStatsPane(projectId: String, totalViews: Long, services: AppServices) {
    val c = WsTheme.colors
    val state by produceState<Stats>(services.peek<kotlinx.serialization.json.JsonObject>("analytics:$projectId")?.let { Stats.Ok(it) } ?: Stats.Loading, projectId) { value = runCatching { Stats.Ok(services.api.projectAnalytics(projectId).also { services.putCache("analytics:$projectId", it) }) }.getOrElse { if (value is Stats.Ok) value else Stats.Error(it.message ?: "Forbidden") } }
    val muted = if (c.dark) Color(0xFFA3A3A3) else Color(0xFF6B7280)
    when (val s = state) {
        Stats.Loading -> BasicText("...", modifier = Modifier.padding(40.dp), style = wsText(14f, 20f, 400, muted))
        is Stats.Error -> BasicText(s.message, modifier = Modifier.padding(40.dp), style = wsText(14f, 20f, 400, muted))
        is Stats.Ok -> {
            val d = s.data
            val views = totalViews
            val play = d.list("playtime_stats").firstOrNull()
            val daily = d.list("daily_stats")
            val earned = daily.sumOf { it.num("engagement_rewards_earned") } + daily.sumOf { it.num("offplatform_engagement_rewards_earned") }
            val mobile = d.num("mobile_ratio")
            val border = if (c.dark) Color(0xFF27272A) else Color(0xFFE4E4E7)
            LazyColumn(Modifier.fillMaxWidth().fillMaxHeight(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        listOf(Triple("Total Views", "$views", Lucide.ChartNoAxesColumn), Triple("Total Time", playtime(play?.num("total_active_dur") ?: 0.0), Lucide.Play), Triple("Avg Time", playtime(play?.num("avg_active_dur") ?: 0.0), Lucide.Clock)).forEach { (label, v, icon) ->
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).border(1.dp, border, RoundedCornerShape(8.dp)).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) { LucideIcon(icon, 20.dp, c.text); BasicText(v, style = wsText(18f, 28f, 500, c.text)) }; BasicText(label, style = wsText(14f, 20f, 400, muted))
                            }
                        }
                    }
                }
                if (daily.isNotEmpty()) item {
                    var total = 0.0
                    val pts = daily.map { total += it.num("views"); total }
                    val max = pts.max().coerceAtLeast(1.0)
                    val days = daily.map { dayLabel(it.text("day")) }
                    val fg = c.text
                    Box(Modifier.fillMaxWidth().height(250.dp)) {
                        Canvas(Modifier.fillMaxSize().padding(start = 48.dp, top = 16.dp, end = 16.dp, bottom = 40.dp)) {
                            val w = size.width; val h = size.height
                            fun xAt(i: Int) = if (pts.size == 1) w / 2 else w * i / (pts.size - 1)
                            drawLine(fg.copy(alpha = 0.1f), Offset(0f, h), Offset(w, h), 1.dp.toPx())
                            drawLine(fg.copy(alpha = 0.2f), Offset(-5.dp.toPx(), h), Offset(0f, h), 1.dp.toPx())
                            drawLine(fg.copy(alpha = 0.2f), Offset(-5.dp.toPx(), 0f), Offset(0f, 0f), 1.dp.toPx())
                            if (pts.size > 1) {
                                val path = Path(); val fill = Path()
                                pts.forEachIndexed { i, v -> val y = (h * (1 - v / max)).toFloat(); if (i == 0) { path.moveTo(0f, y); fill.moveTo(0f, h); fill.lineTo(0f, y) } else { path.lineTo(xAt(i), y); fill.lineTo(xAt(i), y) } }
                                fill.lineTo(w, h); fill.close()
                                drawPath(fill, Color(0xFF3B82F6).copy(alpha = 0.2f)); drawPath(path, Color(0xFF3B82F6), style = Stroke(2.dp.toPx()))
                            }
                            days.forEachIndexed { i, _ -> drawLine(fg.copy(alpha = 0.2f), Offset(xAt(i), h), Offset(xAt(i), h + 5.dp.toPx()), 1.dp.toPx()) }
                        }
                        Column(Modifier.fillMaxHeight().padding(top = 8.dp, bottom = 32.dp).width(44.dp), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) {
                            BasicText(axis(max), style = wsText(11f, 16f, 400, fg.copy(alpha = 0.7f))); BasicText("0", style = wsText(11f, 16f, 400, fg.copy(alpha = 0.7f)))
                        }
                        Box(Modifier.fillMaxSize().padding(start = 48.dp, end = 16.dp)) {
                            days.forEachIndexed { i, d ->
                                val frac = if (days.size == 1) 0.5f else i.toFloat() / (days.size - 1)
                                Box(Modifier.align(Alignment.BottomStart).padding(bottom = 4.dp).offset(x = (frac * 0.0f).dp)) {}
                                BasicText(d, modifier = Modifier.align(Alignment.BottomStart).padding(bottom = 6.dp).rotate(-45f).offset(x = (-8).dp), style = wsText(11f, 16f, 400, fg.copy(alpha = 0.7f)))
                            }
                        }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))) {
                        Box(Modifier.weight((1 - mobile).toFloat().coerceAtLeast(0.001f)).background(if (c.dark) Color(0xFF27272A) else Color(0xFFF4F4F5)).padding(8.dp, 4.dp)) { Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) { LucideIcon(Lucide.Laptop, 16.dp, c.text); BasicText("Desktop", style = wsText(12f, 16f, 400, c.text)) } }
                        if (mobile > 0) Box(Modifier.weight(mobile.toFloat()).background(Color(0xFF3B82F6).copy(alpha = if (c.dark) 0.3f else 0.2f)).padding(8.dp, 4.dp), contentAlignment = Alignment.CenterEnd) { Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) { LucideIcon(Lucide.Smartphone, 16.dp, c.text); if (mobile > .15) BasicText("Phone", style = wsText(12f, 16f, 400, c.text)) } }
                    }
                }
                item { Bars("", d.list("top_countries").map { (it.text("country") + " " + (countryFlag(it.text("country")) ?: "")).trimEnd() to it.num("views") }, muted) }
                item { Bars("Referreral Sources", d.list("top_referrers").map { it.text("referrer") to it.num("views") }, muted) }
                item {
                    Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(border))
                        BasicText("Total Credits Earned", style = wsText(16f, 24f, 500, c.text))
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).border(1.dp, border, RoundedCornerShape(8.dp)).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            BasicText("${earned.toLong()}${"♦".plainGlyphs()}", style = wsText(18f, 28f, 500, c.text)); BasicText("Engagement", style = wsText(14f, 20f, 400, muted))
                        }
                    }
                }
                if (d.num("total_tip_amount") > 0) item {
                    Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        BasicText("Tip Statistics", style = wsText(16f, 24f, 500, c.text))
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).border(1.dp, border, RoundedCornerShape(8.dp)).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            BasicText("${d.num("total_tip_amount").toLong()}${"♦".plainGlyphs()}", style = wsText(18f, 28f, 500, c.text)); BasicText("Total Tips Received", style = wsText(14f, 20f, 400, muted))
                        }
                        Bars("Top Tippers", d.list("top_tippers").map { "${it.text("username").ifBlank { "Anonymous" }} ♦${it.num("total_tips").toLong()}".plainGlyphs() to it.num("total_tips") }, muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun Bars(title: String, rows: List<Pair<String, Double>>, muted: Color) {
    if (rows.isEmpty()) return
    val c = WsTheme.colors
    val max = rows.maxOf { it.second }.coerceAtLeast(1.0)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (title.isNotEmpty()) BasicText(title, style = wsText(16f, 24f, 500, c.text))
        rows.forEach { (label, v) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(label.replace(Regex("^(https?://)?(www\\.)?"), "").trimEnd('/'), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), style = wsText(12f, 16f, 400, if (c.dark) Color(0xFFD1D5DB) else Color(0xFF374151)).copy(textAlign = TextAlign.End))
                Box(Modifier.weight(1f).height(16.dp)) { Box(Modifier.fillMaxWidth((v / max).toFloat()).fillMaxHeight().background(Color(0xFF3B82F6))) }
            }
        }
    }
}
