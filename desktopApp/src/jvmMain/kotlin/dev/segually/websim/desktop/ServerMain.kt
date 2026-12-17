package dev.segually.websim.desktop

import dev.segually.websim.data.DevSettings
import dev.segually.websim.desktop.harness.LocalHarness
import dev.segually.websim.desktop.harness.RemoteServer
import java.io.File
import java.security.SecureRandom

/**
 * `websim --serve`: the local agent harness without the app, for another device to use (see [RemoteServer]).
 *
 *     --host <addr>      interface to listen on (default 127.0.0.1; use 0.0.0.0 to reach it from other machines, or put a tunnel in front)
 *     --port <n>         default 8787
 *     --token <secret>   the credential; default $WEBSIM_SERVER_TOKEN, else one generated once and kept in the data folder
 *     --agent <command>  the ACP agent's command (default "opencode acp")
 *     --env NAME=value   an environment variable for the agent (repeatable; the server's own environment is passed on too)
 *     --data-dir <dir>   where workspaces and caches live
 */
internal fun runServer(args: Array<String>) {
    fun opt(name: String) = args.indexOf(name).takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }
    val dataDir = opt("--data-dir")?.let { File(it) } ?: LocalHarness.defaultDataDir()
    dataDir.mkdirs()
    val token = opt("--token") ?: System.getenv("WEBSIM_SERVER_TOKEN")?.takeIf { it.isNotBlank() } ?: File(dataDir, "server-token").let { f ->
        f.takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() } ?: ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }.also { t ->
            f.writeText(t)
            runCatching { java.nio.file.Files.setPosixFilePermissions(f.toPath(), java.nio.file.attribute.PosixFilePermissions.fromString("rw-------")) }
        }
    }
    opt("--agent")?.let { DevSettings.changeLocalAgentCommand(it) }
    DevSettings.changeLocalAgentEnv(args.indices.filter { args[it] == "--env" }.mapNotNull { args.getOrNull(it + 1) }.joinToString("\n"))
    val host = opt("--host") ?: "127.0.0.1"
    val server = RemoteServer(dataDir, token, host, opt("--port")?.toIntOrNull() ?: 8787)
    kotlinx.coroutines.runBlocking { server.start() }
    Runtime.getRuntime().addShutdownHook(Thread { runCatching { server.shutdown() } })
    println("websim agent server listening on http://$host:${server.boundPort}")
    println("token: $token")
    println("In the app: Developer settings → Remote agent server → URL (this address, or your tunnel's) and the token above.")
    Thread.currentThread().join()
}
