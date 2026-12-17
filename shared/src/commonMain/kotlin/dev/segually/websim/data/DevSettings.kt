package dev.segually.websim.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import dev.segually.websim.platform.Preferences

/**
 * The developer settings (Settings → Developer). Held in memory and, where the platform keeps preferences, across restarts.
 * Every value starts at the app's normal behaviour.
 */
object DevSettings {
    private var store: Preferences? = null

    /** The site's `show_inset`: the running project's frame gets the large rounded corners the swipe feed uses. */
    var inset by mutableStateOf(false); private set
    /** The site's `builder_cost_debug`: each build turn shows provider USD, tokens, cache and requests instead of the credit summary. */
    var builderCostDebug by mutableStateOf(false); private set
    /** Reports anything unusual (slow or failing requests, a stalled UI, a project that never loads) to the console and to the Developer page. */
    var anomalies by mutableStateOf(false); private set
    /** "auto" follows the window (landscape = desktop layout), "phone" and "desktop" force one of the two designs. */
    var layout by mutableStateOf("auto"); private set
    /** Desktop layout: panels and the rail can be dragged to any side (on), or stay fixed on the right (off). */
    var docking by mutableStateOf(true); private set
    /** "grid" or "swipe" (the site's TikTok-style feed: one project per screen, swipe up for the next). */
    var feedStyle by mutableStateOf("grid"); private set
    /** Desktop: right-click a running project → Inspect (Chromium's DevTools). */
    var cefDevTools by mutableStateOf(false); private set
    /** Linux/Windows desktop: build with an ACP agent running on this machine instead of websim's agent. */
    var localAgent by mutableStateOf(false); private set
    /** The command that starts the ACP agent (any agent that speaks ACP over stdio; opencode by default). */
    var localAgentCommand by mutableStateOf("opencode acp"); private set
    /** Environment for the agent, one `NAME=value` per line: where your own provider keys go (e.g. `ANTHROPIC_API_KEY=...`). Kept in this app's preferences file. */
    var localAgentEnv by mutableStateOf(""); private set
    /** Any platform: build with the agent of a server you run (`websim --serve`), directly or through a tunnel. */
    var remoteAgent by mutableStateOf(false); private set
    var remoteAgentUrl by mutableStateOf(""); private set
    /** The server's token: whoever has it can run the agent on that machine. Kept in this app's preferences file, unencrypted. */
    var remoteAgentToken by mutableStateOf(""); private set
    /** Local agent tool calls: "ask" prompts for every one, "auto" lets the harness allow the ones that look safe and asks about the rest. */
    var localPermissionMode by mutableStateOf("ask"); private set
    /** Local agent: never ask, allow every tool call (the agent can run anything on this computer). */
    var localSkipPermissions by mutableStateOf(false); private set

    /** Reads the saved values; called once the platform is known. */
    fun attach(prefs: Preferences?) {
        if (store === prefs) return
        store = prefs ?: return
        prefs.get("dev.inset")?.let { inset = it == "true" }
        prefs.get("dev.builderCostDebug")?.let { builderCostDebug = it == "true" }
        prefs.get("dev.anomalies")?.let { anomalies = it == "true" }
        prefs.get("dev.layout")?.takeIf { it in LAYOUTS }?.let { layout = it }
        prefs.get("dev.docking")?.let { docking = it == "true" }
        prefs.get("dev.feedStyle")?.takeIf { it in FEED_STYLES }?.let { feedStyle = it }
        prefs.get("dev.cefDevTools")?.let { cefDevTools = it == "true" }
        prefs.get("dev.localAgent")?.let { localAgent = it == "true" }
        prefs.get("dev.localAgentCommand")?.takeIf { it.isNotBlank() }?.let { localAgentCommand = it }
        prefs.get("dev.localAgentEnv")?.let { localAgentEnv = it }
        prefs.get("dev.remoteAgent")?.let { remoteAgent = it == "true" }
        prefs.get("dev.remoteAgentUrl")?.let { remoteAgentUrl = it }
        prefs.get("dev.remoteAgentToken")?.let { remoteAgentToken = it }
        prefs.get("dev.localPermissionMode")?.takeIf { it == "ask" || it == "auto" }?.let { localPermissionMode = it }
        prefs.get("dev.localSkipPermissions")?.let { localSkipPermissions = it == "true" }
    }

    fun changeInset(on: Boolean) { inset = on; store?.put("dev.inset", on.toString()) }
    fun changeBuilderCostDebug(on: Boolean) { builderCostDebug = on; store?.put("dev.builderCostDebug", on.toString()) }
    fun changeAnomalies(on: Boolean) { anomalies = on; store?.put("dev.anomalies", on.toString()) }
    fun changeLayout(v: String) { if (v in LAYOUTS) { layout = v; store?.put("dev.layout", v) } }
    fun changeDocking(on: Boolean) { docking = on; store?.put("dev.docking", on.toString()) }
    fun changeFeedStyle(v: String) { if (v in FEED_STYLES) { feedStyle = v; store?.put("dev.feedStyle", v) } }
    fun changeCefDevTools(on: Boolean) { cefDevTools = on; store?.put("dev.cefDevTools", on.toString()) }
    fun changeLocalAgent(on: Boolean) { localAgent = on; store?.put("dev.localAgent", on.toString()) }
    fun changeLocalAgentCommand(v: String) { localAgentCommand = v; store?.put("dev.localAgentCommand", v) }
    fun changeLocalAgentEnv(v: String) { localAgentEnv = v; store?.put("dev.localAgentEnv", v) }
    fun changeRemoteAgent(on: Boolean) { remoteAgent = on; store?.put("dev.remoteAgent", on.toString()) }
    fun changeRemoteAgentUrl(v: String) { remoteAgentUrl = v; store?.put("dev.remoteAgentUrl", v) }
    fun changeRemoteAgentToken(v: String) { remoteAgentToken = v; store?.put("dev.remoteAgentToken", v) }
    fun changeLocalPermissionMode(v: String) { if (v == "ask" || v == "auto") { localPermissionMode = v; store?.put("dev.localPermissionMode", v) } }
    fun changeLocalSkipPermissions(on: Boolean) { localSkipPermissions = on; store?.put("dev.localSkipPermissions", on.toString()) }

    val LAYOUTS = listOf("auto", "phone", "desktop")
    val FEED_STYLES = listOf("grid", "swipe")
}

/**
 * Things that look wrong, found while the app runs: with the "Anomalies" developer setting on they are printed to the console
 * (`[websim anomaly] …`) and kept in [log] for the Developer page. Expected outcomes (a 404 for "no profile project", an
 * offline request that the screen already handles) are not anomalies; only what a healthy app and API wouldn't produce is.
 */
object Anomalies {
    class Entry(val at: Long, val source: String, val message: String, val count: Int = 1)

    /** Newest first. */
    val log = mutableStateListOf<Entry>()

    private const val MAX = 200

    fun report(source: String, message: String) {
        if (!DevSettings.anomalies) return
        println("[websim anomaly] $source: $message")
        val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
        // The same thing repeating within a minute is one entry with a count, not a flood.
        val i = log.indexOfFirst { it.source == source && it.message == message && now - it.at < 60_000 }
        if (i >= 0) { val old = log.removeAt(i); log.add(0, Entry(now, source, message, old.count + 1)) }
        else { log.add(0, Entry(now, source, message)); while (log.size > MAX) log.removeAt(log.lastIndex) }
    }

    fun clear() { log.clear() }
}
