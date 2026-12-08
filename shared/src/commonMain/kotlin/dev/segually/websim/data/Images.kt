package dev.segually.websim.data

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.decodeToImageBitmap
import dev.segually.websim.auth.AuthManager
import dev.segually.websim.platform.BlobCache
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** The site's Twemoji sprite sheet: 61 × 61 cells of 66px (4026px square). Kept larger than other pictures so each emoji still has detail. */
const val EMOJI_SHEET_URL = "https://websim.com/emoji-15.png"
const val EMOJI_SHEET_FULL = 4026
private const val EMOJI_SHEET_SIDE = 61 * 44

/** Set once by the app: pages call it with every list they load so their images are fetched before they scroll into view. */
object Prefetch { var projects: ((List<ProjectEntry>) -> Unit)? = null }

/**
 * Loads the images the site shows. Thumbnails and avatars go through the site's own Cloudflare
 * resizer (`/cdn-cgi/image/...`), with the parameters its pages use (600px wide / 64px wide).
 *
 * Three tiers: decoded bitmaps in memory (small), the encoded bytes in memory (large), and the encoded bytes on disk, so a
 * second launch shows images without the network. Identical requests share one download.
 */
class ImageLoader(private val auth: AuthManager, maxEntries: Int = 160) {
    private val budget = auth.platform.imageCacheBytes
    private val maxEntries = if (budget > 0) 800 else maxEntries
    private val maxEncoded = if (budget > 0) budget / 2 else MAX_ENCODED
    private val maxDecodedBytes = if (budget > 0) budget else MAX_DECODED_BYTES
    init { if (budget > 0) shownMaxBytes = budget * 3 / 4 }
    private val lock = Mutex()
    private val decoded = LinkedHashMap<String, ImageBitmap>()
    private var decodedBytes = 0L
    private val encoded = LinkedHashMap<String, ByteArray>()
    private var encodedBytes = 0L
    private val inFlight = HashMap<String, CompletableDeferred<ByteArray?>>()
    private val gate = Semaphore(6)
    private val prefetchGate = Semaphore(3)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val disk: BlobCache? = auth.platform.blobCache

    fun thumbnailUrl(url: String) = "https://websim.com/cdn-cgi/image/width=600,format=auto,quality=80,onerror=redirect/$url"
    /** The site only resizes avatars hosted on websim.com; other hosts (Google) are used as they are. */
    fun avatarUrl(url: String): String {
        val host = url.substringAfter("://", "").substringBefore('/')
        return if (host == "websim.com" || host.endsWith(".websim.com")) "https://websim.com/cdn-cgi/image/width=64,anim=false,onerror=redirect/$url" else url
    }

    private suspend fun bytes(url: String, priority: Boolean): ByteArray? {
        val (cached, waiting, mine) = lock.withLock {
            val c = encoded[url]
            if (c != null) { encoded.remove(url); encoded[url] = c; Triple(c, null, null) }
            else {
                val running = inFlight[url]
                if (running != null) Triple(null, running, null) else CompletableDeferred<ByteArray?>().let { inFlight[url] = it; Triple(null, null, it) }
            }
        }
        if (cached != null) return cached
        if (waiting != null) return waiting.await()
        val me = mine!!
        var data: ByteArray? = null
        try {
            data = disk?.get(key(url))
            if (data == null) {
                data = (if (priority) gate else prefetchGate).withPermit { auth.fetchImage(url) }
                if (data != null) disk?.put(key(url), data)
            }
            if (data != null) lock.withLock {
                encoded[url] = data; encodedBytes += data.size
                while (encodedBytes > maxEncoded && encoded.size > 1) { val k = encoded.keys.first(); encodedBytes -= encoded.remove(k)!!.size }
            }
        } finally {
            lock.withLock { inFlight.remove(url) }
            me.complete(data)
        }
        return data
    }

    private fun key(url: String): String = url.hashCode().toUInt().toString(16) + "_" + url.length + "_" + url.takeLast(24).filter { it.isLetterOrDigit() }

