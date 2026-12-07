package dev.segually.websim.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** A growing list of project cards loaded page by page; [fetch] gets the cursor of the next page (null = first). */
class PagedFeed(private val scope: CoroutineScope, private val fetch: suspend (String?) -> ProjectPage) {
    var items by mutableStateOf<List<ProjectEntry>>(emptyList()); private set
    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var hasMore by mutableStateOf(true); private set
    private var next: String? = null
    private var job: Job? = null

    fun loadMore() {
        if (loading || !hasMore) return
        loading = true; error = null
        job = scope.launch {
            try {
                val page = fetch(next)
                val seen = items.mapNotNull { it.project?.id }.toHashSet()
                items = items + page.items.filter { it.project?.id !in seen }
                next = page.next
                hasMore = page.next != null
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
        job?.cancel()
        items = emptyList(); next = null; hasMore = true; loading = false; error = null
        loadMore()
    }
}
