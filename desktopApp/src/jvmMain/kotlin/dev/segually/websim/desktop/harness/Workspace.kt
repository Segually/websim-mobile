package dev.segually.websim.desktop.harness

import java.io.File
import java.security.MessageDigest

/** One file of the workspace: its content hash and size (the baseline a save is compared against). */
class FileInfo(val hash: String, val size: Long, val mtime: Long)

/**
 * The folder the local agent works in: a project's files, laid out as the revision has them. Everything the harness adds for the agent
 * (`AGENTS.md`, `.websim/`) and everything tools leave behind (`.git`, `node_modules`) stays out of what is saved to websim.
 */
class Workspace(val root: File) {
    init { root.mkdirs() }

    private fun ignored(rel: String, baseline: Set<String>): Boolean {
        val top = rel.substringBefore('/')
        if (top in SKIP_DIRS || rel.endsWith(".DS_Store") || rel.endsWith("Thumbs.db")) return true
        // AGENTS.md is ours unless the project has one of its own.
        return rel == "AGENTS.md" && rel !in baseline
    }

    /** Resolves a project path inside the workspace; null for anything that would leave it (`..`, absolute, drive prefixes). */
    fun resolve(path: String): File? {
        val clean = path.replace('\\', '/').trimStart('/')
        if (clean.isEmpty() || clean.split('/').any { it == ".." || it.isEmpty() || it == "." } || Regex("^[a-zA-Z]:").containsMatchIn(clean)) return null
        val f = File(root, clean)
        return if (f.canonicalPath.startsWith(root.canonicalPath + File.separator)) f else null
    }

    /** Every file that belongs to the project, by relative path with `/` separators. */
    fun snapshot(baseline: Set<String> = emptySet()): Map<String, FileInfo> {
        val out = sortedMapOf<String, FileInfo>()
        root.walkTopDown().onEnter { d -> d == root || d.relativeTo(root).path.replace('\\', '/').substringBefore('/') !in SKIP_DIRS }.forEach { f ->
            if (!f.isFile) return@forEach
            val rel = f.relativeTo(root).path.replace('\\', '/')
            if (ignored(rel, baseline)) return@forEach
            out[rel] = FileInfo(sha256(f.readBytes()), f.length(), f.lastModified())
        }
        return out
    }

    fun read(path: String): ByteArray? = resolve(path)?.takeIf { it.isFile }?.readBytes()

    fun write(path: String, bytes: ByteArray) {
        val f = resolve(path) ?: error("Not a path inside the project: $path")
        f.parentFile.mkdirs(); f.writeBytes(bytes)
    }

    /** Removes the project's files (not the harness's own `.websim/`, nor `.git`). */
    fun clear() {
        root.listFiles()?.forEach { if (it.name !in KEEP_ON_CLEAR) it.deleteRecursively() }
    }

    companion object {
        val SKIP_DIRS = setOf(".websim", ".git", ".opencode", "node_modules")
        private val KEEP_ON_CLEAR = setOf(".websim", ".git", ".opencode", "node_modules")

        fun sha256(b: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

        fun mime(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
            "html", "htm" -> "text/html"
            "js", "mjs" -> "text/javascript"
            "css" -> "text/css"
            "json" -> "application/json"
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "ico" -> "image/x-icon"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "ogg" -> "audio/ogg"
            "mp4" -> "video/mp4"
            "webm" -> "video/webm"
            "woff" -> "font/woff"
            "woff2" -> "font/woff2"
            "wasm" -> "application/wasm"
            "txt", "md", "ts", "tsx", "jsx", "xml", "csv", "glsl" -> "text/plain"
            else -> "application/octet-stream"
        }
    }
}
