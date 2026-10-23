package moe.studios.moedex.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import moe.studios.moedex.core.booru.ContentFilter
import moe.studios.moedex.core.model.Rating
import moe.studios.moedex.core.net.lenientJson

enum class ThemeMode { System, Light, Dark }

enum class GridStyle { Staggered, Square }

enum class ImageQuality { Sample, Original }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = false,
    val gridColumns: Int = 3,
    val gridStyle: GridStyle = GridStyle.Staggered,
    val pageSize: Int = 40,
    val quality: ImageQuality = ImageQuality.Sample,
    val hiddenRatings: Set<Rating> = emptySet(),
    val blacklist: String = "",
    val statusBorders: Boolean = true,
    val autoplayVideo: Boolean = true,
    val muteVideo: Boolean = true,
) {
    val filter: ContentFilter by lazy { ContentFilter(blacklist, hiddenRatings) }
}

class SettingsRepository(private val store: DataStore<Preferences>, scope: CoroutineScope) {

    private object Keys {
        val themeMode = stringPreferencesKey("theme_mode")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val gridColumns = intPreferencesKey("grid_columns")
        val gridStyle = stringPreferencesKey("grid_style")
        val pageSize = intPreferencesKey("page_size")
        val quality = stringPreferencesKey("image_quality")
        val hiddenRatings = stringSetPreferencesKey("hidden_ratings")
        val blacklist = stringPreferencesKey("blacklist")
        val statusBorders = booleanPreferencesKey("status_borders")
        val autoplayVideo = booleanPreferencesKey("autoplay_video")
        val muteVideo = booleanPreferencesKey("mute_video")

        fun history(siteId: String) = stringPreferencesKey("history_$siteId")
    }

    /** Null until the stored settings have been read, so the first frame doesn't flash the defaults. */
    val settings: StateFlow<AppSettings?> = store.data.map(::read).stateIn(scope, SharingStarted.Eagerly, null)

    val current: AppSettings get() = settings.value ?: AppSettings()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { preferences -> write(preferences, transform(read(preferences))) }
    }

    private fun read(p: Preferences) = AppSettings(
        themeMode = p[Keys.themeMode].toEnum(ThemeMode.System),
        dynamicColor = p[Keys.dynamicColor] ?: false,
        gridColumns = p[Keys.gridColumns] ?: 3,
        gridStyle = p[Keys.gridStyle].toEnum(GridStyle.Staggered),
        pageSize = p[Keys.pageSize] ?: 40,
        quality = p[Keys.quality].toEnum(ImageQuality.Sample),
        hiddenRatings = p[Keys.hiddenRatings].orEmpty().mapNotNull { name -> Rating.entries.find { it.name == name } }.toSet(),
        blacklist = p[Keys.blacklist].orEmpty(),
        statusBorders = p[Keys.statusBorders] ?: true,
        autoplayVideo = p[Keys.autoplayVideo] ?: true,
        muteVideo = p[Keys.muteVideo] ?: true,
    )

    private fun write(p: MutablePreferences, s: AppSettings) {
        p[Keys.themeMode] = s.themeMode.name
        p[Keys.dynamicColor] = s.dynamicColor
        p[Keys.gridColumns] = s.gridColumns
        p[Keys.gridStyle] = s.gridStyle.name
        p[Keys.pageSize] = s.pageSize
        p[Keys.quality] = s.quality.name
        p[Keys.hiddenRatings] = s.hiddenRatings.mapTo(HashSet()) { it.name }
        p[Keys.blacklist] = s.blacklist
        p[Keys.statusBorders] = s.statusBorders
        p[Keys.autoplayVideo] = s.autoplayVideo
        p[Keys.muteVideo] = s.muteVideo
    }

    // Recent searches, newest first, per site.

    private val historySerializer = ListSerializer(String.serializer())

    fun history(siteId: String): Flow<List<String>> = store.data.map { p ->
        p[Keys.history(siteId)]?.let { runCatching { lenientJson.decodeFromString(historySerializer, it) }.getOrNull() }.orEmpty()
    }

    suspend fun addHistory(siteId: String, query: String) {
        val text = query.trim()
        if (text.isEmpty()) return
        editHistory(siteId) { listOf(text) + (it - text) }
    }

    suspend fun removeHistory(siteId: String, query: String) = editHistory(siteId) { it - query }

    suspend fun clearHistory(siteId: String) = editHistory(siteId) { emptyList() }

    private suspend fun editHistory(siteId: String, change: (List<String>) -> List<String>) {
        store.edit { p ->
            val key = Keys.history(siteId)
            val current = p[key]?.let { runCatching { lenientJson.decodeFromString(historySerializer, it) }.getOrNull() }.orEmpty()
            p[key] = lenientJson.encodeToString(historySerializer, change(current).take(MAX_HISTORY))
        }
    }

    private companion object {
        const val MAX_HISTORY = 25
    }
}

private inline fun <reified E : Enum<E>> String?.toEnum(default: E): E =
    this?.let { name -> enumValues<E>().find { it.name == name } } ?: default
