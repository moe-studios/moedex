@file:OptIn(ExperimentalMaterial3Api::class, FlowPreview::class)

package moe.studios.moedex.ui.pools

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.studios.moedex.AppContainer
import moe.studios.moedex.core.booru.BooruClient
import moe.studios.moedex.core.model.Pool
import moe.studios.moedex.ui.common.ErrorMessage
import moe.studios.moedex.ui.common.StateMessage
import moe.studios.moedex.ui.common.appViewModel
import moe.studios.moedex.ui.common.siteImageRequest
import moe.studios.moedex.ui.navigation.PoolsRoute

class PoolsViewModel(container: AppContainer, handle: SavedStateHandle) : ViewModel() {

    data class State(
        val pools: List<Pool> = emptyList(),
        val next: String? = null,
        val loading: Boolean = false,
        val error: String? = null,
        val endReached: Boolean = false,
    )

    private val route = handle.toRoute<PoolsRoute>()
    val client: BooruClient? = container.sites.state.value?.byId(route.siteId)?.let(container::client)

    val query = MutableStateFlow("")
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private var job: Job? = null

    init {
        loadMore()
        viewModelScope.launch {
            query.drop(1).debounce(350).distinctUntilChanged().collect {
                job?.cancel()
                _state.value = State()
                loadMore()
            }
        }
    }

    fun loadMore() {
        val client = client ?: return
        val current = _state.value
        if (job?.isActive == true || current.endReached || current.error != null) return
        job = viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            try {
                val page = client.pools(query.value, current.next)
                _state.update {
                    val seen = it.pools.mapTo(HashSet()) { pool -> pool.id }
                    it.copy(
                        pools = it.pools + page.pools.filter { pool -> seen.add(pool.id) },
                        next = page.next,
                        loading = false,
                        endReached = page.next == null || page.pools.isEmpty(),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "Couldn't load pools.") }
            }
        }
    }

    fun retry() {
        _state.update { it.copy(error = null) }
        loadMore()
    }
}

@Composable
fun PoolsScreen(onBack: () -> Unit, onOpenQuery: (siteId: String, query: String) -> Unit) {
    val viewModel = appViewModel { container, handle -> PoolsViewModel(container, handle) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val client = viewModel.client
    val listState = rememberLazyListState()

    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index to listState.layoutInfo.totalItemsCount }
            .collect { (last, total) -> if (last != null && total > 0 && last >= total - 5) viewModel.loadMore() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Pools") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        if (client == null) {
            StateMessage("That site was removed", modifier = Modifier.padding(padding))
            return@Scaffold
        }
        Column(Modifier.padding(padding)) {
            OutlinedTextField(
                value = query,
                onValueChange = { viewModel.query.value = it },
                placeholder = { Text("Search pools by name") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
            when {
                state.pools.isEmpty() && state.error != null -> ErrorMessage(state.error!!, viewModel::retry)
                state.pools.isEmpty() && state.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                state.pools.isEmpty() && state.endReached -> StateMessage(
                    title = "No pools",
                    message = if (query.isBlank()) null else "None are named like “$query”.",
                    icon = Icons.Outlined.Collections,
                )
                else -> LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
                    itemsIndexed(state.pools, key = { _, pool -> pool.id }) { _, pool ->
                        PoolRow(pool, client, onClick = { onOpenQuery(client.site.id, client.poolQuery(pool)) })
                    }
                    item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) {
                            when {
                                state.error != null -> TextButton(onClick = viewModel::retry) { Text("Couldn't load more. Try again") }
                                state.loading -> CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

private val whitespace = Regex("\\s+")

@Composable
private fun PoolRow(pool: Pool, client: BooruClient, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(56.dp)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (pool.coverUrl != null) {
                AsyncImage(
                    model = siteImageRequest(pool.coverUrl, client.site),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(Icons.Outlined.Collections, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(pool.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    pool.postCount?.let { if (it == 1) "1 post" else "$it posts" },
                    pool.category?.replaceFirstChar { it.uppercase() },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            pool.description?.let {
                Text(
                    // One paragraph: a blank line would spend the second line on just "…".
                    it.replace(whitespace, " "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
