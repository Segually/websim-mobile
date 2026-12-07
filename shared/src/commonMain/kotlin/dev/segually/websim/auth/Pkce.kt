package dev.segually.websim.auth

import dev.segually.websim.platform.PlatformServices
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** RFC 7636 PKCE helpers (S256). */
@OptIn(ExperimentalEncodingApi::class)
object Pkce {
    private val b64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    fun newVerifier(platform: PlatformServices): String = b64.encode(platform.randomBytes(64)) // 86 chars

    fun challenge(verifier: String, platform: PlatformServices): String =
        b64.encode(platform.sha256(verifier.encodeToByteArray()))
}
