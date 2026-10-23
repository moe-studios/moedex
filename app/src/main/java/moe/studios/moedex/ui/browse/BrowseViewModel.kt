package moe.studios.moedex.ui.browse

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import moe.studios.moedex.AppContainer
import moe.studios.moedex.core.model.Site
import moe.studios.moedex.core.model.SitePreset
import moe.studios.moedex.data.AppSettings
import moe.studios.moedex.data.PostFeed
import moe.studios.moedex.data.SitesRepository
import moe.studios.moedex.ui.navigation.BrowseRoute
import java.util.UUID

class BrowseViewModel(private val container: AppContainer, handle: SavedStateHandle) : ViewModel() {

    private val route = handle.toRoute<BrowseRoute>()
    val query: String = route.query

    // Kept across process death so a viewer opened from this grid finds it again.
    private val feedId: String = handle.get<String>(FEED_ID) ?: UUID.randomUUID().toString().also { handle[FEED_ID] = it }

    val sites: StateFlow<SitesRepository.State?> = container.sites.state

    val settings: StateFlow<AppSettings> = container.settings.settings
        .map { it ?: AppSettings() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, container.settings.current)

    private val _feed = MutableStateFlow<PostFeed?>(null)
    val feed: StateFlow<PostFeed?> = _feed.asStateFlow()

    init {
        viewModelScope.launch {
            container.sites.state.filterNotNull()
                .map { it.byId(route.siteId) }
                .distinctUntilChanged()
                .collect(::openFeed)
        }
    }

    /** Starts over whenever the site changes, as an edited login can change what a search finds. */
    private fun openFeed(site: Site?) {
        _feed.value?.let { container.feeds.remove(it.id) }
        if (site == null) {
            _feed.value = null
            return
        }
        val feed = PostFeed(
            id = feedId,
            client = container.client(site),
            query = query,
            pageSize = { container.settings.current.pageSize },
            filter = container.contentFilter,
            scope = viewModelScope,
        )
        container.feeds.put(feed)
        _feed.value = feed
        feed.loadMore()
    }

    fun setActive(siteId: String) {
        viewModelScope.launch { container.sites.setActive(siteId) }
    }

    /** Adds a public preset straight away and opens it. */
    fun addPreset(preset: SitePreset, onAdded: (String) -> Unit) {
        viewModelScope.launch {
            val site = Site(id = UUID.randomUUID().toString(), name = preset.name, engine = preset.engine, url = preset.url)
            container.sites.save(site, makeActive = true)
            onAdded(site.id)
        }
    }

    override fun onCleared() {
        _feed.value?.let { container.feeds.remove(it.id) }
    }

    private companion object {
        const val FEED_ID = "feed_id"
    }
}
