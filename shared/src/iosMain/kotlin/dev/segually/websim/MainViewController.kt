package dev.segually.websim

import androidx.compose.ui.window.ComposeUIViewController
import dev.segually.websim.auth.AuthManager
import dev.segually.websim.platform.IosPlatform
import dev.segually.websim.platform.IosWebLogin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplicationWillEnterForegroundNotification
import platform.UIKit.UIViewController

/** One [AuthManager] for the process, created on first use (the iOS counterpart of WebsimApplication). */
private object IosApp {
    val auth: AuthManager by lazy {
        val login = IosWebLogin()
        val manager = AuthManager(IosPlatform(login), CoroutineScope(SupervisorJob() + Dispatchers.Default))
        login.auth = manager
        manager.start() // restores the stored session and refreshes it if needed
        // Timers don't tick while the device sleeps; re-check expiry when the app comes back.
        NSNotificationCenter.defaultCenter.addObserverForName(UIApplicationWillEnterForegroundNotification, null, NSOperationQueue.mainQueue) { manager.onForeground() }
        manager
    }
}

/** The root view controller of the app; the Swift host in `iosApp/` shows it full screen. */
fun MainViewController(): UIViewController = ComposeUIViewController { App(IosApp.auth) }
