package moe.studios.moedex.core.booru

import kotlinx.coroutines.runBlocking
import moe.studios.moedex.core.model.Engine
import moe.studios.moedex.core.model.Site
import moe.studios.moedex.core.net.Http
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * Talks to real sites, so it only runs when asked: `MOEDEX_LIVE=1 ./gradlew testDebugUnitTest`.
 * Moekura and Szurubooru have no public instance; point these at your own with
 * MOEDEX_MOEKURA_URL (and MOEDEX_MOEKURA_KEY) and MOEDEX_SZURU_URL (and MOEDEX_SZURU_USER and
 * MOEDEX_SZURU_PASSWORD).
 */
class LiveSitesTest {

    private val http = Http(Http.createClient("Moedex/test (+https://github.com/moe-studios/moedex)"))

    @Before
    fun onlyWhenAsked() {
        assumeTrue("Set MOEDEX_LIVE=1 to talk to real sites", System.getenv("MOEDEX_LIVE") == "1")
    }

    private fun client(engine: Engine, url: String, username: String = "", secret: String = "") =
        BooruClient.create(Site("live", url, engine, url, username, secret), http)

    /** Two pages without repeats, suggestions, and a post's notes and comments where the engine has them. */
    private fun exercise(client: BooruClient, query: String, term: String) = runBlocking {
        println("${client.site.engine} ${client.site.url}: ${client.verify()}")
        val first = client.posts(query, null, 10)
        assertTrue("first page is empty", first.posts.isNotEmpty())
        assertTrue("posts have files", first.posts.any { it.displayUrl(false) != null && it.previewUrl != null })
        assertNotNull("there's a next page", first.next)
        val second = client.posts(query, first.next, 10)
        assertTrue("second page repeats the first", second.posts.none { post -> first.posts.any { it.id == post.id } })

        if (client.capabilities.autocomplete) {
            val suggestions = client.autocomplete(term)
            println("  suggestions for $term: ${suggestions.take(5).map { "${it.name} (${it.category}, ${it.count})" }}")
            assertTrue("no suggestions for $term", suggestions.isNotEmpty())
        }
        val post = first.posts.first()
        if (client.capabilities.notes) println("  notes on #${post.id}: ${client.notes(post).size}")
        if (client.capabilities.comments) println("  comments on #${post.id}: ${client.comments(post.id).size}")
        if (client.capabilities.pools) {
            val pools = client.pools("", null)
            println("  pools: ${pools.pools.take(3).map { "${it.displayName} (${it.postCount})" }}")
        }
        val details = client.tagDetails(post.tags.take(5).map { it.name })
        if (details.isNotEmpty()) println("  tag details: ${details.values.map { "${it.name}=${it.category}" }}")
        println("  first post: #${post.id} ${post.kind} ${post.rating} ${post.width}x${post.height} ${post.tags.size} tags ${post.displayUrl(false)}")
    }

    @Test
    fun danbooru() = exercise(client(Engine.Danbooru, "https://safebooru.donmai.us"), "cat_ears", "cat")

    @Test
    fun gelbooruLegacy() = exercise(client(Engine.Gelbooru, "https://safebooru.org"), "cat_ears", "cat")

    @Test
    fun moebooru() = exercise(client(Engine.Moebooru, "https://yande.re"), "rating:s", "nekomimi")

    @Test
    fun konachan() = exercise(client(Engine.Moebooru, "https://konachan.net"), "", "cat")

    @Test
    fun shimmie() = exercise(client(Engine.Shimmie2, "https://shimmie.shishnet.org"), "", "a")

    @Test
    fun moekura() {
        val url = System.getenv("MOEDEX_MOEKURA_URL")
        assumeTrue("Set MOEDEX_MOEKURA_URL", url != null)
        val key = System.getenv("MOEDEX_MOEKURA_KEY").orEmpty()
        val site = runBlocking {
            val base = client(Engine.Moekura, url!!)
            if (key.isEmpty()) base.site else base.prepareLogin("", key, "")
        }
        val client = BooruClient.create(site, http)
        exercise(client, "", "cat")
        if (key.isNotEmpty()) runBlocking {
            val post = client.posts("", null, 1).posts.single()
            assertEquals(true, client.setFavorite(post, true).favorited)
            assertEquals(true, client.reactions(post)?.favorited)
            assertEquals(false, client.setFavorite(post, false).favorited)
            assertEquals(1, client.vote(post, 1).vote)
            assertEquals(0, client.vote(post, 0).vote)
        }
    }

    @Test
    fun szurubooru() {
        val url = System.getenv("MOEDEX_SZURU_URL")
        assumeTrue("Set MOEDEX_SZURU_URL", url != null)
        val user = System.getenv("MOEDEX_SZURU_USER").orEmpty()
        val password = System.getenv("MOEDEX_SZURU_PASSWORD").orEmpty()
        val site = runBlocking {
            val base = client(Engine.Szurubooru, url!!)
            if (user.isEmpty()) base.site else base.prepareLogin(user, password, "")
        }
        val client = BooruClient.create(site, http)
        exercise(client, "", "c")
        if (site.isLoggedIn) runBlocking {
            val post = client.posts("", null, 1).posts.single()
            assertEquals(true, client.setFavorite(post, true).favorited)
            assertEquals(false, client.setFavorite(post, false).favorited)
            assertEquals(1, client.vote(post, 1).vote)
            client.addComment(post.id, "Hello from Moedex")
            assertTrue(client.comments(post.id).any { it.body == "Hello from Moedex" })
        }
    }
}
