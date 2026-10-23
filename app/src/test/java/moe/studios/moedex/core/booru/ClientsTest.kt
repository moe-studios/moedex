package moe.studios.moedex.core.booru

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import moe.studios.moedex.core.model.Engine
import moe.studios.moedex.core.model.Site
import moe.studios.moedex.core.net.BooruException
import moe.studios.moedex.core.net.Http
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** The requests clients make and how they read the answers, against a local server. */
class ClientsTest {

    private lateinit var server: MockWebServer
    private val http = Http(OkHttpClient())

    @Before
    fun start() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun stop() {
        server.close()
    }

    private fun site(engine: Engine, username: String = "", secret: String = "", userId: String = "") =
        Site("id", "Test", engine, server.url("/").toString().trimEnd('/'), username, secret, userId)

    private fun json(body: String, code: Int = 200) =
        MockResponse.Builder().code(code).body(body).addHeader("Content-Type", "application/json").build()

    @Test
    fun danbooruSignsInWithBasicAuthAndPagesBeforeTheLastId() = runBlocking {
        server.enqueue(json("""[{"id":30,"rating":"g"},{"id":20,"rating":"g"}]"""))
        val client = DanbooruClient(site(Engine.Danbooru, "alice", "key"), http)
        val page = client.posts("cat", null, 2)
        assertEquals("b20", page.next)
        val request = server.takeRequest()
        assertEquals("/posts.json", request.url.encodedPath)
        assertEquals("cat", request.url.queryParameter("tags"))
        assertEquals("Basic YWxpY2U6a2V5", request.headers["Authorization"])
    }

    @Test
    fun danbooruErrorMessagesComeFromTheBody() = runBlocking {
        server.enqueue(json("""{"success":false,"error":"PostVote::Error","message":"You have already voted for this post"}""", 422))
        val client = DanbooruClient(site(Engine.Danbooru, "alice", "key"), http)
        try {
            client.posts("", null, 1)
            fail("Expected an error")
        } catch (e: BooruException) {
            assertEquals(422, e.status)
            assertEquals("You have already voted for this post", e.message)
        }
    }

    @Test
    fun gelbooruSendsCredentialsAndCountsFromZero() = runBlocking {
        server.enqueue(json("""{"@attributes":{"count":1},"post":[{"id":1,"file_url":"https://x/a.jpg","tags":"a"}]}"""))
        val client = GelbooruClient(site(Engine.Gelbooru, secret = "k", userId = "9"), http)
        val page = client.posts("a", "2", 40)
        assertEquals("3", page.next)
        val url = server.takeRequest().url
        assertEquals("dapi", url.queryParameter("page"))
        assertEquals("2", url.queryParameter("pid"))
        assertEquals("k", url.queryParameter("api_key"))
        assertEquals("9", url.queryParameter("user_id"))
    }

    @Test
    fun gelbooruExplainsAMissingKey() = runBlocking {
        server.enqueue(MockResponse.Builder().code(401).build())
        val client = GelbooruClient(site(Engine.Gelbooru), http)
        try {
            client.posts("", null, 1)
            fail("Expected an error")
        } catch (e: BooruException) {
            assertTrue(e.message!!.contains("API key"))
        }
    }

    @Test
    fun gelbooruReadsPastedCredentialLine() = runBlocking {
        val client = GelbooruClient(site(Engine.Gelbooru), http)
        val prepared = client.prepareLogin("", "&api_key=abc123&user_id=4567", "")
        assertEquals("abc123", prepared.secret)
        assertEquals("4567", prepared.userId)
        assertTrue(prepared.isLoggedIn)
    }

    @Test
    fun moebooruFavoritesByVotingThree() = runBlocking {
        server.enqueue(json("""{"success":true,"score":5,"post_id":1}"""))
        val client = MoebooruClient(site(Engine.Moebooru, "alice", "hash"), http)
        val post = MoebooruClient.parsePosts(kotlinx.serialization.json.Json.parseToJsonElement("""[{"id":1,"tags":""}]""")).single()
        val reactions = client.setFavorite(post, true)
        assertEquals(true, reactions.favorited)
        val request = server.takeRequest()
        assertEquals("/post/vote.json", request.url.encodedPath)
        assertEquals("alice", request.url.queryParameter("login"))
        assertEquals("hash", request.url.queryParameter("password_hash"))
        assertEquals("id=1&score=3", request.body?.utf8())
    }

