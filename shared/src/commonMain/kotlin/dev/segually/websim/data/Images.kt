package dev.segually.websim.data

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.decodeToImageBitmap
import dev.segually.websim.auth.AuthManager
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Loads the images the site shows. Thumbnails and avatars go through the site's own Cloudflare
 * resizer (`/cdn-cgi/image/...`), with the parameters its pages use (600px wide / 64px wide).
 */
class ImageLoader(private val auth: AuthManager, private val maxEntries: Int = 120) {
    private val cache = LinkedHashMap<String, ImageBitmap>()
    private val gate = Semaphore(6)

    fun thumbnailUrl(url: String) = "https://websim.com/cdn-cgi/image/width=600,format=auto,quality=80,onerror=redirect/$url"
    /** The site only resizes avatars hosted on websim.com; other hosts (Google) are used as they are. */
    fun avatarUrl(url: String): String {
        val host = url.substringAfter("://", "").substringBefore('/')
        return if (host == "websim.com" || host.endsWith(".websim.com")) "https://websim.com/cdn-cgi/image/width=64,anim=false,onerror=redirect/$url" else url
    }

    suspend fun load(url: String): ImageBitmap? {
        cache[url]?.let { cache.remove(url); cache[url] = it; return it }
        val bytes = gate.withPermit { auth.fetchImage(url) } ?: return null
        val bmp = runCatching { bytes.decodeToImageBitmap() }.getOrNull() ?: return null
        cache[url] = bmp
        while (cache.size > maxEntries) cache.remove(cache.keys.first())
        return bmp
    }
}

@Composable
fun rememberImage(loader: ImageLoader, url: String?): ImageBitmap? {
    val v by produceState<ImageBitmap?>(null, url) { value = if (url == null) null else loader.load(url) }
    return v
}
