package dev.segually.websim.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.awt.SwingPanel
import dev.segually.websim.platform.ProjectRunSpec
import dev.segually.websim.platform.ProjectRuntime
import dev.segually.websim.platform.ProjectRuntimeControl
import dev.segually.websim.platform.ProjectRuntimeHost
import org.cef.CefClient
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.callback.CefCallback
import org.cef.handler.CefLifeSpanHandlerAdapter
import org.cef.handler.CefRequestHandlerAdapter
import org.cef.handler.CefResourceHandler
import org.cef.handler.CefResourceRequestHandler
import org.cef.handler.CefResourceRequestHandlerAdapter
import org.cef.misc.BoolRef
import org.cef.misc.IntRef
import org.cef.misc.StringRef
import org.cef.network.CefRequest
import org.cef.network.CefResponse
import java.awt.BorderLayout
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.SwingConstants
import javax.swing.SwingUtilities

/** Serves a fixed body for one URL of the embedded browser (the host page, and the empty answer to the app's native calls). */
private class FixedResource(private val status: Int, private val mime: String, private val bytes: ByteArray) : CefResourceHandler {
    private var offset = 0
    override fun processRequest(request: CefRequest, callback: CefCallback): Boolean { callback.Continue(); return true }
    override fun getResponseHeaders(response: CefResponse, length: IntRef, redirectUrl: StringRef) {
        response.status = status
        response.mimeType = mime
        response.setHeaderByName("Cache-Control", "no-store", true)
        length.set(bytes.size)
    }
    override fun readResponse(out: ByteArray, toRead: Int, read: IntRef, callback: CefCallback): Boolean {
        if (offset >= bytes.size) { read.set(0); return false }
        val n = minOf(toRead, bytes.size - offset)
        System.arraycopy(bytes, offset, out, 0, n)
        offset += n; read.set(n)
        return true
    }
    override fun cancel() {}
}

/** Chromium's DevTools for the project browsers (the "CEF dev tools" developer setting). */
object DesktopDevTools : dev.segually.websim.platform.ProjectDevTools {
    internal val live = java.util.concurrent.CopyOnWriteArrayList<CefBrowser>()
    private const val CMD_INSPECT = 26500 // MENU_ID_USER_FIRST

    override fun open(): Boolean { val b = live.lastOrNull() ?: return false; open(b); return true }

    /** Chromium opens its own DevTools window for the browser. */
    fun open(browser: CefBrowser) = SwingUtilities.invokeLater { browser.openDevTools() }

    /** Adds "Inspect" to the project's right-click menu while the setting is on. */
    fun menuHandler() = object : org.cef.handler.CefContextMenuHandlerAdapter() {
        override fun onBeforeContextMenu(b: CefBrowser?, f: CefFrame?, params: org.cef.callback.CefContextMenuParams?, model: org.cef.callback.CefMenuModel?) {
            if (dev.segually.websim.data.DevSettings.cefDevTools) { model?.addSeparator(); model?.addItem(CMD_INSPECT, "Inspect") }
        }
        override fun onContextMenuCommand(b: CefBrowser?, f: CefFrame?, params: org.cef.callback.CefContextMenuParams?, commandId: Int, eventFlags: Int): Boolean {
            if (commandId != CMD_INSPECT || b == null) return false
            open(b); return true
        }
    }

    internal fun closeFor(browser: CefBrowser) = SwingUtilities.invokeLater { runCatching { browser.closeDevTools() } }
}

