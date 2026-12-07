package dev.segually.websim.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.Database
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.X
import dev.segually.websim.data.AppServices
import dev.segually.websim.data.BACKEND_PAGE
import dev.segually.websim.data.WebsimApi
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.components.tapNoRipple
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

private const val ROWID = "__rowid__"

private fun cellText(v: JsonElement?): String = when (v) { null, JsonNull -> "NULL"; is JsonPrimitive -> v.content; else -> v.toString() }

/** What the site's cell editor commits: empty → NULL, a plain number → number, else the string. */
private fun parseCell(t: String): JsonElement = when {
    t.isEmpty() -> JsonNull
    Regex("^-?(\\d+|\\d*\\.\\d+)$").matches(t.trim()) -> JsonPrimitive(t.trim().toDouble().let { if (it % 1.0 == 0.0 && !t.contains('.')) it.toLong() as Number else it })
    else -> JsonPrimitive(t)
}

/** The project Database tab (`ViewBackendDatabase`): table chips with row counts, Schema, row search, 500-row pages, editable cells, row delete. */
@Composable
fun ProjectDatabasePane(projectId: String, title: String?, services: AppServices, modifier: Modifier = Modifier, onClose: () -> Unit = { services.projectTab = "history" }) {
    val c = WsTheme.colors
    val dark = c.dark
    val scope = rememberCoroutineScope()
    var tables by remember(projectId) { mutableStateOf<List<WebsimApi.BackendTable>?>(null) }
    var loadError by remember(projectId) { mutableStateOf<String?>(null) }
    var table by remember(projectId) { mutableStateOf<String?>(null) }
    var offset by remember(projectId) { mutableStateOf(0) }
    var rows by remember(projectId) { mutableStateOf<WebsimApi.BackendResult?>(null) }
    var query by remember(projectId) { mutableStateOf("") }
    var showSchema by remember(projectId) { mutableStateOf(false) }
    var problem by remember(projectId) { mutableStateOf<String?>(null) }
    var selected by remember(projectId) { mutableStateOf(setOf<Long>()) }
    var editing by remember(projectId) { mutableStateOf<Pair<Long, String>?>(null) }
    var reload by remember(projectId) { mutableStateOf(0) }

    LaunchedEffect(projectId, reload) {
        runCatching { services.api.backendTables(projectId) }.onSuccess { tables = it; loadError = null; if (table == null || it.none { t -> t.name == table }) { table = it.firstOrNull()?.name; offset = 0 } }.onFailure { loadError = it.message ?: "Couldn't load the database" }
    }
    LaunchedEffect(projectId, table, offset, reload) {
        val t = table ?: return@LaunchedEffect
        selected = emptySet()
        runCatching { services.api.backendRows(projectId, t, offset) }.onSuccess { rows = it; loadError = null }.onFailure { loadError = it.message ?: "Couldn't load the database" }
    }

    val line = if (dark) Color(0xFF262626) else Color(0xFFE5E7EB)
    val faint = if (dark) Color(0xFF9CA3AF) else Color(0xFF6B7280)
    val blue = if (dark) Color(0xFF93C5FD) else Color(0xFF2563EB)
    Column(modifier.fillMaxSize().background(if (dark) Color(0xFF171717) else Color.White)) {
        Row(Modifier.fillMaxWidth().border(0.5.dp, line).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF3B82F6).copy(alpha = 0.1f)), contentAlignment = Alignment.Center) { LucideIcon(Lucide.Database, 15.dp, Color(0xFF3B82F6)) }
            Column(Modifier.weight(1f)) {
                BasicText("Database", style = wsText(14f, 20f, 600, c.text))
                BasicText((title ?: "Project database") + (tables?.let { " · ${it.size} table${if (it.size == 1) "" else "s"}" } ?: ""), maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(11f, 14f, 400, faint))
            }
            Box(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).tapNoRipple(onClose), contentAlignment = Alignment.Center) { LucideIcon(Lucide.X, 16.dp, faint) }
        }
        val list = tables
        if (list != null && list.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().border(0.5.dp, line).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    list.forEach { t ->
                        val on = t.name == table
                        Row(Modifier.clip(CircleShape).background(if (on) Color(0xFF3B82F6).copy(alpha = 0.1f) else Color.Transparent).then(if (on) Modifier.border(1.dp, Color(0xFF3B82F6).copy(alpha = 0.4f), CircleShape) else Modifier).tapNoRipple { table = t.name; offset = 0; query = "" }.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            BasicText(t.name, style = wsText(12f, 16f, 600, if (on) blue else if (dark) Color(0xFFD4D4D4) else Color(0xFF4B5563), family = FontFamily.Monospace))
                            Box(Modifier.clip(CircleShape).background(if (on) Color(0xFF3B82F6).copy(alpha = 0.15f) else if (dark) Color(0xFF262626) else Color(0xFFF3F4F6)).padding(horizontal = 4.dp)) { BasicText("${t.rowCount}", style = wsText(10f, 14f, 700, if (on) blue else faint)) }
                        }
                    }
                }
                Box(Modifier.clip(CircleShape).background(if (showSchema) Color(0xFF3B82F6).copy(alpha = 0.1f) else Color.Transparent).tapNoRipple { showSchema = !showSchema }.padding(horizontal = 8.dp, vertical = 4.dp)) { BasicText("Schema", style = wsText(12f, 16f, 600, if (showSchema) blue else faint)) }
                Box(Modifier.weight(1f).widthIn(min = 120.dp).height(32.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, line, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) BasicText("Search rows…", style = wsText(13f, 18f, 400, faint))
                    BasicTextField(query, { query = it }, singleLine = true, textStyle = wsText(13f, 18f, 400, c.text), cursorBrush = SolidColor(c.text), modifier = Modifier.fillMaxWidth())
                }
            }
            val schema = list.firstOrNull { it.name == table }?.schema
            if (showSchema && schema != null) BasicText(schema, modifier = Modifier.fillMaxWidth().background(if (dark) Color(0xFF262626).copy(alpha = 0.6f) else Color(0xFFF9FAFB)).padding(horizontal = 12.dp, vertical = 8.dp), style = wsText(11f, 15f, 400, if (dark) Color(0xFFD4D4D4) else Color(0xFF4B5563), family = FontFamily.Monospace))
        }
        problem?.let { m ->
            Row(Modifier.fillMaxWidth().background(Color(0xFFEF4444).copy(alpha = 0.1f)).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(m, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = wsText(11f, 16f, 400, Color(0xFFDC2626), family = FontFamily.Monospace))
                Box(Modifier.size(20.dp).tapNoRipple { problem = null }, contentAlignment = Alignment.Center) { LucideIcon(Lucide.X, 12.dp, Color(0xFFDC2626)) }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val err = loadError
            val r = rows
            when {
                err != null -> Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    BasicText("Couldn’t load the database", style = wsText(14f, 20f, 600, c.text))
                    BasicText(err, modifier = Modifier.padding(top = 4.dp), style = wsText(12f, 16f, 400, faint))
                }
                list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { BasicText("Loading database…", style = wsText(14f, 20f, 400, faint)) }
                list.isEmpty() -> Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    BasicText("No tables yet", style = wsText(14f, 20f, 600, c.text))
                    BasicText("When this project’s server.js creates tables, they’ll show up here.", modifier = Modifier.padding(top = 4.dp), style = wsText(12f, 16f, 400, faint))
                }
                r == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { BasicText("Loading database…", style = wsText(14f, 20f, 400, faint)) }
                else -> {
                    val cols = (if (r.columns.isNotEmpty()) r.columns else r.rows.firstOrNull()?.keys?.toList() ?: emptyList()).filter { it != ROWID }
                    val shown = if (query.isBlank()) r.rows else r.rows.filter { row -> cols.any { cellText(row[it]).lowercase().contains(query.lowercase()) } }
                    if (shown.isEmpty()) Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        BasicText(if (query.isNotBlank()) "Nothing matches" else "No rows", style = wsText(14f, 20f, 500, if (dark) Color(0xFFD4D4D4) else Color(0xFF374151)))
                        if (query.isNotBlank()) BasicText("Clear search", modifier = Modifier.padding(top = 4.dp).tapNoRipple { query = "" }, style = wsText(12f, 16f, 600, Color(0xFF3B82F6)))
                    } else androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                      val avail = maxWidth.value - (if (r.editable) 32f else 0f)
                      Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())) {
                        // One width per column (from its longest value), stretched to fill the dialog like the site's table, so every row lines up with the header.
                        val natural = cols.associateWith { col -> (maxOf(col.length, r.rows.maxOfOrNull { cellText(it[col]).length } ?: 0) * 7.6f + 24f).coerceIn(96f, 448f) }
                        val grow = if (natural.values.sum() in 1f..avail) avail / natural.values.sum() else 1f
                        val colW = natural.mapValues { (it.value * grow).dp }
                        Row(Modifier.background(if (dark) Color(0xFF262626) else Color(0xFFF9FAFB))) {
                            if (r.editable) Box(Modifier.width(32.dp).height(32.dp), contentAlignment = Alignment.Center) {
                                val ids = shown.mapNotNull { (it[ROWID] as? JsonPrimitive)?.content?.toDoubleOrNull()?.toLong() }
                                Check(ids.isNotEmpty() && ids.all { it in selected }) { selected = if (ids.all { it in selected }) emptySet() else ids.toSet() }
                            }
                            cols.forEach { BasicText(it.uppercase(), modifier = Modifier.width(colW.getValue(it)).padding(horizontal = 10.dp, vertical = 8.dp), maxLines = 1, style = wsText(10.5f, 14f, 600, faint)) }
                        }
                        shown.forEachIndexed { i, row ->
                            val rid = (row[ROWID] as? JsonPrimitive)?.content?.toDoubleOrNull()?.toLong()
                            val on = rid != null && rid in selected
                            Row(Modifier.background(if (on) Color(0xFF3B82F6).copy(alpha = 0.08f) else if (dark) Color(0xFF171717) else Color.White).border(0.5.dp, line), verticalAlignment = Alignment.CenterVertically) {
                                if (r.editable && rid != null) Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) { Check(on) { selected = if (on) selected - rid else selected + rid } }
                                cols.forEach { col ->
                                    val v = row[col]
                                    val isNull = v == null || v == JsonNull
                                    val isEditing = rid != null && editing == (rid to col)
                                    if (isEditing) {
                                        var draft by remember(rid, col) { mutableStateOf(if (isNull) "" else cellText(v)) }
                                        fun commit() {
                                            editing = null
                                            val unchanged = if (isNull) draft.isEmpty() else draft == cellText(v)
                                            if (!unchanged) scope.launch {
                                                runCatching { services.api.backendUpdate(projectId, table!!, rid!!, col, parseCell(draft)) }
                                                    .onSuccess { problem = null; reload++ }.onFailure { problem = it.message ?: "Update failed" }
                                            }
                                        }
                                        val focus = remember { androidx.compose.ui.focus.FocusRequester() }
                                        var seen by remember { mutableStateOf(false) }
                                        LaunchedEffect(Unit) { focus.requestFocus() }
                                        BasicTextField(draft, { draft = it }, singleLine = true, textStyle = wsText(12f, 18f, 400, c.text, family = FontFamily.Monospace), cursorBrush = SolidColor(c.text),
                                            modifier = Modifier.width(colW.getValue(col)).padding(horizontal = 6.dp, vertical = 3.dp).border(1.dp, Color(0xFF60A5FA), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 2.dp)
                                                .focusRequester(focus)
                                                .onFocusChanged { if (it.isFocused) seen = true else if (seen) commit() }
                                                .onPreviewKeyEvent { e ->
                                                    if (e.type != KeyEventType.KeyDown) false
                                                    else when (e.key) { Key.Enter -> { commit(); true }; Key.Escape -> { editing = null; true }; else -> false }
                                                })
                                    } else BasicText(cellText(v), modifier = Modifier.width(colW.getValue(col)).then(if (rid != null) Modifier.tapNoRipple { editing = rid to col } else Modifier).padding(horizontal = 10.dp, vertical = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        style = wsText(13f, 18f, 400, if (isNull) (if (dark) Color(0xFF525252) else Color(0xFF9CA3AF)) else c.text).let { if (isNull) it.copy(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic) else it })
                                }
                            }
                        }
                    }
                    }
                    if (selected.isNotEmpty()) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp).clip(CircleShape).background(if (dark) Color(0xFF171717) else Color.White).border(1.dp, line, CircleShape).padding(start = 16.dp, top = 6.dp, end = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BasicText("${selected.size} selected", style = wsText(12f, 16f, 600, c.text))
                        Box(Modifier.size(20.dp).tapNoRipple { selected = emptySet() }, contentAlignment = Alignment.Center) { LucideIcon(Lucide.X, 13.dp, faint) }
                        Row(Modifier.clip(CircleShape).background(Color(0xFFEF4444)).tapNoRipple {
                            val ids = selected.toList(); val t = table ?: return@tapNoRipple
                            scope.launch { runCatching { services.api.backendDelete(projectId, t, ids) }.onSuccess { problem = null; selected = emptySet(); reload++ }.onFailure { problem = it.message ?: "Delete failed" } }
                        }.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            LucideIcon(Lucide.Trash2, 12.dp, Color.White); BasicText("Delete", style = wsText(12f, 16f, 600, Color.White))
                        }
                    }
                }
            }
        }
        val total = list?.firstOrNull { it.name == table }?.rowCount ?: 0
        if (total > BACKEND_PAGE) Row(Modifier.fillMaxWidth().border(0.5.dp, line).padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            BasicText("${offset + 1}–${minOf(offset + BACKEND_PAGE, total)} of $total", style = wsText(11f, 16f, 400, faint))
            Box(Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)).background(if (dark) Color(0xFF262626) else Color(0xFFF0F0F3)).tapNoRipple { if (offset > 0) offset = maxOf(0, offset - BACKEND_PAGE) }, contentAlignment = Alignment.Center) { LucideIcon(Lucide.ChevronLeft, 13.dp, c.text.copy(alpha = if (offset == 0) 0.4f else 1f)) }
            Box(Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)).background(if (dark) Color(0xFF262626) else Color(0xFFF0F0F3)).tapNoRipple { if (offset + BACKEND_PAGE < total) offset += BACKEND_PAGE }, contentAlignment = Alignment.Center) { LucideIcon(Lucide.ChevronRight, 13.dp, c.text.copy(alpha = if (offset + BACKEND_PAGE >= total) 0.4f else 1f)) }
        }
    }
}

@Composable
private fun Check(on: Boolean, onToggle: () -> Unit) {
    Box(Modifier.size(16.dp).clip(RoundedCornerShape(3.dp)).background(if (on) Color(0xFF3B82F6) else Color.Transparent).border(1.dp, if (on) Color(0xFF3B82F6) else Color(0xFF9CA3AF), RoundedCornerShape(3.dp)).tapNoRipple(onToggle), contentAlignment = Alignment.Center) {
        if (on) BasicText("✓", style = wsText(11f, 12f, 700, Color.White))
    }
}
