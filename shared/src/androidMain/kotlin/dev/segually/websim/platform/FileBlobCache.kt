package dev.segually.websim.platform

import dev.segually.websim.platform.BlobCache
import java.io.File

/** Files in [dir], oldest-touched removed once the folder passes [maxBytes]. */
class FileBlobCache(private val dir: File, private val maxBytes: Long = 256L * 1024 * 1024) : BlobCache {
    init { dir.mkdirs() }
    private var written = 0L
    override fun get(key: String): ByteArray? = runCatching { File(dir, key).takeIf { it.isFile }?.also { it.setLastModified(System.currentTimeMillis()) }?.readBytes() }.getOrNull()
    override fun put(key: String, bytes: ByteArray) {
        runCatching {
            val tmp = File(dir, "$key.tmp"); tmp.writeBytes(bytes); tmp.renameTo(File(dir, key))
            written += bytes.size
            if (written > 8L * 1024 * 1024) { written = 0; trim() }
        }
    }
    private fun trim() {
        val files = dir.listFiles()?.filter { it.isFile } ?: return
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        for (f in files.sortedBy { it.lastModified() }) { if (total <= maxBytes * 3 / 4) break; total -= f.length(); f.delete() }
    }
}
