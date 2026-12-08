package dev.segually.websim.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSURL
import platform.UIKit.UIColor
import platform.UIKit.UIScrollViewContentInsetAdjustmentBehavior
import platform.WebKit.WKAudiovisualMediaTypeNone
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKScriptMessage
import platform.WebKit.WKScriptMessageHandlerProtocol
import platform.WebKit.WKUIDelegateProtocol
import platform.WebKit.WKUserContentController
import platform.WebKit.WKUserScript
import platform.WebKit.WKUserScriptInjectionTime
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.WebKit.WKWindowFeatures
import platform.darwin.NSObject

/**
 * Projects in WKWebView. Android answers the host page's own URL from `shouldInterceptRequest`; WebKit can't intercept https, so the
 * host page is loaded with `loadHTMLString` and the site's origin as its base URL (the project still sees the real
 * `https://websim.com` origin), and the host's app-native calls (`fetch` to `/__ws_native/<nonce>/<verb>`) are caught by a script
 * that runs in the top frame only and forwards them to the app. The project's own frame never gets that script, so it can't raise
 * native verbs, which is what the nonce protects on Android as well.
 */
@OptIn(ExperimentalForeignApi::class)
object IosProjectRuntime : ProjectRuntime {
    private const val HANDLER = "wsNative"

    private val nativeShim = """
        (function () {
          var realFetch = window.fetch;
          window.fetch = function (input, init) {
            try {
              var url = typeof input === 'string' ? input : (input && input.url) || '';
              if (url.indexOf('${ProjectRuntimeHost.NATIVE}') === 0) {
                window.webkit.messageHandlers.$HANDLER.postMessage(url);
                return Promise.resolve(new Response(null, { status: 204 }));
              }
            } catch (e) {}
            return realFetch.apply(this, arguments);
          };
        })();
    """.trimIndent()

    @Composable
    override fun Render(spec: ProjectRunSpec, control: ProjectRuntimeControl, modifier: Modifier) {
        val current by rememberUpdatedState(spec)
        UIKitView(
            modifier = modifier,
            factory = {
                val bridge = Bridge({ current }, control)
                val config = WKWebViewConfiguration().apply {
                    allowsInlineMediaPlayback = true
                    mediaTypesRequiringUserActionForPlayback = WKAudiovisualMediaTypeNone
                    userContentController.addUserScript(
                        WKUserScript(source = nativeShim, injectionTime = WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart, forMainFrameOnly = true),
                    )
                    userContentController.addScriptMessageHandler(bridge, name = HANDLER)
                }
                val web = WKWebView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0), configuration = config)
                web.navigationDelegate = bridge
                web.UIDelegate = bridge
                web.scrollView.contentInsetAdjustmentBehavior = UIScrollViewContentInsetAdjustmentBehavior.UIScrollViewContentInsetAdjustmentNever
                web.scrollView.bounces = false
                web.setOpaque(false)
                web.backgroundColor = if (spec.dark) UIColor(red = 0.09, green = 0.09, blue = 0.09, alpha = 1.0) else UIColor(red = 0.953, green = 0.957, blue = 0.965, alpha = 1.0)
                control.evaluate = { js -> web.evaluateJavaScript(js, completionHandler = null) }
                web.loadHTMLString(spec.html, baseURL = NSURL.URLWithString(ProjectRuntimeHost.HOST_URL))
                web
            },
            onRelease = { web ->
                control.evaluate = null
                web.stopLoading()
                web.configuration.userContentController.removeScriptMessageHandlerForName(HANDLER)
                web.navigationDelegate = null
                web.UIDelegate = null
            },
            properties = UIKitInteropProperties(isInteractive = true, isNativeAccessibilityEnabled = true),
        )
    }

    private class Bridge(private val spec: () -> ProjectRunSpec, private val control: ProjectRuntimeControl) :
        NSObject(), WKScriptMessageHandlerProtocol, WKNavigationDelegateProtocol, WKUIDelegateProtocol {
        override fun userContentController(userContentController: WKUserContentController, didReceiveScriptMessage: WKScriptMessage) {
            val url = didReceiveScriptMessage.body as? String ?: return
            val s = spec()
            ProjectRuntimeHost.parseNative(url, s.nonce)?.let { (verb, json) -> s.onNative(verb, json) }
        }

        // A top-level move away from the host (the project's own script navigating the host, a link outside) goes to the browser.
        override fun webView(webView: WKWebView, decidePolicyForNavigationAction: WKNavigationAction, decisionHandler: (WKNavigationActionPolicy) -> Unit) {
            val url = decidePolicyForNavigationAction.request.URL?.absoluteString
            val mainFrame = decidePolicyForNavigationAction.targetFrame?.mainFrame ?: true
            if (mainFrame && url != null && url != ProjectRuntimeHost.HOST_URL && url.startsWith("http")) {
                openExternally(url)
                decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
            } else {
                decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyAllow)
            }
        }

        // `window.open` / `target=_blank`: send the URL to the browser.
        override fun webView(webView: WKWebView, createWebViewWithConfiguration: WKWebViewConfiguration, forNavigationAction: WKNavigationAction, windowFeatures: WKWindowFeatures): WKWebView? {
            forNavigationAction.request.URL?.absoluteString?.takeIf { it.startsWith("http") }?.let { openExternally(it) }
            return null
        }

        private fun openExternally(url: String) {
            spec().onNative("open", "{\"url\":\"" + url.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}")
        }
    }
}
