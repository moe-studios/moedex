@file:OptIn(ExperimentalMaterial3Api::class)

package moe.studios.moedex.ui.browse

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import moe.studios.moedex.core.model.Site
import moe.studios.moedex.core.model.SitePreset
import moe.studios.moedex.data.AppSettings
import moe.studios.moedex.data.GridStyle
import moe.studios.moedex.data.PostFeed
import moe.studios.moedex.ui.common.ErrorMessage
import moe.studios.moedex.ui.common.PostThumbnail
import moe.studios.moedex.ui.common.SiteAvatar
import moe.studios.moedex.ui.common.StateMessage
import moe.studios.moedex.ui.common.appViewModel
import moe.studios.moedex.ui.common.engineTint
import moe.studios.moedex.ui.common.needsLocalNetworkPermission
import moe.studios.moedex.ui.common.rememberLocalNetworkGate
import moe.studios.moedex.ui.navigation.ViewerResultKey

@Composable
fun BrowseScreen(
    resultHandle: SavedStateHandle,
    canGoBack: Boolean,
    onBack: () -> Unit,
    onSearch: (siteId: String, query: String) -> Unit,
    onOpenPost: (feedId: String, index: Int) -> Unit,
    onOpenQuery: (siteId: String, query: String) -> Unit,
    onSwitchSite: (siteId: String) -> Unit,
    onPools: (siteId: String) -> Unit,
    onSites: () -> Unit,
    onAddSite: (presetUrl: String?) -> Unit,
    onSettings: () -> Unit,
) {
    val viewModel = appViewModel { container, handle -> BrowseViewModel(container, handle) }
    val sitesState by viewModel.sites.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val feed by viewModel.feed.collectAsStateWithLifecycle()
    val sites = sitesState ?: return
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val site = feed?.client?.site

    val switchSite: (String) -> Unit = { id ->
        viewModel.setActive(id)
        onSwitchSite(id)
    }

    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = !canGoBack && sites.sites.isNotEmpty(),
        drawerContent = {
            BrowseDrawer(
                sites = sites.sites,
                current = site,
                favoritesQuery = feed?.client?.favoritesQuery(),
                hasPools = feed?.client?.capabilities?.pools == true,
                onSelectSite = {
                    scope.launch { drawer.close() }
                    switchSite(it)
                },
                onHome = { scope.launch { drawer.close() } },
                onFavorites = { query ->
                    scope.launch { drawer.close() }
                    site?.let { onOpenQuery(it.id, query) }
                },
                onPools = {
                    scope.launch { drawer.close() }
                    site?.let { onPools(it.id) }
                },
                onAddSite = {
                    scope.launch { drawer.close() }
                    onAddSite(null)
                },
                onSites = {
                    scope.launch { drawer.close() }
                    onSites()
                },
                onSettings = {
                    scope.launch { drawer.close() }
                    onSettings()
                },
            )
        },
    ) {
        val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                TopAppBar(
                    scrollBehavior = scrollBehavior,
                    navigationIcon = {
                        if (canGoBack) {
                            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                        } else if (sites.sites.isNotEmpty()) {
                            IconButton(onClick = { scope.launch { drawer.open() } }) { Icon(Icons.Rounded.Menu, "Menu") }
                        }
                    },
                    title = {
                        if (site != null) {
                            SearchPill(
                                query = viewModel.query,
                                placeholder = "Search ${site.name}",
                                onClick = { onSearch(site.id, viewModel.query) },
                            )
                        } else {
                            Text("Moedex", fontWeight = FontWeight.SemiBold)
                        }
                    },
                    actions = {
                        if (site != null) SiteSwitcher(site, sites.sites, onSelect = switchSite, onManage = onSites)
                    },
                )
            },
        ) { padding ->
            val currentFeed = feed
            when {
                sites.sites.isEmpty() -> Welcome(
                    padding = padding,
                    onPreset = { preset ->
                        if (preset.needsLogin) onAddSite(preset.url) else viewModel.addPreset(preset, switchSite)
                    },
                    onOther = { onAddSite(null) },
                )
                currentFeed == null -> StateMessage(
                    title = "That site was removed",
                    actionLabel = "Open sites",
                    onAction = onSites,
                    modifier = Modifier.padding(padding),
                )
                else -> FeedGrid(
                    feed = currentFeed,
                    settings = settings,
                    padding = padding,
                    resultHandle = resultHandle,
                    onOpenPost = { index -> onOpenPost(currentFeed.id, index) },
                )
            }
        }
    }
}

