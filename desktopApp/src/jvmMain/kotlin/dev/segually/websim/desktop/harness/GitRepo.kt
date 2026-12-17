package dev.segually.websim.desktop.harness

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/**
 * The workspace as a git repository, through the `git` command: one commit per websim revision (tagged `v<N>`), built with plumbing
 * straight from the revision's file list so no file is read from the folder or downloaded twice, and the `workspace` branch at the
 * revision the folder started from. The agent only reads it (log, diff, show, restore); the harness makes the commit that
 * records a turn, and anything the agent commits is squashed away.
 */
class GitRepo private constructor(private val dir: File) {
    private class Result(val code: Int, val out: ByteArray, val err: String)

    private fun exec(args: List<String>, stdin: ByteArray? = null, env: Map<String, String> = emptyMap()): Result {
        val pb = ProcessBuilder(listOf("git") + args).directory(dir)
        pb.environment().apply {
            put("LC_ALL", "C"); put("GIT_TERMINAL_PROMPT", "0"); put("GIT_CONFIG_NOSYSTEM", "1")
            put("GIT_CONFIG_GLOBAL", if (System.getProperty("os.name").lowercase().contains("win")) "NUL" else "/dev/null")
            putAll(env)
        }
        val p = pb.start()
        val out = ByteArrayOutputStream(); val err = ByteArrayOutputStream()
        val readers = listOf(thread(isDaemon = true) { p.inputStream.copyTo(out) }, thread(isDaemon = true) { p.errorStream.copyTo(err) })
        if (stdin != null) thread(isDaemon = true) { runCatching { p.outputStream.use { it.write(stdin) } } } else p.outputStream.close()
        val code = p.waitFor()
        readers.forEach { it.join() }
        return Result(code, out.toByteArray(), err.toString(Charsets.UTF_8))
    }

    private fun run(vararg args: String, stdin: ByteArray? = null, env: Map<String, String> = emptyMap()): String {
        val r = exec(args.toList(), stdin, env)
        if (r.code != 0) error("git ${args.first()} failed: ${r.err.trim().take(300)}")
        return r.out.toString(Charsets.UTF_8).trim()
    }

    private fun tryRun(vararg args: String): String? = exec(args.toList()).takeIf { it.code == 0 }?.out?.toString(Charsets.UTF_8)?.trim()?.takeIf { it.isNotEmpty() }

    private val io = Dispatchers.IO

    /** `refs/tags/v<N>` → commit, for every revision that has one. */
    suspend fun tags(): Map<Int, String> = withContext(io) {
        val out = tryRun("for-each-ref", "--format=%(refname:short) %(objectname)", "refs/tags") ?: return@withContext emptyMap()
        out.lines().mapNotNull { l -> val (n, sha) = l.split(' ').takeIf { it.size == 2 } ?: return@mapNotNull null; n.removePrefix("v").toIntOrNull()?.let { it to sha } }.toMap()
    }

    suspend fun setTag(version: Int, commit: String) = withContext(io) { run("update-ref", "refs/tags/v$version", commit); Unit }

    /** Writes [files] (cached blob contents) into the object database; their blob ids in the same order. */
    suspend fun hashObjects(files: List<File>): List<String> = withContext(io) {
        if (files.isEmpty()) return@withContext emptyList()
        val out = run("hash-object", "-w", "--stdin-paths", stdin = files.joinToString("\n") { it.absolutePath }.toByteArray())
        out.lines().also { check(it.size == files.size) { "git hash-object answered ${it.size} ids for ${files.size} files" } }
    }

    /** A commit whose tree is [entries] (path → blob id), on top of [parent]; built in a scratch index so the real one isn't touched. */
    suspend fun commitTree(parent: String?, entries: Map<String, String>, message: String): String = withContext(io) {
        val index = File(dir, ".git/websim-index-${System.nanoTime()}")
        try {
            val env = mapOf("GIT_INDEX_FILE" to index.absolutePath)
            if (entries.isNotEmpty()) {
                val input = StringBuilder()
                entries.forEach { (path, sha) -> input.append("100644 ").append(sha).append(" 0\t").append(path).append('\u0000') }
                val r = exec(listOf("update-index", "--add", "-z", "--index-info"), input.toString().toByteArray(), env)
                if (r.code != 0) error("git update-index failed: ${r.err.trim().take(300)}")
            }
            val tree = exec(listOf("write-tree"), env = env).let { if (it.code != 0) error("git write-tree failed: ${it.err.trim().take(300)}"); it.out.toString(Charsets.UTF_8).trim() }
            commit(tree, parent, message)
        } finally { index.delete() }
    }

