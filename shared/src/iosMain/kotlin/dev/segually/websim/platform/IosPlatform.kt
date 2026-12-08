package dev.segually.websim.platform

import platform.AVFoundation.AVPlayer
import platform.AVFoundation.play
import platform.Foundation.NSURL

/** The iOS host of the shared app. Background notifications aren't offered: iOS has no equivalent of Android's foreground service. */
class IosPlatform(override val browser: ExternalBrowser) : PlatformServices {
    override val sessionStore: SessionStore = KeychainSessionStore()
    override val preferences: Preferences = UserDefaultsPreferences()
    override val blobCache: BlobCache = IosBlobCache()
    override val videoSurface: VideoSurface = IosVideoSurface
    override val projectRuntime: ProjectRuntime = IosProjectRuntime

    override fun randomBytes(size: Int): ByteArray = secureRandomBytes(size)
    override fun sha256(input: ByteArray): ByteArray = sha256Bytes(input)

    override fun pickMedia(onPicked: (PickedFile?) -> Unit) = IosFiles.pickMedia(onPicked)
    override fun pickFile(onPicked: (PickedFile?) -> Unit) = IosFiles.pickFile(onPicked)
    override fun download(url: String, fileName: String) = IosFiles.download(url, fileName)
    override fun saveFile(bytes: ByteArray, fileName: String, mime: String): Boolean = IosFiles.share(bytes, fileName)

    private var player: AVPlayer? = null
    override fun playSound(url: String) {
        val nsUrl = NSURL.URLWithString(url) ?: return
        player = AVPlayer(uRL = nsUrl).also { it.play() }
    }
}
