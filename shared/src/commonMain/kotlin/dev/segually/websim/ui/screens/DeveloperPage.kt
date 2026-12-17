package dev.segually.websim.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.X
import dev.segually.websim.data.Anomalies
import dev.segually.websim.data.AppServices
import dev.segually.websim.data.DevAccountInfo
import dev.segually.websim.data.DevSettings
import dev.segually.websim.data.loadDevAccount
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.components.tapNoRipple
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Settings → Developer settings: the switches for the site's own debug flags and the app's diagnostics. */
@Composable
internal fun DeveloperPage(services: AppServices, topInset: Dp, bottomInset: Dp, onClose: () -> Unit) {
    val c = WsTheme.colors
    val grey = if (c.dark) Color(0xFF9CA3AF) else Color(0xFF6B7280)
    val line = if (c.dark) Color(0xFF27272A) else Color(0xFFE4E4E7)
    val shape = RoundedCornerShape(8.dp)
    var account by remember { mutableStateOf<DevAccountInfo?>(null) }
    var accountFailed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        runCatching { loadDevAccount(services.api, services.isAdmin) }.onSuccess { account = it }.onFailure { accountFailed = true }
    }
    val tools = services.api.platform.devTools

    @Composable fun Section(title: String) = BasicText(title, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp), style = wsText(16f, 24f, 600, c.titleStrong))
    @Composable fun Switch(on: Boolean, onChange: (Boolean) -> Unit) {
        Box(Modifier.size(width = 40.dp, height = 24.dp).clip(CircleShape).background(if (on) (if (c.dark) Color(0xFF2563EB) else Color(0xFF3B82F6)) else if (c.dark) Color(0xFF404040) else Color(0xFFD4D4D8)).tapNoRipple { onChange(!on) }.padding(2.dp)) {
            Box(Modifier.align(if (on) Alignment.CenterEnd else Alignment.CenterStart).size(20.dp).clip(CircleShape).background(Color.White))
        }
    }
    @Composable fun Toggle(label: String, note: String, on: Boolean, onChange: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                BasicText(label, style = wsText(14f, 20f, 500, c.text))
                BasicText(note, style = wsText(12f, 16f, 400, grey))
            }
            Switch(on, onChange)
        }
    }
    @Composable fun Choice(label: String, note: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            BasicText(label, style = wsText(14f, 20f, 500, c.text))
            BasicText(note, style = wsText(12f, 16f, 400, grey))
            Row(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(6.dp)).border(1.dp, line, RoundedCornerShape(6.dp))) {
                options.forEachIndexed { i, (key, text) ->
                    val on = key == selected
                    Box(Modifier.weight(1f).height(32.dp).background(if (on) (if (c.dark) Color(0xFF27272A) else Color(0xFFF4F4F5)) else Color.Transparent).tapNoRipple { onSelect(key) }, contentAlignment = Alignment.Center) {
                        BasicText(text, style = wsText(14f, 20f, if (on) 600 else 400, if (on) c.titleStrong else grey))
                    }
                    if (i < options.lastIndex) Box(Modifier.size(width = 1.dp, height = 32.dp).background(line))
                }
            }
        }
    }
    @Composable fun Field(label: String, note: String, value: String, minHeight: Dp = 36.dp, onChange: (String) -> Unit) {
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            BasicText(label, style = wsText(14f, 20f, 500, c.text))
            BasicText(note, style = wsText(12f, 16f, 400, grey))
            Box(Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(min = minHeight).clip(RoundedCornerShape(6.dp)).border(1.dp, line, RoundedCornerShape(6.dp)).padding(horizontal = 10.dp, vertical = 8.dp)) {
                androidx.compose.foundation.text.BasicTextField(value, onChange, textStyle = wsText(13f, 18f, 400, c.text).copy(fontFamily = FontFamily.Monospace), cursorBrush = androidx.compose.ui.graphics.SolidColor(c.text), modifier = Modifier.fillMaxWidth())
            }
        }
    }
    @Composable fun Fact(label: String, value: String, warn: Boolean = false) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BasicText(label, modifier = Modifier.weight(1f), style = wsText(14f, 20f, 400, grey))
            BasicText(value, modifier = Modifier.weight(1.2f), style = wsText(14f, 20f, 500, if (warn) Color(0xFFEF4444) else c.text).copy(textAlign = androidx.compose.ui.text.style.TextAlign.End))
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).tapNoRipple(onClose).padding(top = topInset, bottom = bottomInset), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 448.dp).fillMaxWidth().padding(16.dp).clip(shape).background(if (c.dark) Color(0xFF09090B) else Color.White).border(1.dp, line, shape).tapNoRipple { }.verticalScroll(rememberScrollState()).padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText("Developer settings", modifier = Modifier.weight(1f), style = wsText(18f, 28f, 600, c.titleStrong))
                Box(Modifier.size(24.dp).tapNoRipple(onClose), contentAlignment = Alignment.Center) { LucideIcon(Lucide.X, 16.dp, grey) }
            }

            Section("Account")
            val a = account
            if (a == null) BasicText(if (accountFailed) "Couldn't read the account." else "Loading…", style = wsText(14f, 20f, 400, grey))
            else {
                Fact("Websim Worlds access", when (a.worldsAccess) { true -> "Yes"; false -> "No"; null -> "Unknown" })
                Fact("Moderator", a.moderator)
                Fact("Gifted plan", when {
                    a.gifted != null -> "Yes: ${a.gifted.productCode ?: "gift subscription"}"
                    a.test != null -> "No (test subscription: ${a.test.productCode ?: "test"})"
                    else -> "No"
                })
                if (a.anomalies.isEmpty()) Fact("Account anomalies", "None found")
                else {
                    Fact("Account anomalies", "${a.anomalies.size} found", warn = true)
                    a.anomalies.forEach { BasicText("• $it", modifier = Modifier.padding(top = 2.dp), style = wsText(12f, 16f, 400, Color(0xFFEF4444))) }
                }
            }

            Section("Display")
            Toggle("Inset", "Rounded corners on the running project's frame (the site's show_inset).", DevSettings.inset) { DevSettings.changeInset(it) }
            Choice("Force layout", "Auto follows the window shape; Phone and Desktop pin one of the two designs.", listOf("auto" to "Auto", "phone" to "Phone", "desktop" to "Desktop"), DevSettings.layout) { DevSettings.changeLayout(it) }
            Toggle("Panel docking", "Desktop layout: drag the rail and panels to any side. Off keeps them fixed on the right.", DevSettings.docking) { DevSettings.changeDocking(it); DesktopDock.reflow() }
            Choice("Feed style", "Grid is the usual feed; Swipe shows one project per screen (the site's TikTok-style feed).", listOf("grid" to "Grid", "swipe" to "Swipe"), DevSettings.feedStyle) { DevSettings.changeFeedStyle(it) }

            Section("Builder")
            Toggle("Builder cost debug", "Each turn shows the provider's USD cost, tokens, cache and requests instead of credits.", DevSettings.builderCostDebug) { DevSettings.changeBuilderCostDebug(it) }

            Section("Remote agent server")
            Toggle("Build with an agent on a server", "Editing an existing project uses the agent of a server you run (websim --serve from the desktop app) instead of websim's. The server never gets your websim session: its calls go through this app. Takes priority over a local agent.", DevSettings.remoteAgent) { DevSettings.changeRemoteAgent(it) }
            if (DevSettings.remoteAgent) {
                Field("Server URL", "Where it listens, or your tunnel's address (a bare host gets https, except on this machine and private networks). Phones need https.", DevSettings.remoteAgentUrl) { DevSettings.changeRemoteAgentUrl(it) }
                Field("Token", "Printed when the server starts. Whoever has it can run the agent on that machine. Stored in this app's preferences file, unencrypted.", DevSettings.remoteAgentToken) { DevSettings.changeRemoteAgentToken(it) }
            }

            if (services.api.platform.localAgent != null) {
                Section("Local agent")
                Toggle("Build with an agent on this computer", "Editing an existing project uses an ACP agent here (opencode by default) in a folder on this machine. Each turn is saved to websim as a revision. New projects and remixes still use websim's agent.", DevSettings.localAgent) { DevSettings.changeLocalAgent(it) }
                if (DevSettings.localAgent) {
                    Toggle("Dangerously skip permissions", "The agent's tool calls are never asked about: it can run any command and edit any file your user can. Off by default; otherwise each call asks first (or uses auto mode, set in the chat).", DevSettings.localSkipPermissions) { DevSettings.changeLocalSkipPermissions(it) }
                    Field("Agent command", "Any agent that speaks ACP over stdio. It must be installed and on your PATH (for opencode: npm i -g opencode-ai).", DevSettings.localAgentCommand) { DevSettings.changeLocalAgentCommand(it) }
                    Field("Environment", "One NAME=value per line: your own provider keys, e.g. ANTHROPIC_API_KEY=… The agent also reads its own login (opencode auth login). Stored in this app's preferences file, unencrypted.", DevSettings.localAgentEnv, minHeight = 64.dp) { DevSettings.changeLocalAgentEnv(it) }
                }
            }

            if (tools != null) {
                Section("Browser")
                Toggle("CEF dev tools", "Right-click a running project and choose Inspect to open Chromium's DevTools.", DevSettings.cefDevTools) { DevSettings.changeCefDevTools(it) }
            }

            Section("Diagnostics")
            Toggle("Anomalies", "Report slow or failing requests, a stalled UI and projects that load slowly, to the console and below.", DevSettings.anomalies) { DevSettings.changeAnomalies(it) }
            if (DevSettings.anomalies) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(if (Anomalies.log.isEmpty()) "Nothing unusual so far." else "${Anomalies.log.size} recorded", modifier = Modifier.weight(1f), style = wsText(12f, 16f, 400, grey))
                    if (Anomalies.log.isNotEmpty()) BasicText("Clear", modifier = Modifier.clip(RoundedCornerShape(4.dp)).tapNoRipple { Anomalies.clear() }.padding(horizontal = 8.dp, vertical = 4.dp), style = wsText(12f, 16f, 500, c.text))
                }
                Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Anomalies.log.take(60).forEach { e ->
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(if (c.dark) Color(0x8027272A) else Color(0x80F4F4F5)).padding(horizontal = 10.dp, vertical = 6.dp)) {
                            BasicText("${clock(e.at)} · ${e.source}" + if (e.count > 1) " · ×${e.count}" else "", style = wsText(11f, 16f, 500, grey))
                            BasicText(e.message, style = wsText(12f, 16f, 400, c.text).copy(fontFamily = FontFamily.Monospace))
                        }
                    }
                }
            }
        }
    }
}

private fun clock(epochMs: Long): String {
    val t = kotlinx.datetime.Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(TimeZone.currentSystemDefault())
    return "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}:${t.second.toString().padStart(2, '0')}"
}
