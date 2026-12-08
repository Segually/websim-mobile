package dev.segually.websim.auth

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class AuthProvider(val id: String, val label: String) {
    Google("google", "Sign in with Google"),
    Discord("discord", "Sign in with Discord"),
}

/** The Supabase session. Provider tokens (Google/Discord) are deliberately not kept. */
@Serializable
data class Session(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    /** Unix seconds at which [accessToken] expires. */
    @SerialName("expires_at") val expiresAt: Long,
    @SerialName("user_id") val userId: String = "",
    @SerialName("email") val email: String? = null,
)

/** Profile from `GET /api/v1/user`. */
data class AuthUser(val id: String, val username: String?, val email: String?, val avatarUrl: String? = null, val isAdmin: Boolean = false)

sealed interface AuthState {
    data object Loading : AuthState
    data class SignedOut(val error: String? = null, val inProgress: Boolean = false) : AuthState
    data class SignedIn(val user: AuthUser) : AuthState
}

/** Raw Supabase token endpoint response (`/auth/v1/token`). */
@Serializable
internal data class TokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_in") val expiresIn: Long = 3600,
    @SerialName("expires_at") val expiresAt: Long? = null,
    val user: SupabaseUser? = null,
)

@Serializable
internal data class SupabaseUser(val id: String = "", val email: String? = null)

@Serializable
internal data class ProfileResponse(val user: ProfileUser? = null)

@Serializable
internal data class ProfileUser(
    val id: String = "",
    val username: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("is_admin") val isAdmin: Boolean? = null,
)

@Serializable
internal data class SupabaseError(
    val error: String? = null,
    @SerialName("error_code") val errorCode: String? = null,
    @SerialName("error_description") val errorDescription: String? = null,
    val msg: String? = null,
    val message: String? = null,
)
