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
    }

    fun changeInset(on: Boolean) { inset = on; store?.put("dev.inset", on.toString()) }
    fun changeBuilderCostDebug(on: Boolean) { builderCostDebug = on; store?.put("dev.builderCostDebug", on.toString()) }
    fun changeAnomalies(on: Boolean) { anomalies = on; store?.put("dev.anomalies", on.toString()) }
    fun changeLayout(v: String) { if (v in LAYOUTS) { layout = v; store?.put("dev.layout", v) } }
    fun changeDocking(on: Boolean) { docking = on; store?.put("dev.docking", on.toString()) }
    fun changeFeedStyle(v: String) { if (v in FEED_STYLES) { feedStyle = v; store?.put("dev.feedStyle", v) } }
    fun changeCefDevTools(on: Boolean) { cefDevTools = on; store?.put("dev.cefDevTools", on.toString()) }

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