/** Projects in Chromium (JCEF): the app's host page (see [ProjectRuntimeHost]) in a Swing component inside Compose. */
object DesktopProjectRuntime : ProjectRuntime {
    @Composable
    override fun Render(spec: ProjectRunSpec, control: ProjectRuntimeControl, modifier: Modifier) {
        class Holder { var client: CefClient? = null; var browser: CefBrowser? = null; var panel: JPanel? = null; @Volatile var closed = false }
        val h = remember(spec) { Holder() }
        // The native surface paints above Compose, so while a menu or dialog is open it is stepped aside.
        val covered = dev.segually.websim.platform.ProjectOverlay.covered
        androidx.compose.foundation.layout.Box(modifier) {
        androidx.compose.runtime.key(spec) {
        SwingPanel(modifier = if (covered) Modifier.fillMaxSize().offset(x = 100000.dp) else Modifier.fillMaxSize(), factory = {
            val panel = JPanel(BorderLayout())
            h.panel = panel
            val label = JLabel("Starting the browser…", SwingConstants.CENTER)
            panel.add(label, BorderLayout.CENTER)
            Thread {
                val app = try { DesktopCef.app { text, _ -> SwingUtilities.invokeLater { label.text = text } } } catch (t: Throwable) {
                    SwingUtilities.invokeLater { label.text = "The browser engine failed to start: $t" }; return@Thread
                }
                SwingUtilities.invokeLater {
                    if (h.closed) return@invokeLater
                    val client = app.createClient()
                    h.client = client
                    val host = ProjectRuntimeHost.HOST_URL
                    val hostPage = FixedResource(200, "text/html", spec.html.toByteArray())
                    client.addRequestHandler(object : CefRequestHandlerAdapter() {
                        override fun getResourceRequestHandler(b: CefBrowser?, f: CefFrame?, r: CefRequest?, isNavigation: Boolean, isDownload: Boolean, initiator: String?, disableDefault: BoolRef?): CefResourceRequestHandler? {
                            val url = r?.url ?: return null
                            if (url != host && !ProjectRuntimeHost.isNative(url)) return null
                            val top = f == null || f.isMain
                            return object : CefResourceRequestHandlerAdapter() {
                                override fun getResourceHandler(b: CefBrowser?, f: CefFrame?, r: CefRequest?): CefResourceHandler? {
                                    // The host page (it holds the nonce) goes to the top frame only; the project's frame can't fetch it.
                                    if (url == host) return if (top) FixedResource(200, "text/html", spec.html.toByteArray()) else FixedResource(403, "text/plain", ByteArray(0))
                                    ProjectRuntimeHost.parseNative(url, spec.nonce)?.let { (verb, json) -> spec.onNative(verb, json) }
                                    return FixedResource(204, "text/plain", ByteArray(0))
                                }
                            }
                        }
                    })
                    // `<input type=file>` inside a project: CEF has no built-in chooser here, so without this handler nothing opens.
                    client.addDialogHandler(object : org.cef.handler.CefDialogHandler {
                        override fun onFileDialog(b: CefBrowser?, mode: org.cef.handler.CefDialogHandler.FileDialogMode?, title: String?, defaultPath: String?, filters: java.util.Vector<String>?, exts: java.util.Vector<String>?, descs: java.util.Vector<String>?, cb: org.cef.callback.CefFileDialogCallback?): Boolean {
                            if (cb == null) return false
                            Thread {
                                val save = mode == org.cef.handler.CefDialogHandler.FileDialogMode.FILE_DIALOG_SAVE
                                val d = java.awt.FileDialog(null as java.awt.Frame?, title?.takeIf { it.isNotBlank() } ?: if (save) "Save" else "Choose a file", if (save) java.awt.FileDialog.SAVE else java.awt.FileDialog.LOAD)
                                d.isMultipleMode = mode == org.cef.handler.CefDialogHandler.FileDialogMode.FILE_DIALOG_OPEN_MULTIPLE
                                defaultPath?.takeIf { it.isNotBlank() }?.let { java.io.File(it).let { f -> if (f.isDirectory) d.directory = f.path else { d.directory = f.parent; d.file = f.name } } }
                                d.isVisible = true
                                val picked = d.files.map { it.absolutePath }
                                if (picked.isEmpty()) cb.Cancel() else cb.Continue(java.util.Vector(picked))
                            }.start()
                            return true
                        }
                    })
                    // A link that opens a new window goes to the system browser, as in the site's `window.open(…, "_blank")`.
                    client.addLifeSpanHandler(object : CefLifeSpanHandlerAdapter() {
                        override fun onBeforePopup(b: CefBrowser?, f: CefFrame?, targetUrl: String?, targetFrameName: String?): Boolean {
                            if (targetUrl != null && targetUrl.startsWith("http")) spec.onNative("open", "{\"url\":" + "\"" + targetUrl.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" + "}")
                            return true
                        }
                    })
                    // `WEBSIM_CEF_CONSOLE=1` prints the project's console to stderr (for debugging a project in the app).
                    if (System.getenv("WEBSIM_CEF_CONSOLE") == "1") client.addDisplayHandler(object : org.cef.handler.CefDisplayHandlerAdapter() {
                        override fun onConsoleMessage(b: CefBrowser?, level: org.cef.CefSettings.LogSeverity?, message: String?, source: String?, line: Int): Boolean { System.err.println("[project] $message ($source:$line)"); return false }
                    })
                    client.addContextMenuHandler(DesktopDevTools.menuHandler())
                    val br = client.createBrowser(host, false, false)
                    h.browser = br
                    DesktopDevTools.live.add(br)
                    control.evaluate = { js -> br.executeJavaScript(js, host, 0) }
                    panel.removeAll()
                    panel.add(br.uiComponent, BorderLayout.CENTER)
                    panel.revalidate(); panel.repaint()
                }
            }.start()
            panel
        })
        }
        }
        DisposableEffect(spec) {
            onDispose {
                h.closed = true
                control.evaluate = null
                SwingUtilities.invokeLater { h.browser?.let { DesktopDevTools.live.remove(it); DesktopDevTools.closeFor(it) }; h.browser?.close(true); h.client?.dispose() }
            }
        }
    }
}
