package dev.segually.websim.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import dev.segually.websim.data.Anomalies
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.delay
import platform.AVFoundation.AVLayerVideoGravityResizeAspect
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.AVPlayerItemDidPlayToEndTimeNotification
import platform.AVFoundation.AVPlayerItemStatusFailed
import platform.AVFoundation.AVPlayerLayer
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFoundation.currentItem
import platform.AVFoundation.currentTime
import platform.AVFoundation.duration
import platform.AVFoundation.muted
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.presentationSize
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVFoundation.seekToTime
import platform.AVFoundation.volume
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.QuartzCore.CATransaction
import platform.UIKit.UIColor
import platform.UIKit.UIView

/** Comment videos with AVPlayer, looped like the site's `<video loop>`. The player layer lives inside a UIView that Compose positions. */
@OptIn(ExperimentalForeignApi::class)
object IosVideoSurface : VideoSurface {
    @Composable
    override fun Render(url: String, state: VideoState, modifier: Modifier) {
        val player = remember(url) {
            runCatching { AVAudioSession.sharedInstance().setCategory(AVAudioSessionCategoryPlayback, error = null) }
            val item = AVPlayerItem(uRL = NSURL.URLWithString(url) ?: NSURL())
            AVPlayer(playerItem = item)
        }
        val layer = remember(player) { AVPlayerLayer.playerLayerWithPlayer(player).apply { videoGravity = AVLayerVideoGravityResizeAspect } }
        UIKitView(
            modifier = modifier,
            factory = {
                PlayerView(layer).apply {
                    backgroundColor = UIColor.blackColor
                    clipsToBounds = true
                }
            },
            properties = UIKitInteropProperties(isInteractive = false, isNativeAccessibilityEnabled = false),
        )
        fun applyVolume() { player.volume = if (state.muted) 0f else state.volume; player.muted = state.muted }
        LaunchedEffect(player, state.playing) { if (state.playing) player.play() else player.pause() }
        LaunchedEffect(player, state.muted, state.volume) { applyVolume() }
        LaunchedEffect(player, state.seekTo) { state.seekTo?.let { s -> player.seekToTime(CMTimeMakeWithSeconds(s.toDouble(), 600)); state.seekTo = null } }
        // Position, duration, aspect and failure are polled (cheap, and needs no key-value observing).
        LaunchedEffect(player) {
            while (true) {
                val item = player.currentItem
                if (item != null) {
                    if (item.status == AVPlayerItemStatusFailed) {
                        if (!state.failed) Anomalies.report("video", "couldn't play ${url.substringBefore('?')}: ${item.error?.localizedDescription}")
                        state.failed = true
                    }
                    val d = CMTimeGetSeconds(item.duration)
                    if (d.isFinite() && d > 0) state.duration = d.toFloat()
                    val size = item.presentationSize.useContents { width to height }
                    if (size.first > 0 && size.second > 0) state.aspect = (size.first / size.second).toFloat()
                    if (state.playing && state.seekTo == null) state.position = CMTimeGetSeconds(player.currentTime()).toFloat()
                }
                delay(200)
            }
        }
        DisposableEffect(player) {
            val loop = NSNotificationCenter.defaultCenter.addObserverForName(AVPlayerItemDidPlayToEndTimeNotification, player.currentItem, NSOperationQueue.mainQueue) {
                player.seekToTime(CMTimeMakeWithSeconds(0.0, 600))
                if (state.playing) player.play()
            }
            onDispose {
                NSNotificationCenter.defaultCenter.removeObserver(loop)
                player.pause()
                player.replaceCurrentItemWithPlayerItem(null)
            }
        }
    }
}

/** Keeps the player layer the size of the view Compose lays out. */
@OptIn(ExperimentalForeignApi::class)
private class PlayerView(private val playerLayer: AVPlayerLayer) : UIView(frame = platform.CoreGraphics.CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    init { layer.addSublayer(playerLayer) }
    override fun layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin()
        CATransaction.setDisableActions(true) // resizing must not animate
        playerLayer.frame = bounds
        CATransaction.commit()
    }
}