    @Test
    fun szurubooruTradesAPasswordForAToken() = runBlocking {
        server.enqueue(json("""{"name":"InvalidAuth","title":"Authentication error","description":"Invalid token."}""", 401))
        server.enqueue(json("""{"token":"tok-123","enabled":true}"""))
        val client = SzurubooruClient(site(Engine.Szurubooru), http)
        val prepared = client.prepareLogin("alice", "hunter2", "")
        assertEquals("tok-123", prepared.secret)
        assertEquals("alice", prepared.username)
        server.takeRequest()
        val tokenRequest = server.takeRequest()
        assertEquals("/api/user-token/alice", tokenRequest.url.encodedPath)
        assertEquals("Basic YWxpY2U6aHVudGVyMg==", tokenRequest.headers["Authorization"])
    }

    @Test
    fun szurubooruPagesByOffsetUntilTheTotal() = runBlocking {
        server.enqueue(json("""{"query":"","offset":0,"limit":2,"total":3,"results":[{"id":3},{"id":2}]}"""))
        server.enqueue(json("""{"query":"","offset":2,"limit":2,"total":3,"results":[{"id":1}]}"""))
        val client = SzurubooruClient(site(Engine.Szurubooru), http)
        val first = client.posts("", null, 2)
        assertEquals("2", first.next)
        val second = client.posts("", first.next, 2)
        assertNull(second.next)
        assertEquals("application/json", server.takeRequest().headers["Accept"])
    }

    @Test
    fun moekuraUsesBearerKeysAndCursors() = runBlocking {
        server.enqueue(
            json(
                """{"posts":[{"id":5,"rating":"g","status":"active","tags":[],"variants":[],
                "file":{"url":"https://b/x.png","media_type":"png","width":1,"height":1}}],
                "count":{"value":1,"accuracy":"exact"},"next_page":"b5"}""",
            ),
        )
        val client = MoekuraClient(site(Engine.Moekura, "alice", "mka_secret"), http)
        val page = client.posts("cat", null, 20)
        assertEquals("b5", page.next)
        val request = server.takeRequest()
        assertEquals("/api/v1/posts", request.url.encodedPath)
        assertEquals("Bearer mka_secret", request.headers["Authorization"])
    }

    @Test
    fun moekuraVotesWithJson() = runBlocking {
        server.enqueue(json("""{"fav_count":1,"favorited":false,"score":4,"vote":1}"""))
        val client = MoekuraClient(site(Engine.Moekura, "alice", "mka_secret"), http)
        val post = MoekuraClient.parsePost(kotlinx.serialization.json.Json.parseToJsonElement("""{"id":5,"tags":[],"variants":[]}""") as kotlinx.serialization.json.JsonObject)!!
        val reactions = client.vote(post, 1)
        assertEquals(4, reactions.score)
        assertEquals(1, reactions.vote)
        val request = server.takeRequest()
        assertEquals("PUT", request.method)
        assertEquals("/api/v1/posts/5/vote", request.url.encodedPath)
        assertEquals("""{"score":1}""", request.body?.utf8())
    }

    @Test
    fun moekuraLearnsTheNameFromTheKey() = runBlocking {
        server.enqueue(json("""{"name":"alice","role":"Member","permissions":[],"is_bot":false}"""))
        val client = MoekuraClient(site(Engine.Moekura), http)
        val prepared = client.prepareLogin("", "mka_new", "")
        assertEquals("alice", prepared.username)
        assertEquals("ordfav:alice", MoekuraClient(prepared, http).favoritesQuery())
    }

    @Test
    fun detectorRecognisesMoekuraBeforeDanbooru() = runBlocking {
        server.enqueue(json("""{"posts":[],"count":{"value":0,"accuracy":"exact"}}"""))
        assertEquals(Engine.Moekura, EngineDetector(http).detect(server.url("/").toString()))
    }

    @Test
    fun detectorFallsThroughToShimmie() = runBlocking {
        // Moekura, Szurubooru, Danbooru, Moebooru and Gelbooru probes all miss.
        repeat(5) { server.enqueue(MockResponse.Builder().code(404).body("<html>nope</html>").build()) }
        server.enqueue(MockResponse.Builder().body("<posts count='0' offset='0'></posts>").build())
        assertEquals(Engine.Shimmie2, EngineDetector(http).detect(server.url("/").toString()))
    }
}
