package dev.segually.websim.platform

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream

/**
 * Projects in the system WebView: the app's host page ([ProjectRuntimeHost]) is answered by the app for its own URL, so the project
 * runs under the real `https://websim.com` origin without the site's page being loaded.
 */
class AndroidProjectRuntime(private val context: Context) : ProjectRuntime {
    @SuppressLint("SetJavaScriptEnabled")
    @Composable
    override fun Render(spec: ProjectRunSpec, control: ProjectRuntimeControl, modifier: Modifier) {
        val holder = remember(spec) { arrayOfNulls<WebView>(1) }
        AndroidView(modifier = modifier, factory = { ctx ->
            WebView(ctx).also { wv ->
                holder[0] = wv
                wv.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                wv.setBackgroundColor(if (spec.dark) 0xFF171717.toInt() else 0xFFF3F4F6.toInt())
                wv.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    javaScriptCanOpenWindowsAutomatically = true
                    setSupportMultipleWindows(true)
                    allowFileAccess = false
                    allowContentAccess = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    builtInZoomControls = false
                    setSupportZoom(false)
                }
                // The project owns every touch that starts on it. Inside a scrolling page, Compose's scroll container otherwise takes the
                // gesture over once it moves (the WebView gets a cancel and stops responding), and the WebView's own scroll would be
                // passed on to that container instead of used by the project.
                wv.isNestedScrollingEnabled = false
                wv.overScrollMode = android.view.View.OVER_SCROLL_NEVER
                wv.setOnTouchListener { v, e ->
                    when (e.actionMasked) {
                        android.view.MotionEvent.ACTION_DOWN -> v.parent?.requestDisallowInterceptTouchEvent(true)
                        android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> v.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                    false
                }
                android.webkit.CookieManager.getInstance().apply { setAcceptCookie(true); setAcceptThirdPartyCookies(wv, true) }
                fun empty(status: Int) = WebResourceResponse("text/plain", "utf-8", status, if (status == 204) "No Content" else "Forbidden", mapOf("Cache-Control" to "no-store"), ByteArrayInputStream(ByteArray(0)))
                wv.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                        val url = request.url.toString()
                        // The host page (it holds the nonce) goes to the top frame only; the project's frame can't fetch it.
                        if (url == ProjectRuntimeHost.HOST_URL) return if (request.isForMainFrame) WebResourceResponse("text/html", "utf-8", 200, "OK", mapOf("Cache-Control" to "no-store"), ByteArrayInputStream(spec.html.toByteArray())) else empty(403)
                        if (ProjectRuntimeHost.isNative(url)) {
                            ProjectRuntimeHost.parseNative(url, spec.nonce)?.let { (verb, json) -> spec.onNative(verb, json) }
                            return empty(204)
                        }
                        return null
                    }
                    // A top-level move away from the host (the project's own script navigating the host, a link outside) goes to the browser.
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val url = request.url.toString()
                        if (url == ProjectRuntimeHost.HOST_URL) return false
                        if (request.isForMainFrame && url.startsWith("http")) { spec.onNative("open", "{\"url\":\"" + url.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}"); return true }
                        return false
                    }
                }
                wv.webChromeClient = object : WebChromeClient() {
                    override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
                        // `window.open` / `target=_blank`: take the URL from a temporary view and send it to the browser.
                        val tmp = WebView(view.context)
                        tmp.webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean { open(r.url.toString()); v.destroy(); return true }
                            override fun onPageStarted(v: WebView, url: String, favicon: Bitmap?) { if (url != "about:blank") { open(url); v.stopLoading(); v.destroy() } }
                            private fun open(u: String) { if (u.startsWith("http")) spec.onNative("open", "{\"url\":\"" + u.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}") }
                        }
                        (resultMsg.obj as WebView.WebViewTransport).webView = tmp
                        resultMsg.sendToTarget()
                        return true
                    }
                    override fun onPermissionRequest(request: PermissionRequest) {
                        // Camera / microphone for projects that ask (granted only where the app itself holds the runtime permission).
                        val ok = request.resources.filter { r ->
                            val perm = when (r) { PermissionRequest.RESOURCE_VIDEO_CAPTURE -> android.Manifest.permission.CAMERA; PermissionRequest.RESOURCE_AUDIO_CAPTURE -> android.Manifest.permission.RECORD_AUDIO; else -> null }
                            perm != null && context.checkSelfPermission(perm) == android.content.pm.PackageManager.PERMISSION_GRANTED
                        }.toTypedArray()
                        if (ok.isEmpty()) request.deny() else request.grant(ok)
                    }
                    override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                        val types = params.acceptTypes.filter { it.isNotBlank() }.ifEmpty { listOf("*/*") }.toTypedArray()
                        AndroidFilePicker.pick(context, types) { f ->
                            if (f == null) callback.onReceiveValue(null)
                            else {
                                val out = java.io.File(context.cacheDir, "picked").apply { mkdirs() }.let { java.io.File(it, f.name) }
                                out.writeBytes(f.bytes)
                                callback.onReceiveValue(arrayOf(Uri.fromFile(out)))
                            }
                        }
                        return true
                    }
                    override fun onConsoleMessage(m: ConsoleMessage): Boolean = true
                }
                control.evaluate = { js -> wv.post { wv.evaluateJavascript(js, null) } }
                wv.loadUrl(ProjectRuntimeHost.HOST_URL)
            }
        })
        DisposableEffect(spec) {
            onDispose { control.evaluate = null; holder[0]?.let { it.stopLoading(); it.destroy() }; holder[0] = null }
        }
    }
}