@Composable
private fun SearchPill(query: String, placeholder: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp),
    ) {
        Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                query.ifBlank { placeholder },
                style = MaterialTheme.typography.bodyLarge,
                color = if (query.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SiteSwitcher(site: Site, sites: List<Site>, onSelect: (String) -> Unit, onManage: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { SiteAvatar(site, size = 30.dp) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            sites.forEach { item ->
                DropdownMenuItem(
                    leadingIcon = { SiteAvatar(item, size = 24.dp) },
                    text = {
                        Text(item.name, fontWeight = if (item.id == site.id) FontWeight.SemiBold else FontWeight.Normal)
                    },
                    onClick = {
                        open = false
                        if (item.id != site.id) onSelect(item.id)
                    },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Outlined.Storage, null) },
                text = { Text("Manage sites") },
                onClick = {
                    open = false
                    onManage()
                },
            )
        }
    }
}

@Composable
private fun FeedGrid(
    feed: PostFeed,
    settings: AppSettings,
    padding: PaddingValues,
    resultHandle: SavedStateHandle,
    onOpenPost: (Int) -> Unit,
) {
    val state by feed.state.collectAsStateWithLifecycle()
    val gridState = rememberLazyStaggeredGridState()
    val site = feed.client.site

    LoadMoreWhenNearEnd(gridState, feed)
    ScrollToViewerResult(gridState, resultHandle)

    val context = LocalContext.current
    var needsPermission by remember(site.url) { mutableStateOf(needsLocalNetworkPermission(context, site.url)) }
    val localNetwork = rememberLocalNetworkGate { granted ->
        needsPermission = !granted
        if (granted) feed.refresh()
    }

    when {
        needsPermission -> StateMessage(
            title = "Allow local network access",
            message = "${site.name} is on your local network, and Android asks before apps reach devices there.",
            icon = Icons.Outlined.Lan,
            actionLabel = "Allow",
            onAction = { localNetwork(site.url) {} },
            modifier = Modifier.padding(padding),
        )
        state.posts.isEmpty() && state.error != null -> ErrorMessage(state.error!!, feed::retry, Modifier.padding(padding))
        state.posts.isEmpty() && !state.loadedOnce -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
            CircularProgressIndicator()
        }
        state.posts.isEmpty() && state.endReached -> StateMessage(
            title = "No posts",
            message = when {
                state.hiddenCount > 0 -> "Your filters hid all ${state.hiddenCount} posts found. Change them in Settings."
                feed.query.isNotBlank() -> "Nothing on ${site.name} matches “${feed.query}”."
                else -> "${site.name} didn't return any posts."
            },
            icon = Icons.Outlined.ImageSearch,
            actionLabel = "Refresh",
            onAction = feed::refresh,
            modifier = Modifier.padding(padding),
        )
        else -> PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = feed::refresh,
            modifier = Modifier.padding(top = padding.calculateTopPadding()),
        ) {
            val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Fixed(settings.gridColumns.coerceIn(1, 8)),
                state = gridState,
                contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp + bottomInset),
                verticalItemSpacing = 4.dp,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(state.posts, key = { _, post -> post.id }, contentType = { _, _ -> "post" }) { index, post ->
                    PostThumbnail(
                        post = post,
                        site = site,
                        square = settings.gridStyle == GridStyle.Square,
                        showBorder = settings.statusBorders,
                        modifier = Modifier.clickable { onOpenPost(index) },
                    )
                }
                item(span = StaggeredGridItemSpan.FullLine, contentType = "footer") {
                    FeedFooter(state, onRetry = feed::retry)
                }
            }
        }
    }
}

@Composable
private fun LoadMoreWhenNearEnd(gridState: LazyStaggeredGridState, feed: PostFeed) {
    LaunchedEffect(gridState, feed) {
        snapshotFlow {
            val info = gridState.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) to info.totalItemsCount
        }.collect { (last, total) ->
            if (total > 0 && last >= total - 1 - PREFETCH_DISTANCE) feed.loadMore()
        }
    }
}

