package moe.studios.moedex.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.jsonArray
import moe.studios.moedex.core.model.Site
import moe.studios.moedex.core.net.lenientJson

/** The sites someone added, and which one is open. Kept in app-private storage, out of backups. */
class SitesRepository(private val store: DataStore<Preferences>, scope: CoroutineScope) {

    data class State(val sites: List<Site>, val activeId: String?) {
        val active: Site? get() = sites.find { it.id == activeId } ?: sites.firstOrNull()

        fun byId(id: String?): Site? = if (id == null) active else sites.find { it.id == id }
    }

    private val sitesKey = stringPreferencesKey("sites")
    private val activeKey = stringPreferencesKey("active_site")
    private val serializer = ListSerializer(Site.serializer())

    /** Null until read from disk. */
    val state: StateFlow<State?> = store.data.map { p -> State(decode(p), p[activeKey]) }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** Skips entries that no longer decode (an engine Moedex dropped, say) instead of losing every site. */
    private fun decode(p: Preferences): List<Site> {
        val raw = p[sitesKey] ?: return emptyList()
        val entries = runCatching { lenientJson.parseToJsonElement(raw).jsonArray }.getOrNull() ?: return emptyList()
        return entries.mapNotNull { runCatching { lenientJson.decodeFromJsonElement(Site.serializer(), it) }.getOrNull() }
    }

    suspend fun save(site: Site, makeActive: Boolean = false) {
        store.edit { p ->
            val sites = decode(p)
            val index = sites.indexOfFirst { it.id == site.id }
            val updated = if (index >= 0) sites.toMutableList().also { it[index] = site } else sites + site
            p[sitesKey] = lenientJson.encodeToString(serializer, updated)
            if (makeActive || p[activeKey] == null) p[activeKey] = site.id
        }
    }

    suspend fun delete(id: String) {
        store.edit { p ->
            val remaining = decode(p).filterNot { it.id == id }
            p[sitesKey] = lenientJson.encodeToString(serializer, remaining)
            if (p[activeKey] == id) {
                remaining.firstOrNull()?.let { p[activeKey] = it.id } ?: p.remove(activeKey)
            }
        }
    }

    suspend fun setActive(id: String) {
        store.edit { it[activeKey] = id }
    }
}
