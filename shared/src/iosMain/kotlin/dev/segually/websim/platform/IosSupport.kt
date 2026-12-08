package dev.segually.websim.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.create
import platform.UIKit.UIApplication
import platform.UIKit.UISceneActivationStateForegroundActive
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.UIKit.UINavigationController
import platform.UIKit.UITabBarController
import platform.UIKit.UIViewController
import platform.posix.memcpy

@OptIn(ExperimentalForeignApi::class)
internal fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.convert()) }

@OptIn(ExperimentalForeignApi::class)
internal fun NSData.toByteArray(): ByteArray {
    val n = length.toInt()
    val out = ByteArray(n)
    if (n > 0) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}

/** The view controller that is on screen now: where sheets (sign-in, pickers, share) are presented from. */
internal fun topViewController(): UIViewController? {
    // The key window of the foreground scene (the app uses the SwiftUI lifecycle, so there is a scene).
    val scene = UIApplication.sharedApplication.connectedScenes.firstOrNull { it is UIWindowScene && it.activationState == UISceneActivationStateForegroundActive } as? UIWindowScene
    val window = scene?.windows?.firstOrNull { (it as? UIWindow)?.isKeyWindow() == true } as? UIWindow
    @Suppress("DEPRECATION")
    var vc = (window ?: UIApplication.sharedApplication.keyWindow)?.rootViewController ?: return null
    while (true) {
        vc = when {
            vc.presentedViewController != null -> vc.presentedViewController!!
            vc is UINavigationController -> vc.visibleViewController ?: return vc
            vc is UITabBarController -> vc.selectedViewController ?: return vc
            else -> return vc
        }
    }
}
