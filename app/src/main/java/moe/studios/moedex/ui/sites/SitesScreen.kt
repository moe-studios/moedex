@file:OptIn(ExperimentalMaterial3Api::class)

package moe.studios.moedex.ui.sites

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import moe.studios.moedex.core.model.Site
import moe.studios.moedex.ui.common.SiteAvatar
import moe.studios.moedex.ui.common.StateMessage
import moe.studios.moedex.ui.common.appContainer

@Composable
fun SitesScreen(
    onBack: () -> Unit,
    onOpenSite: (String) -> Unit,
    onEditSite: (String) -> Unit,
    onAddSite: (presetUrl: String?) -> Unit,
) {
    val container = appContainer()
    val state by container.sites.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val sites = state?.sites.orEmpty()
    val activeId = state?.active?.id

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sites") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onAddSite(null) },
                icon = { Icon(Icons.Rounded.Add, null) },
                text = { Text("Add site") },
            )
        },
    ) { padding ->
        if (sites.isEmpty()) {
            StateMessage(
                title = "No sites yet",
                message = "Add a booru by its address, or pick a well-known one.",
                icon = Icons.Outlined.Storage,
                modifier = Modifier.padding(padding),
            )
            return@Scaffold
        }
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 96.dp)) {
            items(sites, key = { it.id }) { site ->
                SiteRow(
                    site = site,
                    active = site.id == activeId,
                    onOpen = {
                        scope.launch { container.sites.setActive(site.id) }
                        onOpenSite(site.id)
                    },
                    onEdit = { onEditSite(site.id) },
                )
            }
        }
    }
}

@Composable
private fun SiteRow(site: Site, active: Boolean, onOpen: () -> Unit, onEdit: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SiteAvatar(site, size = 40.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(site.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (active) {
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Rounded.CheckCircle, "Open", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                }
            }
            Text(
                listOfNotNull(site.engine.label, site.host, if (site.isLoggedIn) "signed in" else null).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, "Edit ${site.name}") }
    }
}