    suspend fun load(url: String): ImageBitmap? {
        lock.withLock { decoded[url]?.let { decoded.remove(url); decoded[url] = it; return it } }
        val data = bytes(url, true) ?: return null
        // Decoding (and shrinking) a big picture takes long enough to freeze the UI if it runs on the caller's thread.
        val cap = if (url == EMOJI_SHEET_URL) EMOJI_SHEET_SIDE else MAX_DECODED_SIDE
        val bmp = withContext(Dispatchers.Default) { runCatching { data.decodeToImageBitmap().cappedTo(cap) }.getOrNull() } ?: return null
        noteAspect(url, bmp)
        // Bounded by memory, not by count: a few full-size attachments are worth dozens of thumbnails, and a phone that runs short
        // drops GPU textures, which shows as images blinking blank.
        lock.withLock {
            decoded.remove(url)?.let { decodedBytes -= it.byteSize() }
            decoded[url] = bmp; decodedBytes += bmp.byteSize()
            while ((decoded.size > maxEntries || decodedBytes > maxDecodedBytes) && decoded.size > 1) { val k = decoded.keys.first(); decodedBytes -= decoded.remove(k)!!.byteSize() }
        }
        return bmp
    }

    /** Fetches [url] into the byte caches (not decoded) at low priority. */
    fun prefetch(url: String?) { if (url != null) scope.launch { bytes(url, false) } }

    fun prefetchProjects(items: List<ProjectEntry>) {
        items.forEach { e ->
            prefetch(e.thumbnailSource?.let { thumbnailUrl(it) })
            prefetch(e.project?.createdBy?.avatarUrl?.let { avatarUrl(it) })
        }
    }

    private companion object { const val MAX_ENCODED = 48L * 1024 * 1024; const val MAX_DECODED_SIDE = 1600; const val MAX_DECODED_BYTES = 72L * 1024 * 1024 }
}

/** Bitmaps already shown, read synchronously on the UI thread: a list item that scrolls back in has its image on its first frame instead of blinking blank. */
private val shown = LinkedHashMap<String, ImageBitmap>()
private var shownBytes = 0L
private var shownMaxBytes = 48L * 1024 * 1024
private fun ImageBitmap.byteSize() = width.toLong() * height * 4

/** Width / height of every image loaded so far: a list item that scrolls back in reserves its space before the bitmap is ready, so nothing jumps. */
private val aspects = HashMap<String, Float>()
fun knownAspect(url: String): Float? = aspects[url]
private fun noteAspect(url: String, bmp: ImageBitmap) { aspects[url] = bmp.width.toFloat() / bmp.height.coerceAtLeast(1) }

@Composable
fun rememberImage(loader: ImageLoader, url: String?): ImageBitmap? {
    val v by produceState<ImageBitmap?>(url?.let { shown[it] }, url) {
        if (url == null) { value = null; return@produceState }
        shown[url]?.let { value = it; return@produceState }
        val bmp = loader.load(url)
        if (bmp != null) {
            shown.remove(url)?.let { shownBytes -= it.byteSize() }
            shown[url] = bmp; shownBytes += bmp.byteSize()
            while (shownBytes > shownMaxBytes && shown.size > 1) { val k = shown.keys.first(); shownBytes -= shown.remove(k)!!.byteSize() }
        }
        value = bmp
    }
    return v
}


/** Camera-sized originals (comment and post attachments load at full size) are shrunk to [max] on the long side before they are cached, so a few big photos can't fill memory or stall scrolling. */
private fun ImageBitmap.cappedTo(max: Int): ImageBitmap {
    val longest = maxOf(width, height)
    if (longest <= max) return this
    val scale = max.toFloat() / longest
    val w = (width * scale).toInt().coerceAtLeast(1); val h = (height * scale).toInt().coerceAtLeast(1)
    val out = ImageBitmap(w, h)
    androidx.compose.ui.graphics.Canvas(out).drawImageRect(
        this, androidx.compose.ui.unit.IntOffset.Zero, androidx.compose.ui.unit.IntSize(width, height),
        androidx.compose.ui.unit.IntOffset.Zero, androidx.compose.ui.unit.IntSize(w, h),
        androidx.compose.ui.graphics.Paint().apply { filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium },
    )
    return out
}
