package moe.studios.moedex.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import kotlinx.serialization.Serializable
import moe.studios.moedex.ui.browse.BrowseScreen
import moe.studios.moedex.ui.pools.PoolsScreen
import moe.studios.moedex.ui.post.ViewerScreen
import moe.studios.moedex.ui.search.SearchScreen
import moe.studios.moedex.ui.settings.SettingsScreen
import moe.studios.moedex.ui.sites.SiteEditorScreen
import moe.studios.moedex.ui.sites.SitesScreen

/** A site's posts for a search; no site means whichever is open. */
@Serializable
data class BrowseRoute(val siteId: String? = null, val query: String = "")

@Serializable
data class SearchRoute(val siteId: String, val query: String = "")

/** Posts of the feed a grid showed, starting at [index]. */
@Serializable
data class ViewerRoute(val feedId: String, val index: Int)

@Serializable
data class PoolsRoute(val siteId: String)

@Serializable
data object SitesRoute

/** Editing a site, or adding one when [siteId] is null, optionally from a preset. */
@Serializable
data class SiteEditorRoute(val siteId: String? = null, val presetUrl: String? = null)

@Serializable
data object SettingsRoute

/** The grid scrolls back to this index when the viewer closes. */
const val ViewerResultKey = "viewer_index"

@Composable
fun MoedexNavHost(nav: NavHostController = rememberNavController()) {
    val navigator = remember(nav) { nav.navigatorProvider.getNavigator(ComposeNavigator::class.java) }
    NavHost(nav, startDestination = BrowseRoute()) {
        composable<BrowseRoute> { entry ->
            // This entry may be composed while another screen is on top.
            val canGoBack = remember(entry) { navigator.backStack.value.firstOrNull()?.id != entry.id }
            BrowseScreen(
                resultHandle = entry.savedStateHandle,
                canGoBack = canGoBack,
                onBack = { nav.from(entry) { popBackStack() } },
                onSearch = { siteId, query -> nav.from(entry) { navigate(SearchRoute(siteId, query)) } },
                onOpenPost = { feedId, index -> nav.from(entry) { navigate(ViewerRoute(feedId, index)) } },
                onOpenQuery = { siteId, query -> nav.from(entry) { navigate(BrowseRoute(siteId, query)) } },
                onSwitchSite = { siteId -> nav.from(entry) { openSiteRoot(siteId) } },
                onPools = { siteId -> nav.from(entry) { navigate(PoolsRoute(siteId)) } },
                onSites = { nav.from(entry) { navigate(SitesRoute) } },
                onAddSite = { presetUrl -> nav.from(entry) { navigate(SiteEditorRoute(presetUrl = presetUrl)) } },
                onSettings = { nav.from(entry) { navigate(SettingsRoute) } },
            )
        }
        composable<SearchRoute> { entry ->
            SearchScreen(
                onBack = { nav.from(entry) { popBackStack() } },
                onSubmit = { siteId, query ->
                    nav.from(entry) {
                        navigate(BrowseRoute(siteId, query)) {
                            popUpTo<SearchRoute> { inclusive = true }
                        }
                    }
                },
            )
        }
        composable<ViewerRoute> { entry ->
            ViewerScreen(
                onBack = { index ->
                    nav.from(entry) {
                        previousBackStackEntry?.savedStateHandle?.set(ViewerResultKey, index)
                        popBackStack()
                    }
                },
                onSearch = { siteId, query -> nav.from(entry) { navigate(BrowseRoute(siteId, query)) } },
            )
        }
        composable<PoolsRoute> { entry ->
            PoolsScreen(
                onBack = { nav.from(entry) { popBackStack() } },
                onOpenQuery = { siteId, query -> nav.from(entry) { navigate(BrowseRoute(siteId, query)) } },
            )
        }
        composable<SitesRoute> { entry ->
            SitesScreen(
                onBack = { nav.from(entry) { popBackStack() } },
                onOpenSite = { siteId -> nav.from(entry) { openSiteRoot(siteId) } },
                onEditSite = { siteId -> nav.from(entry) { navigate(SiteEditorRoute(siteId = siteId)) } },
                onAddSite = { presetUrl -> nav.from(entry) { navigate(SiteEditorRoute(presetUrl = presetUrl)) } },
            )
        }
        composable<SiteEditorRoute> { entry ->
            SiteEditorScreen(onDone = { nav.from(entry) { popBackStack() } })
        }
        composable<SettingsRoute> { entry ->
            SettingsScreen(onBack = { nav.from(entry) { popBackStack() } })
        }
    }
}

/**
 * Navigates only while [entry] is the top screen. A screen animating away still takes taps, so a
 * second tap on its Back would pop the screen under it too, and at the root leave nothing at all.
 */
private inline fun NavHostController.from(entry: NavBackStackEntry, action: NavHostController.() -> Unit) {
    if (currentBackStackEntry?.id == entry.id) action()
}

/** Opens a site's newest posts as the only screen, as switching sites starts over. */
private fun NavHostController.openSiteRoot(siteId: String) {
    navigate(BrowseRoute(siteId)) {
        popUpTo(graph.id) { inclusive = true }
    }
}
