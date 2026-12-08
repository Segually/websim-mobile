package dev.segually.websim.ui.screens

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import dev.segually.websim.data.AppServices
import dev.segually.websim.data.FeedTab
import dev.segually.websim.data.PagedFeed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect

/** Which feed the home screen shows: one of the tabs, or search results while a query is typed. */
class HomeFeedState(private val services: AppServices, private val scope: CoroutineScope, private val mobile: Boolean) {
    var tab by mutableIntStateOf(0); private set
    var query by mutableStateOf(""); private set
    // Declared before `feed`: build() reads it during construction.
    /** The Top chip's time range: day, week, month or all (the site defaults to month). */
    var range by mutableStateOf("month"); private set
    var feed by mutableStateOf(build(FeedTab.Hot, "")); private set
    private var applied = ""

    init {
        feed.loadMore()
        // Every other tab's first page (and its images) is fetched now, so switching chips shows it at once.
        FeedTab.entries.forEach { t ->
            if (t == FeedTab.Hot) return@forEach
            val key = "${services.me}:home:${t.name}:$mobile:$range"
            if (dev.segually.websim.data.FeedCache.get(key) == null) scope.launch {
                runCatching { services.api.feed(t, mobile, 0, range) }.onSuccess { page ->
                    dev.segually.websim.data.FeedCache.put(key, page)
                    dev.segually.websim.data.Prefetch.projects?.invoke(page.items)
                }
            }
        }
    }

    private fun build(tab: FeedTab, q: String) = PagedFeed(scope, if (q.isBlank()) "${services.me}:home:${tab.name}:$mobile:$range" else "${services.me}:search:${q.lowercase()}:$mobile") { cursor ->
        val offset = cursor?.toInt() ?: 0
        if (q.isBlank()) services.api.feed(tab, mobile, offset, range) else services.api.search(q, offset)
    }

    private fun rebuild() { feed = build(FeedTab.entries[tab], applied).also { it.loadMore() } }

    fun selectTop(r: String) { range = r; selectTab(FeedTab.Top.ordinal) }
    fun selectTab(i: Int) { tab = i; query = ""; applied = ""; rebuild() }
    fun typed(q: String) { query = q }
    fun applyQuery(q: String) { val t = q.trim(); if (t != applied) { applied = t; rebuild() } }
    val searching get() = applied.isNotBlank()
    fun retry() = feed.loadMore()
}

@Composable
fun rememberHomeFeed(services: AppServices, mobile: Boolean): HomeFeedState {
    val scope = rememberCoroutineScope()
    val state = remember(services, mobile) { HomeFeedState(services, scope, mobile) }
    LaunchedEffect(state, state.query) {
        if (state.query.isNotBlank()) delay(350)
        state.applyQuery(state.query)
    }
    return state
}

/** Loads the next page when the list scrolls within [lead] rows of its end. */
@Composable
fun LoadMoreOnEnd(listState: LazyListState, feed: PagedFeed, lead: Int = 3) {
    LaunchedEffect(listState, feed) {
        snapshotFlow {
            val info = listState.layoutInfo
            // Paired with the item count so a page that lands while the end is still in view (wide windows show many rows) triggers the next one.
            // `loading` is part of the key: a request ignored while one was in flight (e.g. the cached page showing during its refresh) must be retried once it ends.
            val near = (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - lead
            Triple(near && !feed.loading && feed.error == null, info.totalItemsCount, feed.loading)
        }.collect { (go, _, _) -> if (go) feed.loadMore() }
    }
}
