package dev.segually.websim.desktop

import dev.segually.websim.auth.AuthManager
import dev.segually.websim.platform.ExternalBrowser
import me.friwi.jcefmaven.CefAppBuilder
import me.friwi.jcefmaven.EnumProgress
import org.cef.CefApp
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.handler.CefDisplayHandlerAdapter
import org.cef.handler.CefRequestHandlerAdapter
import org.cef.network.CefRequest
import java.awt.BorderLayout
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.io.File
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JProgressBar
import javax.swing.SwingConstants
import javax.swing.SwingUtilities

/**
 * The Linux sign-in window: the provider's login page in Chromium (JCEF) inside its own window, like the Android
 * WebView screen. Real Chromium is what Google's "secure browser" check expects (an old embedded WebKit is refused).
 * The browser engine is downloaded once (about 130 MB, from Maven Central) into `~/.cache/websim-mobile/jcef`.
 * As soon as the view heads for the callback URL, the code goes to [AuthManager.handleRedirect] and the window closes.
 */
class DesktopWebLogin : ExternalBrowser {
    @Volatile var auth: AuthManager? = null
    private var frame: JFrame? = null
    private var cef: CefApp? = null

    private fun engine(progress: (String, Int) -> Unit): CefApp {
        cef?.let { return it }
        val cache = File(System.getenv("XDG_CACHE_HOME") ?: "${System.getProperty("user.home")}/.cache", "websim-mobile/jcef")
        val builder = CefAppBuilder()
        builder.setInstallDir(cache)
        builder.addJcefArgs("--no-sandbox")
        builder.cefSettings.windowless_rendering_enabled = false
        builder.setProgressHandler { state, percent ->
            val text = when (state) {
                EnumProgress.LOCATING -> "Looking for the browser engine…"
                EnumProgress.DOWNLOADING -> "Downloading the browser engine (one time)…"
                EnumProgress.EXTRACTING -> "Unpacking the browser engine…"
                EnumProgress.INSTALL -> "Installing the browser engine…"
                EnumProgress.INITIALIZING -> "Starting the browser…"
                else -> "Starting the browser…"
            }
            progress(text, if (percent < 0f) -1 else percent.toInt())
        }
        return builder.build().also { cef = it }
    }

    override fun open(url: String) {
        SwingUtilities.invokeLater {
            frame?.dispose()
            var done = false
            var browser: CefBrowser? = null
            val status = JLabel("Starting the browser…", SwingConstants.CENTER)
            val bar = JProgressBar().apply { isIndeterminate = true }
            val holder = JPanel(BorderLayout()).apply { add(status, BorderLayout.CENTER); add(bar, BorderLayout.SOUTH) }
            val f = JFrame("Sign in to websim").apply {
                defaultCloseOperation = JFrame.DISPOSE_ON_CLOSE
                setSize(480, 760)
                setLocationRelativeTo(null)
                add(holder)
            }
            f.addWindowListener(object : WindowAdapter() {
                override fun windowClosed(e: WindowEvent) {
                    browser?.close(true)
                    if (!done) auth?.onForeground() // cancelled: unstick the login UI
                }
            })
            frame = f
            fun fail(why: String) {
                System.err.println("websim login: $why")
                SwingUtilities.invokeLater {
                    f.contentPane.removeAll()
                    f.contentPane.add(javax.swing.JTextArea("Couldn't show the sign-in page in this window:\n\n$why\n\nClose this window, sign in at websim.com in your browser, then use \"paste a session\" in the login dialog.").apply { isEditable = false; lineWrap = true; wrapStyleWord = true; margin = java.awt.Insets(16, 16, 16, 16) })
                    f.contentPane.revalidate(); f.contentPane.repaint()
                }
            }
            f.isVisible = true
            Thread {
                val app = try {
                    engine { text, pct -> SwingUtilities.invokeLater { status.text = text; bar.isIndeterminate = pct < 0; if (pct >= 0) bar.value = pct } }
                } catch (t: Throwable) { fail("the browser engine failed to start: $t"); return@Thread }
                SwingUtilities.invokeLater {
                    val client = app.createClient()
                    fun redirected(loc: String?): Boolean {
                        val a = auth
                        if (done || loc == null || a == null || !a.isRedirect(loc)) return false
                        done = true
                        a.handleRedirect(loc)
                        SwingUtilities.invokeLater { f.dispose() }
                        return true
                    }
                    client.addRequestHandler(object : CefRequestHandlerAdapter() {
                        // Cancel the navigation: the site's own callback page must not spend the code.
                        override fun onBeforeBrowse(b: CefBrowser?, fr: CefFrame?, request: CefRequest?, userGesture: Boolean, isRedirect: Boolean): Boolean = redirected(request?.url)
                    })
                    client.addDisplayHandler(object : CefDisplayHandlerAdapter() {
                        override fun onAddressChange(b: CefBrowser?, fr: CefFrame?, address: String?) { redirected(address) }
                    })
                    val br = client.createBrowser(url, false, false)
                    browser = br
                    f.contentPane.removeAll()
                    f.contentPane.add(br.uiComponent, BorderLayout.CENTER)
                    f.contentPane.revalidate(); f.contentPane.repaint()
                }
            }.start()
        }
    }
}
