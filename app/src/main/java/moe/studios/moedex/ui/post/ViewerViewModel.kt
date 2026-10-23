package moe.studios.moedex.ui.post

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.studios.moedex.AppContainer
import moe.studios.moedex.core.model.Comment
import moe.studios.moedex.core.model.Note
import moe.studios.moedex.core.model.Post
import moe.studios.moedex.core.model.Reactions
import moe.studios.moedex.core.model.Tag
import moe.studios.moedex.core.model.TagCategory
import moe.studios.moedex.data.AppSettings
import moe.studios.moedex.data.PostFeed
import moe.studios.moedex.ui.navigation.ViewerRoute

/** What the viewer has fetched about one post beyond what search results carry. */
data class PostExtras(
    val reactions: Reactions? = null,
    val notes: List<Note>? = null,
    val notesError: String? = null,
    val comments: List<Comment>? = null,
    val commentsLoading: Boolean = false,
    val commentsError: String? = null,
    val sendingComment: Boolean = false,
    val tagDetails: Map<String, Tag>? = null,
)

class ViewerViewModel(private val container: AppContainer, handle: SavedStateHandle) : ViewModel() {

    private val route = handle.toRoute<ViewerRoute>()
    val startIndex = route.index

    /** Null when the grid this came from is gone, as after the app was closed in the background. */
    val feed: PostFeed? = container.feeds[route.feedId]

    val settings: StateFlow<AppSettings> = container.settings.settings
        .map { it ?: AppSettings() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, container.settings.current)

    private val _extras = MutableStateFlow<Map<Long, PostExtras>>(emptyMap())
    val extras: StateFlow<Map<Long, PostExtras>> = _extras.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    private val reactionsRequested = HashSet<Long>()

    private fun edit(postId: Long, change: (PostExtras) -> PostExtras) {
        _extras.update { it + (postId to change(it[postId] ?: PostExtras())) }
    }

    /** The post with what the viewer learned since (favorites, votes) applied. */
    fun withExtras(post: Post, extras: PostExtras?): Post {
        val reactions = extras?.reactions ?: return post
        return post.copy(
            favorited = reactions.favorited ?: post.favorited,
            favCount = reactions.favCount ?: post.favCount,
            score = reactions.score ?: post.score,
            ownVote = reactions.vote ?: post.ownVote,
        )
    }

    fun onPostShown(post: Post) {
        val client = feed?.client ?: return
        val capabilities = client.capabilities
        if ((capabilities.favorite || capabilities.vote) && post.favorited == null && reactionsRequested.add(post.id)) {
            viewModelScope.launch {
                val reactions = runCatching { client.reactions(post) }.getOrNull() ?: return@launch
                edit(post.id) { extras -> extras.copy(reactions = merge(extras.reactions, reactions)) }
            }
        }
    }

    fun loadNotes(post: Post) {
        val client = feed?.client ?: return
        if (!client.capabilities.notes || _extras.value[post.id]?.notes != null) return
        viewModelScope.launch {
            try {
                val notes = client.notes(post)
                edit(post.id) { it.copy(notes = notes, notesError = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                edit(post.id) { it.copy(notesError = e.message) }
                _messages.send("Couldn't load notes: ${e.message}")
            }
        }
    }

    fun loadComments(post: Post, force: Boolean = false) {
        val client = feed?.client ?: return
        val current = _extras.value[post.id]
        if (!force && (current?.comments != null || current?.commentsLoading == true)) return
        edit(post.id) { it.copy(commentsLoading = true, commentsError = null) }
        viewModelScope.launch {
            try {
                val comments = client.comments(post.id)
                edit(post.id) { it.copy(comments = comments, commentsLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                edit(post.id) { it.copy(commentsLoading = false, commentsError = e.message ?: "Couldn't load comments.") }
            }
        }
    }

    fun sendComment(post: Post, body: String, onSent: () -> Unit) {
        val client = feed?.client ?: return
        if (body.isBlank()) return
        edit(post.id) { it.copy(sendingComment = true) }
        viewModelScope.launch {
            try {
                client.addComment(post.id, body.trim())
                edit(post.id) { it.copy(sendingComment = false) }
                onSent()
                loadComments(post, force = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                edit(post.id) { it.copy(sendingComment = false) }
                _messages.send(e.message ?: "Couldn't post the comment.")
            }
        }
    }

    /** Fetches categories for tags the search results listed without them. */
    fun loadTagDetails(post: Post) {
        val client = feed?.client ?: return
        if (post.tags.none { it.category == TagCategory.Unknown } || _extras.value[post.id]?.tagDetails != null) return
        edit(post.id) { it.copy(tagDetails = emptyMap()) }
        viewModelScope.launch {
            val details = runCatching { client.tagDetails(post.tags.map { it.name }) }.getOrDefault(emptyMap())
            edit(post.id) { it.copy(tagDetails = details) }
        }
    }

    fun toggleFavorite(post: Post) {
        val client = feed?.client ?: return
        val favorite = post.favorited != true
        val before = _extras.value[post.id]?.reactions
        val optimistic = Reactions(
            favorited = favorite,
            favCount = post.favCount?.let { if (favorite) it + 1 else (it - 1).coerceAtLeast(0) },
            score = post.score,
            vote = post.ownVote,
        )
        edit(post.id) { it.copy(reactions = merge(it.reactions, optimistic)) }
        viewModelScope.launch {
            try {
                val result = client.setFavorite(post, favorite)
                edit(post.id) { it.copy(reactions = merge(it.reactions, result)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                edit(post.id) { it.copy(reactions = before) }
                _messages.send(e.message ?: "Couldn't change the favorite.")
            }
        }
    }

    /** Votes [direction] (1 or -1), or takes the vote back when it's already that. */
    fun vote(post: Post, direction: Int) {
        val client = feed?.client ?: return
        val current = post.ownVote ?: 0
        val vote = if (current == direction) 0 else direction
        val before = _extras.value[post.id]?.reactions
        val optimistic = Reactions(
            favorited = post.favorited,
            favCount = post.favCount,
            score = post.score?.let { it - current + vote },
            vote = vote,
        )
        edit(post.id) { it.copy(reactions = merge(it.reactions, optimistic)) }
        viewModelScope.launch {
            try {
                val result = client.vote(post, vote)
                edit(post.id) { it.copy(reactions = merge(it.reactions, result)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                edit(post.id) { it.copy(reactions = before) }
                _messages.send(e.message ?: "Couldn't vote.")
            }
        }
    }

    fun download(post: Post) {
        val site = feed?.client?.site ?: return
        viewModelScope.launch {
            val name = runCatching { container.downloader.download(site, post) }.getOrElse {
                _messages.send("Couldn't start the download: ${it.message}")
                return@launch
            }
            _messages.send(if (name != null) "Saving $name" else "This post has no file to save.")
        }
    }

    /** Adds a tag to the blacklist, which hides its posts right away, this one included. */
    fun blacklist(tag: String) {
        viewModelScope.launch {
            container.settings.update { it.copy(blacklist = (it.blacklist.trimEnd() + "\n" + tag.lowercase()).trim()) }
            _messages.send("Hiding posts tagged ${tag.replace('_', ' ')}")
        }
    }

    private fun merge(old: Reactions?, new: Reactions): Reactions = Reactions(
        favorited = new.favorited ?: old?.favorited,
        favCount = new.favCount ?: old?.favCount,
        score = new.score ?: old?.score,
        vote = new.vote ?: old?.vote,
    )
}
