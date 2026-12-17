package dev.segually.websim.desktop.harness

import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** What an agent asked permission for (`session/request_permission`'s `toolCall`): a shell command, or an operation on files. */
class ToolCall(val id: String?, val title: String, val kind: String?, val command: String?, val paths: List<String>) {
    val isExecute get() = kind == "execute" || command != null

    companion object {
        private fun str(e: JsonElement?) = (e as? JsonPrimitive)?.contentOrNull

        fun from(tc: JsonObject?): ToolCall {
            val raw = tc?.get("rawInput") as? JsonObject
            val command = listOf("command", "cmd", "script").firstNotNullOfOrNull { k ->
                when (val v = raw?.get(k)) { is JsonArray -> v.joinToString(" ") { str(it) ?: "" }; else -> str(v) }
            }?.takeIf { it.isNotBlank() }
            val paths = buildList {
                (tc?.get("locations") as? JsonArray)?.forEach { l -> str((l as? JsonObject)?.get("path"))?.let { add(it) } }
                listOf("filePath", "filepath", "file_path", "path", "file").forEach { k -> str(raw?.get(k))?.let { add(it) } }
                (tc?.get("content") as? JsonArray)?.forEach { c -> (c as? JsonObject)?.takeIf { str(it["type"]) == "diff" }?.let { d -> str(d["path"])?.let { add(it) } } }
            }.distinct()
            return ToolCall(str(tc?.get("toolCallId")), str(tc?.get("title")) ?: command ?: "Tool call", str(tc?.get("kind")), command, paths)
        }
    }
}

class Verdict(val safe: Boolean, val reason: String? = null)

/**
 * Auto mode's pattern check: which tool calls look harmless enough to run without asking. It is deliberately conservative: only commands
 * on a short list of read/edit tools, with every path inside the project, and nothing it can't read (substitutions, nested shells), are
 * "safe"; everything else is asked about, with the pattern that tripped it as the reason.
 */
object Classifier {
    private val SAFE = setOf(
        "ls", "dir", "cat", "type", "head", "tail", "wc", "sort", "uniq", "grep", "egrep", "fgrep", "rg", "find", "echo", "printf", "pwd", "cd", "true", "false",
        "test", "[", "diff", "cmp", "stat", "file", "tree", "basename", "dirname", "realpath", "readlink", "which", "where", "date", "cut", "tr", "awk", "sed",
        "mkdir", "touch", "cp", "mv", "rm", "tee", "jq", "sleep", "seq", "expr", "md5sum", "sha1sum", "sha256sum", "od", "xxd", "column", "nl", "tac", "rev",
        "fold", "paste", "comm", "join",
    )
    private val DANGER = mapOf(
        "sudo" to "runs with elevated rights", "su" to "runs with elevated rights", "doas" to "runs with elevated rights",
        "dd" to "writes to disks", "mkfs" to "formats disks", "fdisk" to "changes disk partitions", "parted" to "changes disk partitions",
        "shutdown" to "shuts the computer down", "reboot" to "restarts the computer", "halt" to "shuts the computer down", "poweroff" to "shuts the computer down",
        "kill" to "stops processes", "killall" to "stops processes", "pkill" to "stops processes", "taskkill" to "stops processes",
        "curl" to "uses the network", "wget" to "uses the network", "ssh" to "uses the network", "scp" to "uses the network", "rsync" to "uses the network",
        "nc" to "uses the network", "ncat" to "uses the network", "telnet" to "uses the network", "ftp" to "uses the network",
        "apt" to "installs system packages", "apt-get" to "installs system packages", "pacman" to "installs system packages", "yay" to "installs system packages",
        "dnf" to "installs system packages", "yum" to "installs system packages", "zypper" to "installs system packages", "brew" to "installs system packages",
        "winget" to "installs system packages", "choco" to "installs system packages", "scoop" to "installs system packages", "snap" to "installs system packages",
        "flatpak" to "installs system packages",
        "systemctl" to "changes system services", "service" to "changes system services", "mount" to "changes mounts", "umount" to "changes mounts",
        "crontab" to "changes scheduled jobs", "docker" to "controls containers", "podman" to "controls containers",
        "eval" to "runs text as a command", "source" to "runs another script", "." to "runs another script", "exec" to "replaces the shell",
        "bash" to "runs a nested shell", "sh" to "runs a nested shell", "zsh" to "runs a nested shell", "fish" to "runs a nested shell", "dash" to "runs a nested shell",
        "cmd" to "runs a nested shell", "powershell" to "runs a nested shell", "pwsh" to "runs a nested shell",
        "chown" to "changes file owners", "chmod" to "changes file permissions", "format" to "formats disks", "reg" to "edits the registry",
    )
    private val GIT_READ = setOf(
        "status", "log", "diff", "show", "ls-files", "blame", "grep", "rev-parse", "rev-list", "describe", "cat-file", "ls-tree", "shortlog", "show-ref",
        "name-rev", "diff-tree", "diff-files", "diff-index", "merge-base", "for-each-ref", "restore", "version", "help",
    )
    private val OK_PATHS = setOf("/dev/null", "/dev/stdout", "/dev/stderr", "NUL", "nul")

    class Parsed(val segments: List<List<String>>, val redirects: List<String>, val opaque: String?)

    /** Splits a shell line into commands (on `;` `&` `|` and newlines) of tokens, honouring quotes; notes `>` targets and substitutions. */
    fun parse(command: String): Parsed {
        val segments = mutableListOf<MutableList<String>>(mutableListOf())
        val redirects = mutableListOf<String>()
        var opaque: String? = null
        val cur = StringBuilder(); var have = false
        var quote = '\u0000'; var redirectNext = false
        fun flush() {
            if (!have) return
            val t = cur.toString()
            if (redirectNext) { redirects += t; redirectNext = false } else segments.last() += t
            cur.setLength(0); have = false
        }
        var i = 0
        while (i < command.length) {
            val ch = command[i]
            when {
                quote == '\'' -> if (ch == '\'') quote = '\u0000' else { cur.append(ch); have = true }
                quote == '"' -> when {
                    ch == '"' -> quote = '\u0000'
                    ch == '`' || (ch == '$' && command.getOrNull(i + 1).let { it == '(' || it == '{' }) -> { opaque = "uses a command or variable substitution"; cur.append(ch); have = true }
                    ch == '\\' && i + 1 < command.length -> { cur.append(command[++i]); have = true }
                    else -> { cur.append(ch); have = true }
                }
                ch == '\'' || ch == '"' -> { quote = ch; have = true }
                ch == '`' || (ch == '$' && command.getOrNull(i + 1).let { it == '(' || it == '{' }) -> { opaque = "uses a command or variable substitution"; cur.append(ch); have = true }
                ch == '\\' && i + 1 < command.length -> { cur.append(command[++i]); have = true }
                ch == ';' || ch == '&' || ch == '|' || ch == '\n' -> { flush(); redirectNext = false; if (segments.last().isNotEmpty()) segments.add(mutableListOf()) }
                ch == '>' -> { flush(); if (command.getOrNull(i + 1) == '>') i++; redirectNext = true }
                ch == '<' -> flush()
                ch == ' ' || ch == '\t' || ch == '\r' -> flush()
                else -> { cur.append(ch); have = true }
            }
            i++
        }
        flush()
        if (quote != '\u0000') opaque = opaque ?: "has an unterminated quote"
        return Parsed(segments.filter { it.isNotEmpty() }, redirects, opaque)
    }

    /** The executable name of each command in [command]: `git status && ls` → git, ls. */
    fun executables(command: String): List<String> = parse(command).segments.mapNotNull { seg -> exeAndArgs(seg)?.first }.distinct()

    private fun exeAndArgs(seg: List<String>): Pair<String, List<String>>? {
        val rest = seg.dropWhile { Regex("^[A-Za-z_][A-Za-z0-9_]*=").containsMatchIn(it) }
        val first = rest.firstOrNull() ?: return null
        val name = first.substringAfterLast('/').substringAfterLast('\\').lowercase().removeSuffix(".exe").removeSuffix(".cmd").removeSuffix(".bat")
        return name to rest.drop(1)
    }

    private fun outside(arg: String, root: File): Boolean {
        val a = arg.substringAfter('=', arg).let { if (arg.startsWith("-") && arg.contains('=')) it else arg }
        if (a.isEmpty() || (a.startsWith("-") && !a.contains('/') && !a.contains('\\'))) return false
        if (a in OK_PATHS || a.startsWith("&")) return false
        val abs = a.startsWith("/") || a.startsWith("~") || a.startsWith("\\") || Regex("^[A-Za-z]:[\\\\/]").containsMatchIn(a)
        if (abs) return !runCatching { File(a).canonicalPath.startsWith(root.canonicalPath + File.separator) || File(a).canonicalPath == root.canonicalPath }.getOrDefault(false) || a.startsWith("~")
        return a == ".." || a.startsWith("../") || a.startsWith("..\\") || a.contains("/../") || a.contains("\\..\\") || a.endsWith("/..")
    }

    fun check(tc: ToolCall, root: File): Verdict {
        if (tc.isExecute && tc.command != null) return checkCommand(tc.command, root)
        tc.paths.firstOrNull { outside(it, root) }?.let { return Verdict(false, "touches a path outside the project: $it") }
        tc.paths.firstOrNull { p -> p.replace('\\', '/').split('/').contains(".git") }?.let { return Verdict(false, "changes the project's git repository") }
        return when (tc.kind) {
            "read", "search", "think", "edit", "delete", "move" -> Verdict(true)
            "fetch" -> Verdict(false, "makes a network request")
            else -> Verdict(false, "isn't a kind of tool that is allowed automatically")
        }
    }

    fun checkCommand(command: String, root: File): Verdict {
        val p = parse(command)
        p.opaque?.let { return Verdict(false, it) }
        if (p.segments.isEmpty()) return Verdict(false, "is empty")
        for (seg in p.segments) {
            val (exe, args) = exeAndArgs(seg) ?: continue
            DANGER[exe]?.let { return Verdict(false, "`$exe` $it") }
            if (exe.startsWith("mkfs")) return Verdict(false, "`$exe` formats disks")
            when (exe) {
                "git" -> gitVerdict(args, root)?.let { return it }
                "find" -> if (args.any { it in setOf("-delete", "-exec", "-execdir", "-ok", "-okdir") }) return Verdict(false, "`find` can run commands or delete files")
                "rm" -> if (args.any { it.startsWith("-") && (it.contains('r') || it.contains('R')) } && args.any { it in setOf(".", "./", "*", "./*", "..") }) return Verdict(false, "`rm -r` would remove everything in the project")
                !in SAFE -> return Verdict(false, "`$exe` isn't on the list of commands treated as safe")
            }
            args.firstOrNull { outside(it, root) }?.let { return Verdict(false, "touches a path outside the project: $it") }
        }
        p.redirects.firstOrNull { outside(it, root) }?.let { return Verdict(false, "writes outside the project: $it") }
        return Verdict(true)
    }

    private fun gitVerdict(args: List<String>, root: File): Verdict? {
        var i = 0
        while (i < args.size) {
            val a = args[i]
            when {
                a == "-C" -> { args.getOrNull(i + 1)?.let { if (outside(it, root)) return Verdict(false, "`git -C` points outside the project: $it") }; i += 2 }
                a == "-c" -> i += 2
                a.startsWith("-") -> i++
                else -> break
            }
        }
        val sub = args.getOrNull(i) ?: return null
        if (sub in GIT_READ) return null
        return Verdict(false, "`git $sub` changes history or the repository; the harness commits and saves automatically at the end of every turn")
    }
}

/** The `x *` choices kept across sessions (executables, and kinds of file operations), in a small JSON file. */
class PermissionPolicy(private val file: File?) {
    private val executables = sortedSetOf<String>()
    private val kinds = sortedSetOf<String>()

    init {
        runCatching {
            val o = Json.parseToJsonElement(file!!.readText()).jsonObject
            o["executables"]?.jsonArray?.forEach { (it as? JsonPrimitive)?.contentOrNull?.let(executables::add) }
            o["kinds"]?.jsonArray?.forEach { (it as? JsonPrimitive)?.contentOrNull?.let(kinds::add) }
        }
    }

    /** Whether an earlier "always allow" already covers [tc]: every executable of a command, or the kind of an operation inside the project. */
    @Synchronized fun allowed(tc: ToolCall, root: File): Boolean {
        if (tc.isExecute) {
            val command = tc.command ?: return false
            if (Classifier.parse(command).opaque != null) return false
            val exes = Classifier.executables(command)
            return exes.isNotEmpty() && exes.all { it in executables }
        }
        return tc.kind in kinds && Classifier.check(tc, root).let { it.safe || tc.kind == "fetch" }
    }

    /** What "always allow" would cover, for the button; null when it can't be offered (a command that can't be read, a path outside the project). */
    fun label(tc: ToolCall, root: File): String? {
        if (tc.isExecute) {
            val command = tc.command ?: return null
            if (Classifier.parse(command).opaque != null) return null
            return Classifier.executables(command).takeIf { it.isNotEmpty() }?.joinToString(", ") { "$it *" }
        }
        if (tc.kind !in ALWAYS_KINDS) return null
        if (tc.kind != "fetch" && !Classifier.check(tc, root).safe) return null
        return KIND_LABEL[tc.kind]
    }

    @Synchronized fun remember(tc: ToolCall) {
        if (tc.isExecute) tc.command?.let { executables += Classifier.executables(it) } else tc.kind?.let { kinds += it }
        file?.let { f -> runCatching {
            f.parentFile?.mkdirs()
            f.writeText(buildJsonObject {
                put("executables", buildJsonArray { executables.forEach { add(JsonPrimitive(it)) } })
                put("kinds", buildJsonArray { kinds.forEach { add(JsonPrimitive(it)) } })
            }.toString())
        } }
    }

    companion object {
        private val ALWAYS_KINDS = setOf("edit", "delete", "move", "fetch", "read", "search")
        private val KIND_LABEL = mapOf("edit" to "edits in the project", "delete" to "deletes in the project", "move" to "moves in the project", "fetch" to "web fetches", "read" to "reads", "search" to "searches")
    }
}

enum class PermissionMode { ASK, AUTO, SKIP;
    companion object { fun parse(s: String?) = when (s) { "auto" -> AUTO; "skip" -> SKIP; else -> ASK } }
}

/**
 * Decides each tool call the agent asks about: allowed outright in "skip" mode, when an earlier "always allow" covers it, or (in "auto"
 * mode) when the pattern check finds it safe; otherwise the app is asked (`permission_request`) and the agent waits for the answer.
 * A request nobody can answer yet (no app connected) is kept and sent again when one connects.
 */
class PermissionGate(private val policy: PermissionPolicy, private val root: File, private val send: suspend (JsonObject) -> Unit) {
    @Volatile var mode = PermissionMode.ASK

    private class Pending(val frame: JsonObject, val answer: CompletableDeferred<String>)
    private val pending = ConcurrentHashMap<String, Pending>()
    private var next = 0

    /** "once" (allow this call) or "deny" / "cancelled". */
    suspend fun decide(tc: ToolCall): String {
        if (mode == PermissionMode.SKIP) return "once"
        if (policy.allowed(tc, root)) return "once"
        val verdict = Classifier.check(tc, root)
        if (mode == PermissionMode.AUTO && verdict.safe) return "once"
        val id = "perm-${next++}"
        val frame = buildJsonObject {
            put("websim", "permission_request"); put("requestId", id)
            put("title", tc.title); put("kind", tc.kind)
            tc.command?.let { put("command", it) }
            tc.paths.firstOrNull()?.let { put("path", it) }
            put("risky", !verdict.safe)
            if (!verdict.safe) verdict.reason?.let { put("reason", "Flagged: this $it.") }
            policy.label(tc, root)?.let { put("alwaysLabel", it) }
        }
        val p = Pending(frame, CompletableDeferred())
        pending[id] = p
        send(frame)
        val decision = try { p.answer.await() } finally { pending.remove(id) }
        return when (decision) {
            "always" -> { policy.remember(tc); "once" }
            "auto" -> { mode = PermissionMode.AUTO; "once" }
            "once" -> "once"
            else -> decision
        }
    }

    fun respond(requestId: String, decision: String) { pending[requestId]?.answer?.complete(decision) }

    /** A client connected: whatever is still waiting is asked again. */
    suspend fun resend() { pending.values.toList().forEach { send(it.frame) } }

    /** The turn was cancelled: nothing is waiting any more. */
    suspend fun cancelAll() {
        val ids = pending.keys.toList()
        ids.forEach { id -> pending[id]?.answer?.complete("cancelled"); send(buildJsonObject { put("websim", "permission_resolved"); put("requestId", id) }) }
    }
}
