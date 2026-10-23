package moe.studios.moedex

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.gif.AnimatedImageDecoder
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import moe.studios.moedex.core.booru.BooruClient
import moe.studios.moedex.core.booru.ContentFilter
import moe.studios.moedex.core.booru.EngineDetector
import moe.studios.moedex.core.model.Site
import moe.studios.moedex.core.net.Http
import moe.studios.moedex.data.Downloader
import moe.studios.moedex.data.FeedStore
import moe.studios.moedex.data.SettingsRepository
import moe.studios.moedex.data.SitesRepository
import okio.Path.Companion.toOkioPath

private val Context.dataStore by preferencesDataStore(name = "moedex")

/** Everything the screens share, made once per process. */
class AppContainer(app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val userAgent = "Moedex/${BuildConfig.VERSION_NAME} (Android; +https://github.com/moe-studios/moedex)"
    val okHttp = Http.createClient(userAgent)
    val http = Http(okHttp)
    val settings = SettingsRepository(app.dataStore, scope)
    val sites = SitesRepository(app.dataStore, scope)
    val feeds = FeedStore()
    val downloader = Downloader(app, userAgent)
    val engineDetector = EngineDetector(http)

    val contentFilter: StateFlow<ContentFilter> = settings.settings
        .map { it?.filter ?: ContentFilter.None }
        .stateIn(scope, SharingStarted.Eagerly, ContentFilter.None)

    private val clients = HashMap<Site, BooruClient>()

    /** A client for [site], reused while the site's settings stay the same so caches survive. */
    fun client(site: Site): BooruClient = synchronized(clients) {
        clients.getOrPut(site) {
            clients.keys.removeAll { it.id == site.id }
            BooruClient.create(site, http)
        }
    }
}

class MoedexApp : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { container.okHttp }))
            add(AnimatedImageDecoder.Factory())
        }
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.25).build() }
        .diskCache {
            DiskCache.Builder()
                .directory(context.cacheDir.resolve("images").toOkioPath())
                .maxSizeBytes(512L * 1024 * 1024)
                .build()
        }
        .crossfade(true)
        .build()
}
