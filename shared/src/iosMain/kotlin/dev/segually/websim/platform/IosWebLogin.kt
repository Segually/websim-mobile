package dev.segually.websim.platform

import dev.segually.websim.auth.AuthManager
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.UIKit.UIColor
import platform.UIKit.UIViewAutoresizingFlexibleHeight
import platform.UIKit.UIViewAutoresizingFlexibleWidth
import platform.UIKit.UIViewController
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.darwin.NSObject

/**
 * In-app sign-in, like Android's WebLoginActivity: the Supabase PKCE flow runs in a web view presented as a sheet, and the result is
 * taken from the callback navigation, so nothing has to hand control back from an external browser.
 *
 * Google refuses OAuth in embedded web views that don't look like the browser, so the view carries Safari's version tokens
 * (Android does the same by dropping the `; wv` marker).
 */
@OptIn(ExperimentalForeignApi::class)
class IosWebLogin : ExternalBrowser {
    /** Set once the [AuthManager] exists (it needs this object first). */
    lateinit var auth: AuthManager

    private var delegate: LoginDelegate? = null

    override fun open(url: String) {
        val top = topViewController() ?: return
        val nsUrl = NSURL.URLWithString(url) ?: return
        val config = WKWebViewConfiguration().apply { applicationNameForUserAgent = "Version/17.0 Mobile/15E148 Safari/604.1" }
        val controller = UIViewController(nibName = null, bundle = null)
        controller.view.backgroundColor = UIColor.whiteColor
        val bounds = controller.view.bounds
        val web = WKWebView(frame = bounds.useContents { CGRectMake(origin.x, origin.y, size.width, size.height) }, configuration = config)
        web.autoresizingMask = UIViewAutoresizingFlexibleWidth or UIViewAutoresizingFlexibleHeight
        web.allowsBackForwardNavigationGestures = true
        val d = LoginDelegate(auth, controller).also { delegate = it }
        web.navigationDelegate = d
        controller.view.addSubview(web)
        top.presentViewController(controller, animated = true, completion = null)
        web.loadRequest(NSURLRequest.requestWithURL(nsUrl))
    }

    private class LoginDelegate(private val auth: AuthManager, private val controller: UIViewController) : NSObject(), WKNavigationDelegateProtocol {
        private var done = false

        override fun webView(webView: WKWebView, decidePolicyForNavigationAction: WKNavigationAction, decisionHandler: (WKNavigationActionPolicy) -> Unit) {
            val url = decidePolicyForNavigationAction.request.URL?.absoluteString
            if (url != null && auth.isRedirect(url)) {
                decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
                if (!done) {
                    done = true
                    auth.handleRedirect(url)
                    controller.dismissViewControllerAnimated(true, completion = null)
                }
                return
            }
            decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyAllow)
        }
    }
}
