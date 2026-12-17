package dev.segually.websim.data

import io.ktor.http.encodeURLParameter
import io.ktor.http.encodeURLPathPart

/**
 * Builds the session for an agent server (`websim --serve`): its builder socket and the project's preview both live on the server's one
 * address, so a single tunnel carries them. Nothing is sent from here; the socket connects when the builder opens.
 */
object RemoteAgentBackend {
    /** `http(s)://host[:port]`: a bare host gets `http` for this machine and private networks, `https` for anything else (what a tunnel gives). */
    fun baseUrl(input: String): String {
        val t = input.trim().trimEnd('/')
        if (t.startsWith("http://") || t.startsWith("https://")) return t
        val host = t.substringBefore(':').substringBefore('/')
        val privateHost = host == "localhost" || host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.") || Regex("^172\\.(1[6-9]|2\\d|3[01])\\.").containsMatchIn(host) || host.endsWith(".local")
        return (if (privateHost) "http://" else "https://") + t
    }

    fun open(url: String, token: String, projectId: String, version: Int): BuilderInfo {
        val base = baseUrl(url)
        val ws = (if (base.startsWith("https://")) "wss://" else "ws://") + base.substringAfter("://")
        return BuilderInfo(
            projectId, version,
            "$ws/ws?token=${token.trim().encodeURLParameter()}&project=${projectId.encodeURLParameter()}&version=$version",
            "$base/preview/${token.trim().encodeURLPathPart()}/${projectId.encodeURLPathPart()}/",
            null, local = true, remote = true,
        )
    }
}
