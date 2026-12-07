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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.contentOrNull

private sealed interface Stats { data object Loading : Stats; class Error(val message: String) : Stats; class Ok(val data: JsonObject) : Stats }

private fun JsonObject.num(k: String): Double = (this[k] as? JsonPrimitive)?.doubleOrNull ?: 0.0
private fun JsonObject.text(k: String): String = (this[k] as? JsonPrimitive)?.contentOrNull ?: ""
private fun JsonObject.list(k: String): List<JsonObject> = (this[k] as? JsonArray)?.mapNotNull { (it as? JsonObject) ?: ((it as? JsonArray)?.firstOrNull() as? JsonObject) } ?: emptyList()
private fun playtime(s: Double): String { val t = s.toLong(); return if (t >= 3600) "${t / 3600}h ${t % 3600 / 60}m" else if (t >= 60) "${t / 60}m ${t % 60}s" else "${t}s" }

/** The Analytics tab (`StatsPanel`): totals, cumulative views, device split, countries, referrers, engagement credits, tips. */
@Composable
internal fun ProjectStatsPane(projectId: String, services: AppServices) {
    val c = WsTheme.colors
    val state by produceState<Stats>(Stats.Loading, projectId) { value = runCatching { Stats.Ok(services.api.projectAnalytics(projectId)) }.getOrElse { Stats.Error(it.message ?: "Forbidden") } }
    val muted = if (c.dark) Color(0xFFA3A3A3) else Color(0xFF6B7280)
    when (val s = state) {
        Stats.Loading -> BasicText("...", modifier = Modifier.padding(40.dp), style = wsText(14f, 20f, 400, muted))
        is Stats.Error -> BasicText(s.message, modifier = Modifier.padding(40.dp), style = wsText(14f, 20f, 400, muted))
        is Stats.Ok -> {
            val d = s.data
            val views = services.projectCache[projectId]?.project?.stats?.views ?: 0
            val play = d.list("playtime_stats").firstOrNull()
            val daily = d.list("daily_stats")
            val earned = daily.sumOf { it.num("engagement_rewards_earned") } + daily.sumOf { it.num("offplatform_engagement_rewards_earned") }
            val mobile = d.num("mobile_ratio")
            val border = if (c.dark) Color(0xFF27272A) else Color(0xFFE4E4E7)
            LazyColumn(Modifier.fillMaxWidth().fillMaxHeight(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        listOf("Total Views" to "$views", "Total Time" to playtime(play?.num("total_active_dur") ?: 0.0), "Avg Time" to playtime(play?.num("avg_active_dur") ?: 0.0)).forEach { (label, v) ->
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).border(1.dp, border, RoundedCornerShape(8.dp)).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                BasicText(v, style = wsText(18f, 28f, 500, c.text)); BasicText(label, style = wsText(14f, 20f, 400, muted))
                            }
                        }
                    }
                }
                if (daily.isNotEmpty()) item {
                    var total = 0.0
                    val pts = daily.map { total += it.num("views"); total }
                    val max = pts.max().coerceAtLeast(1.0)
                    Canvas(Modifier.fillMaxWidth().height(160.dp)) {
                        val path = Path(); val fill = Path()
                        pts.forEachIndexed { i, v ->
                            val x = if (pts.size == 1) 0f else size.width * i / (pts.size - 1); val y = (size.height * (1 - v / max)).toFloat()
                            if (i == 0) { path.moveTo(x, y); fill.moveTo(x, size.height); fill.lineTo(x, y) } else { path.lineTo(x, y); fill.lineTo(x, y) }
                        }
                        fill.lineTo(size.width, size.height); fill.close()
                        drawPath(fill, Color(0xFF3B82F6).copy(alpha = 0.2f)); drawPath(path, Color(0xFF3B82F6), style = Stroke(2.dp.toPx()))
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))) {
                        Box(Modifier.weight((1 - mobile).toFloat().coerceAtLeast(0.001f)).background(if (c.dark) Color(0xFF27272A) else Color(0xFFF4F4F5)).padding(8.dp, 4.dp)) { BasicText("Desktop", style = wsText(12f, 16f, 400, c.text)) }
                        if (mobile > 0) Box(Modifier.weight(mobile.toFloat()).background(Color(0xFF3B82F6).copy(alpha = if (c.dark) 0.3f else 0.2f)).padding(8.dp, 4.dp), contentAlignment = Alignment.CenterEnd) { if (mobile > .15) BasicText("Phone", style = wsText(12f, 16f, 400, c.text)) }
                    }
                }
                item { Bars("", d.list("top_countries").map { it.text("country") to it.num("views") }, muted) }
                item { Bars("Referreral Sources", d.list("top_referrers").map { it.text("referrer") to it.num("views") }, muted) }
                item {
                    Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
