package dev.segually.websim

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.segually.websim.platform.ExternalBrowser

/** Starts [WebLoginActivity] for the provider's sign-in URL. */
class WebLoginLauncher(private val context: Context) : ExternalBrowser {
    override fun open(url: String) {
        context.startActivity(
            Intent(context, WebLoginActivity::class.java).putExtra(WebLoginActivity.EXTRA_URL, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/**
 * In-app sign-in. Runs the Supabase PKCE flow in a WebView and takes the result straight from the
 * callback navigation, so nothing has to hand control back from an external browser.
 *
 * Google refuses OAuth in embedded WebViews that identify as one (the `; wv` token), so the
 * WebView presents itself as regular mobile Chrome.
 */
class WebLoginActivity : ComponentActivity() {
    private lateinit var web: WebView
    private var done = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra(EXTRA_URL) ?: return finish()
        val auth = (application as WebsimApplication).auth

        web = WebView(this).apply {
            setBackgroundColor(Color.WHITE)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.userAgentString = settings.userAgentString.replace("; wv", "").replace(" Version/4.0", "")
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                    intercept(request.url.toString())

                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                    if (intercept(url)) view.stopLoading()
                }

                private fun intercept(url: String): Boolean {
                    if (!auth.isRedirect(url)) return false
                    if (!done) { done = true; auth.handleRedirect(url); finish() }
                    return true
                }
            }
        }
        val root = FrameLayout(this).apply { setBackgroundColor(Color.WHITE); addView(web, ViewGroup.LayoutParams(-1, -1)) }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        setContentView(root)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (web.canGoBack()) web.goBack() else finish() }
        })
        if (savedInstanceState == null) web.loadUrl(url) else web.restoreState(savedInstanceState)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onDestroy() {
        (web.parent as? ViewGroup)?.removeView(web)
        web.destroy()
        super.onDestroy()
    }

    companion object { const val EXTRA_URL = "url" }
}
