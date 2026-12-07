package dev.segually.websim.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The pieces the screens share: API access, the image cache and the notification count. */
class AppServices(val api: WebsimApi, val images: ImageLoader) {
    var unread by mutableIntStateOf(0)
        private set

    var toast by mutableStateOf<String?>(null)
        private set

    fun showToast(message: String) { toast = message }
    fun dismissToast(message: String) { if (toast == message) toast = null }

    var emoji by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    suspend fun loadEmoji() {
        if (emoji.isEmpty()) runCatching { api.emojiGlyphs() }.onSuccess { emoji = it }
    }

    suspend fun refreshUnread() {
        runCatching { api.notifications().meta.unreadCount }.onSuccess { unread = it }
    }

    /** The site shows nothing at 0 and "99+" past 99. */
    val unreadLabel: String? get() = if (unread <= 0) null else if (unread > 99) "99+" else unread.toString()
}
