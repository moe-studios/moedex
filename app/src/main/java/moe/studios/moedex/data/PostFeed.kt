package moe.studios.moedex.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.studios.moedex.core.booru.BooruClient
import moe.studios.moedex.core.booru.ContentFilter
import moe.studios.moedex.core.model.Post
import java.util.concurrent.ConcurrentHashMap

/**
 * A search's results, loaded a page at a time. The grid and the viewer share one feed, so swiping
 * through posts keeps loading the same list the grid shows.
 */
class PostFeed(
    val id: String,
    val client: BooruClient,
    val query: String,
    private val pageSize: () -> Int,
    private val filter: StateFlow<ContentFilter>,
    private val scope: CoroutineScope,
) {
    data class State(
        /** The posts the filters let through. */
        val posts: List<Post> = emptyList(),
        val hiddenCount: Int = 0,
        val isLoading: Boolean = false,
        val isRefreshing: Boolean = false,
        val error: String? = null,
        val endReached: Boolean = false,
        val loadedOnce: Boolean = false,
    )

    private data class Raw(
        val posts: List<Post> = emptyList(),
        val next: String? = null,
        val isLoading: Boolean = false,
        val isRefreshing: Boolean = false,
        val error: String? = null,
        val endReached: Boolean = false,
        val loadedOnce: Boolean = false,
    )

    private val raw = MutableStateFlow(Raw())
    private var job: Job? = null

    val state: StateFlow<State> = combine(raw, filter) { r, f ->
        val visible = if (f.isEmpty) r.posts else r.posts.filterNot(f::hides)
        State(visible, r.posts.size - visible.size, r.isLoading, r.isRefreshing, r.error, r.endReached, r.loadedOnce)
    }.stateIn(scope, SharingStarted.Eagerly, State())

    fun loadMore() {
        val current = raw.value
        if (job?.isActive == true || current.endReached || current.error != null) return
        job = scope.launch { load(reset = false) }
    }

    fun retry() {
        raw.update { it.copy(error = null) }
        loadMore()
    }

    fun refresh() {
        job?.cancel()
        job = scope.launch { load(reset = true) }
    }

    /** Swaps in a changed copy of a post, after favoriting it for example. */
    fun replace(post: Post) {
        raw.update { r -> r.copy(posts = r.posts.map { if (it.id == post.id) post else it }) }
    }

    private suspend fun load(reset: Boolean) {
        raw.update { it.copy(isLoading = true, isRefreshing = reset && it.loadedOnce, error = null) }
        var collected = if (reset) emptyList() else raw.value.posts
        var cursor = if (reset) null else raw.value.next
        var visibleAdded = 0
        var pages = 0
        try {
            // Keep going while whole pages are filtered out, so the grid never sits there empty.
            while (true) {
                val page = client.posts(query, cursor, pageSize())
                val seen = collected.mapTo(HashSet()) { it.id }
                val fresh = page.posts.filter { seen.add(it.id) }
                collected = collected + fresh
                cursor = page.next
                pages++
                visibleAdded += fresh.count { !filter.value.hides(it) }
                val end = cursor == null || page.posts.isEmpty()
                raw.update {
                    it.copy(posts = collected, next = cursor, endReached = end, loadedOnce = true, isRefreshing = false)
                }
                if (end || visibleAdded > 0 || pages >= MAX_PAGES_PER_LOAD) break
            }
            raw.update { it.copy(isLoading = false) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            raw.update {
                it.copy(isLoading = false, isRefreshing = false, loadedOnce = true, error = e.message ?: "Something went wrong.")
            }
        }
    }

    private companion object {
        const val MAX_PAGES_PER_LOAD = 5
    }
}

/** Feeds that are open, by id, so the viewer can find the one the grid it came from shows. */
class FeedStore {
    private val feeds = ConcurrentHashMap<String, PostFeed>()

    operator fun get(id: String): PostFeed? = feeds[id]

    fun put(feed: PostFeed) {
        feeds[feed.id] = feed
    }

    fun remove(id: String) {
        feeds.remove(id)
    }
}
