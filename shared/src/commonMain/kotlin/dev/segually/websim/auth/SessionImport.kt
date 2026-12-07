package dev.segually.websim.auth

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import io.ktor.http.decodeURLPart
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Reads a Supabase session out of what a browser holds after signing in on websim.com, for hosts that can't run the
 * login pages (the Linux desktop build). Accepts the session JSON itself, the `sb-…-auth-token` cookie value
 * (`base64-` + url-safe base64 of that JSON), or a pasted cookie header where that value is split into `.0`, `.1`
 * chunks (the cookie's format was checked, without printing its values).
 */
object SessionImport {
    private val json = Json { ignoreUnknownKeys = true }

    @OptIn(ExperimentalEncodingApi::class)
    fun parse(input: String): Session? {
        var text = input.trim().trim('"')
        if (text.isEmpty()) return null
        // A cookie header (or several lines of `name=value`): take the auth-token chunks in order.
        val pairs = text.split(';', '\n').map { it.trim() }.filter { '=' in it }.map { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
        val chunks = pairs.filter { it.first.startsWith("sb-") && "auth-token" in it.first }
        if (chunks.isNotEmpty()) text = chunks.sortedBy { it.first.substringAfterLast('.', "0").toIntOrNull() ?: 0 }.joinToString("") { it.second }
        if ('%' in text) text = runCatching { text.decodeURLPart() }.getOrDefault(text)
        if (text.startsWith("base64-")) {
            val b64 = text.removePrefix("base64-").trimEnd('=')
            text = runCatching { Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(b64).decodeToString() }.getOrNull() ?: return null
        }
        val o = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        fun s(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
        val access = s("access_token") ?: return null
        val refresh = s("refresh_token") ?: return null
        val user = o["user"] as? JsonObject
        return Session(
            accessToken = access,
            refreshToken = refresh,
            expiresAt = (o["expires_at"] as? JsonPrimitive)?.longOrNull ?: 0L, // 0 makes the app refresh right away
            userId = (user?.get("id") as? JsonPrimitive)?.contentOrNull ?: "",
            email = (user?.get("email") as? JsonPrimitive)?.contentOrNull,
        )
    }
}