    private fun commit(tree: String, parent: String?, message: String): String {
        val args = buildList { add("commit-tree"); add(tree); if (parent != null) { add("-p"); add(parent) }; add("-m"); add(message.ifBlank { "Update" }) }
        return run(*args.toTypedArray(), env = IDENTITY)
    }

    /** Commits the folder as it is (honouring the repository's exclude list): the turn that just ended. */
    suspend fun commitWorkingTree(parent: String?, message: String): String = withContext(io) {
        run("add", "-A", "--", ".")
        commit(run("write-tree"), parent, message)
    }

    /** Points `HEAD`, the `workspace` branch and the index at [commit]; the folder isn't touched (it already holds those files). */
    suspend fun moveHead(commit: String) = withContext(io) {
        run("symbolic-ref", "HEAD", "refs/heads/workspace")
        run("update-ref", "refs/heads/workspace", commit)
        run("read-tree", commit)
        Unit
    }

    suspend fun head(): String? = withContext(io) { tryRun("rev-parse", "-q", "--verify", "HEAD") }
    suspend fun headRef(): String? = withContext(io) { tryRun("symbolic-ref", "-q", "HEAD") }

    /** The agent isn't to commit or switch branches; if it did, the history is put back at [expected] (its changes stay in the folder). True if it had to. */
    suspend fun squashAgentCommits(expected: String): Boolean {
        if (headRef() == "refs/heads/workspace" && head() == expected) return false
        moveHead(expected)
        return true
    }

    /** What the agent's git needs to be quiet about: our excludes, no line-ending rewriting, no background gc. */
    suspend fun configure(extraExcludes: List<String>) = withContext(io) {
        for ((k, v) in listOf("core.autocrlf" to "false", "core.fileMode" to "false", "gc.auto" to "0", "commit.gpgsign" to "false", "user.name" to "Agent", "user.email" to "agent@localhost", "core.quotepath" to "false"))
            run("config", k, v)
        val exclude = File(dir, ".git/info/exclude").apply { parentFile.mkdirs() }
        exclude.writeText((listOf(".websim/", ".opencode/", "node_modules/", ".DS_Store", "Thumbs.db") + extraExcludes).joinToString("\n") + "\n")
    }

    companion object {
        private val IDENTITY = mapOf(
            "GIT_AUTHOR_NAME" to "Websim", "GIT_AUTHOR_EMAIL" to "revisions@localhost",
            "GIT_COMMITTER_NAME" to "Websim", "GIT_COMMITTER_EMAIL" to "revisions@localhost",
        )
        private val available by lazy { runCatching { ProcessBuilder("git", "--version").redirectErrorStream(true).start().let { it.inputStream.readBytes(); it.waitFor() == 0 } }.getOrDefault(false) }

        /** The repository in [dir] (created when missing); null when `git` isn't installed. */
        suspend fun open(dir: File): GitRepo? = withContext(Dispatchers.IO) {
            if (!available) return@withContext null
            val repo = GitRepo(dir)
            if (!File(dir, ".git").exists()) repo.run("init", "-q")
            repo.run("symbolic-ref", "HEAD", "refs/heads/workspace")
            repo
        }
    }
}

/** Downloaded files by their `bucket_key` (content-addressed on websim's side), so a file that didn't change is never fetched twice, and the git blob each became. */
class BlobCache(private val dir: File) {
    private val shas = ConcurrentHashMap<String, String>()
    private val index = File(dir, "shas.tsv")

    init {
        dir.mkdirs()
        runCatching { index.forEachLine { l -> l.split('\t').takeIf { it.size == 2 }?.let { shas[it[0]] = it[1] } } }
    }

    private fun name(key: String) = Workspace.sha256(key.toByteArray())
    fun file(key: String) = File(dir, name(key))
    fun has(key: String) = file(key).isFile
    fun read(key: String): ByteArray? = file(key).takeIf { it.isFile }?.readBytes()
    fun write(key: String, bytes: ByteArray) {
        val f = file(key)
        val tmp = File(dir, f.name + ".part"); tmp.writeBytes(bytes); tmp.renameTo(f)
    }
    fun blob(key: String): String? = shas[key]
    @Synchronized fun setBlob(key: String, sha: String) { if (shas.put(key, sha) != sha) index.appendText("$key\t$sha\n") }
}
