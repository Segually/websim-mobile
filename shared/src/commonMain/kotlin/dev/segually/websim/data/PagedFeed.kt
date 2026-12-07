package dev.segually.websim.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/** First pages of feeds seen this run, so a revisited tab paints at once while it refreshes (stale-while-revalidate). Least recently stored goes first. */
object FeedCache {
    private val pages = LinkedHashMap<String, ProjectPage>()
    fun get(key: String): ProjectPage? = pages[key]
    fun put(key: String, page: ProjectPage) { pages.remove(key); pages[key] = page; while (pages.size > 24) pages.remove(pages.keys.first()) }
    fun clear() = pages.clear()
}

/**
 * A growing list of project cards loaded page by page; [fetch] gets the cursor of the next page (null = first).
 * With a [cacheKey] the first page is remembered: the next feed with that key shows it immediately and swaps in the fresh one.
 */
class PagedFeed(private val scope: CoroutineScope, private val cacheKey: String? = null, private val fetch: suspend (String?) -> ProjectPage) {
    var items by mutableStateOf<List<ProjectEntry>>(emptyList()); private set
    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var hasMore by mutableStateOf(true); private set
    private var next: String? = null
    private var job: Job? = null
    /** The page after the one on screen, fetched ahead (with its images) so scrolling doesn't wait. */
    private var ahead: Deferred<ProjectPage?>? = null

    fun loadMore() {
        if (loading || !hasMore) return
        loading = true; error = null
        val first = next == null && items.isEmpty()
        val stale = if (first && cacheKey != null) FeedCache.get(cacheKey) else null
        if (stale != null) { items = stale.items; next = stale.next; hasMore = stale.next != null }
        job = scope.launch {
            try {
                val page = if (stale != null) fetch(null) else ahead?.let { a -> ahead = null; a.await() } ?: fetch(next)
                Prefetch.projects?.invoke(page.items)
                if (first && cacheKey != null) FeedCache.put(cacheKey, page)
                if (stale != null) items = emptyList()
                val seen = items.mapNotNull { it.project?.id }.toHashSet()
                items = items + page.items.filter { it.project?.id !in seen }
                next = page.next
                hasMore = page.next != null
                val upcoming = page.next
                if (upcoming != null) ahead = scope.async { runCatching { fetch(upcoming) }.getOrNull()?.also { Prefetch.projects?.invoke(it.items) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                error = e.message ?: "Couldn't load."
            } finally {
                loading = false
            }
        }
    }

    fun refresh() {
        job?.cancel(); ahead?.cancel(); ahead = null
        items = emptyList(); next = null; hasMore = true; loading = false; error = null
        loadMore()
    }
}
