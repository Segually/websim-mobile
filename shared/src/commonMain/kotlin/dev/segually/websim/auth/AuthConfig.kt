package dev.segually.websim.auth

/**
 * Values the site itself ships to every browser (window.ENV in the page HTML).
 * The publishable key is public by design; it is not a secret.
 */
object AuthConfig {
    const val SUPABASE_URL = "https://hello.websim.com"
    const val SUPABASE_KEY = "sb_publishable_Psom5r5hvV9Glvzv4s3oOQ_2b_HevU-"
    const val API_ORIGIN = "https://websim.com"

    /**
     * The same callback the website itself uses (so it is on the Supabase allowlist). The in-app
     * sign-in WebView intercepts navigation to it and takes the `code` before the page loads.
     */
    const val REDIRECT_URI = "https://websim.com/auth/callback?next=https%3A%2F%2Fwebsim.com%2F"

    /** Refresh this many seconds before the access token expires. */
    const val REFRESH_MARGIN_SECONDS = 90L
}