/** Brings the post the viewer was last on into view. */
@Composable
private fun ScrollToViewerResult(gridState: LazyStaggeredGridState, handle: SavedStateHandle) {
    LaunchedEffect(handle) {
        handle.getStateFlow<Int?>(ViewerResultKey, null).filterNotNull().collect { index ->
            handle[ViewerResultKey] = null
            val visible = gridState.layoutInfo.visibleItemsInfo
            val shown = visible.any { it.index == index && it.offset.y >= 0 }
            if (!shown) gridState.scrollToItem(index)
        }
    }
}

@Composable
private fun FeedFooter(state: PostFeed.State, onRetry: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when {
            state.error != null -> {
                Text(state.error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = onRetry) { Text("Try again") }
            }
            state.isLoading -> CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
            state.endReached -> Text(
                "That's everything",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.hiddenCount > 0) {
            Text(
                "${state.hiddenCount} hidden by your filters",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun BrowseDrawer(
    sites: List<Site>,
    current: Site?,
    favoritesQuery: String?,
    hasPools: Boolean,
    onSelectSite: (String) -> Unit,
    onHome: () -> Unit,
    onFavorites: (String) -> Unit,
    onPools: () -> Unit,
    onAddSite: () -> Unit,
    onSites: () -> Unit,
    onSettings: () -> Unit,
) {
    ModalDrawerSheet {
        LazyColumn(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)) {
            item {
                Text(
                    "Moedex",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 16.dp),
                )
            }
            if (current != null) {
                item {
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Rounded.Home, null) },
                        label = { Text("Newest posts") },
                        selected = false,
                        onClick = onHome,
                    )
                }
                if (favoritesQuery != null) {
                    item {
                        NavigationDrawerItem(
                            icon = { Icon(Icons.Outlined.FavoriteBorder, null) },
                            label = { Text("My favorites") },
                            selected = false,
                            onClick = { onFavorites(favoritesQuery) },
                        )
                    }
                }
                if (hasPools) {
                    item {
                        NavigationDrawerItem(
                            icon = { Icon(Icons.Outlined.Collections, null) },
                            label = { Text("Pools") },
                            selected = false,
                            onClick = onPools,
                        )
                    }
                }
                item { HorizontalDivider(Modifier.padding(vertical = 12.dp, horizontal = 16.dp)) }
            }
            item {
                Text(
                    "Sites",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
                )
            }
            items(sites, key = { it.id }) { site ->
                NavigationDrawerItem(
                    icon = { SiteAvatar(site, size = 26.dp) },
                    label = {
                        Column {
                            Text(site.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${site.engine.label} · ${site.host}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    selected = site.id == current?.id,
                    onClick = { onSelectSite(site.id) },
                )
            }
            item {
                NavigationDrawerItem(
                    icon = { Icon(Icons.Rounded.Add, null) },
                    label = { Text("Add a site") },
                    selected = false,
                    onClick = onAddSite,
                )
            }
            item { HorizontalDivider(Modifier.padding(vertical = 12.dp, horizontal = 16.dp)) }
            item {
                NavigationDrawerItem(
                    icon = { Icon(Icons.Outlined.Storage, null) },
                    label = { Text("Manage sites") },
                    selected = false,
                    onClick = onSites,
                )
            }
            item {
                NavigationDrawerItem(
                    icon = { Icon(Icons.Outlined.Settings, null) },
                    label = { Text("Settings") },
                    selected = false,
                    onClick = onSettings,
                )
            }
        }
    }
}

@Composable
private fun Welcome(padding: PaddingValues, onPreset: (SitePreset) -> Unit, onOther: () -> Unit) {
    LazyColumn(
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = padding.calculateTopPadding() + 8.dp,
            bottom = padding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Text("Add a booru to start", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(
                "Moedex speaks Danbooru, Gelbooru, Moebooru, Shimmie2, Szurubooru and Moekura. " +
                    "Pick a public site, or add your own by its address.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
        }
        items(SitePreset.all) { preset ->
            Surface(
                onClick = { onPreset(preset) },
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(preset.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            buildString {
                                append(preset.url.removePrefix("https://"))
                                if (preset.needsLogin) append(" · needs an API key")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        preset.engine.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = engineTint(preset.engine),
                    )
                    Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onOther, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Add another site")
            }
        }
    }
}

private const val PREFETCH_DISTANCE = 12
