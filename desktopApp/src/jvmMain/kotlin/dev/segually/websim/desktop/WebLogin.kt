package dev.segually.websim.desktop

import dev.segually.websim.auth.AuthManager
import dev.segually.websim.platform.ExternalBrowser
import javafx.application.Platform
import javafx.embed.swing.JFXPanel
import javafx.scene.Scene
import javafx.scene.web.WebView
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import javax.swing.JFrame
import javax.swing.SwingUtilities

/**
 * The Linux sign-in window: the provider's login page in a WebKit view (JavaFX WebView) inside its own window.
 * Like the Android WebView screen, it takes the result straight from the redirect: as soon as the view heads for the
 * callback URL, the code is handed to [AuthManager.handleRedirect] and the window closes.
 */
class DesktopWebLogin : ExternalBrowser {
    @Volatile var auth: AuthManager? = null
    private var frame: JFrame? = null
    /** Test hook: runs on the FX thread once the page object exists. */
    internal var onView: ((WebView) -> Unit)? = null

    override fun open(url: String) {
        SwingUtilities.invokeLater {
            frame?.dispose()
            System.setProperty("prism.order", "sw") // software pipeline: no GPU or GL needed
            val panel = JFXPanel()
            val f = JFrame("Sign in to websim").apply {
                defaultCloseOperation = JFrame.DISPOSE_ON_CLOSE
                setSize(480, 760)
                setLocationRelativeTo(null)
                add(panel)
            }
            var done = false
            f.addWindowListener(object : WindowAdapter() {
                override fun windowClosed(e: WindowEvent) { if (!done) auth?.onForeground() } // cancelled: unstick the login UI
            })
            frame = f
            Platform.setImplicitExit(false)
            Platform.runLater {
                val view = WebView()
                val engine = view.engine
                // Google refuses sign-in from embedded browsers that say so; present as regular desktop Chrome.
                engine.userAgent = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
                engine.locationProperty().addListener { _, _, loc ->
                    val a = auth
                    if (!done && loc != null && a != null && a.isRedirect(loc)) {
                        done = true
                        Platform.runLater { engine.load("about:blank") } // don't let the site's own callback page spend the code
                        a.handleRedirect(loc)
                        SwingUtilities.invokeLater { f.dispose() }
                    }
                }
                panel.scene = Scene(view)
                engine.load(url)
                onView?.invoke(view)
            }
            f.isVisible = true
        }
    }
}
