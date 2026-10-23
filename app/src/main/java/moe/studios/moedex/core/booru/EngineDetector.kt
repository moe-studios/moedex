package moe.studios.moedex.core.booru

import moe.studios.moedex.core.model.Engine
import moe.studios.moedex.core.net.BooruException
import moe.studios.moedex.core.net.Http
import moe.studios.moedex.core.net.asArray
import moe.studios.moedex.core.net.asObject
import moe.studios.moedex.core.net.lenientJson
import moe.studios.moedex.core.net.objects
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Guesses a site's engine by asking each API for one post, most distinctive first. */
class EngineDetector(http: Http) {

    private val http = Http(http.client.newBuilder().callTimeout(10, TimeUnit.SECONDS).build())

    private class Probe(val engine: Engine, val path: String, val accepts: (status: Int?, body: String) -> Boolean)

    private val probes = listOf(
        // Moekura answers Danbooru's API too, so it goes first.
        Probe(Engine.Moekura, "api/v1/posts?limit=1") { _, body ->
            json(body).asObject()?.let { it.containsKey("posts") && it.containsKey("count") } == true
        },
        Probe(Engine.Szurubooru, "api/info") { _, body ->
            json(body).asObject()?.containsKey("postCount") == true
        },
        Probe(Engine.Danbooru, "posts.json?limit=1") { _, body ->
            json(body).asArray()?.let { it.isEmpty() || it.objects().first().containsKey("tag_string") } == true
        },
        Probe(Engine.Moebooru, "post.json?limit=1") { _, body ->
            json(body).asArray()?.objects()?.firstOrNull()?.let { "jpeg_url" in it || "preview_url" in it } == true
        },
        Probe(Engine.Gelbooru, "index.php?page=dapi&s=post&q=index&limit=1") { status, body ->
            // gelbooru.com refuses visitors without a key, which still tells us what it is.
            status == 401 || body.trimStart().let { it.startsWith("<?xml") || it.startsWith("<posts") } && "<posts" in body
        },
        Probe(Engine.Shimmie2, "api/danbooru/find_posts?limit=1") { _, body -> "<posts" in body },
    )

    /** The engine at [url], or null when none of the APIs answered. */
    suspend fun detect(url: String): Engine? {
        val base = url.trimEnd('/')
        for (probe in probes) {
            val request = Request.Builder().url("$base/${probe.path}".toHttpUrl())
                .header("Accept", "application/json, application/xml;q=0.9, */*;q=0.8")
                .get()
                .build()
            val matched = try {
                probe.accepts(200, http.text(request))
            } catch (e: BooruException) {
                e.status != null && probe.accepts(e.status, "")
            } catch (_: Exception) {
                false
            }
            if (matched) return probe.engine
        }
        return null
    }

    private fun json(body: String) = runCatching { lenientJson.parseToJsonElement(body) }.getOrNull()
}
