package moe.studios.moedex.core.net

import moe.studios.moedex.core.booru.ContentFilter
import moe.studios.moedex.core.booru.dtextToPlain
import moe.studios.moedex.core.model.MediaKind
import moe.studios.moedex.core.model.Post
import moe.studios.moedex.core.model.Rating
import moe.studios.moedex.core.model.Site
import moe.studios.moedex.core.model.Tag
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParsingTest {

    @Test
    fun datesInEveryEnginesFormat() {
        assertEquals(1792702680L, parseDate("1792702680")?.epochSecond)
        assertEquals(1792702833L, parseDate("2026-10-22T17:00:33.866-04:00")?.epochSecond)
        assertEquals(1792706382L, parseDate("Thu Oct 22 16:59:42 -0500 2026")?.epochSecond)
        assertEquals(1792659353L, parseDate("2026-10-22 08:55:53")?.epochSecond)
        assertNull(parseDate("0"))
        assertNull(parseDate("someday"))
    }

    @Test
    fun linksResolveAgainstTheSiteRoot() {
        val base = "https://example.com/booru".toHttpUrl()
        assertEquals("https://example.com/booru/data/a.jpg", base.resolveLink("data/a.jpg"))
        assertEquals("https://example.com/_images/a.jpg", base.resolveLink("/_images/a.jpg"))
        assertEquals("https://cdn.example.net/a.jpg", base.resolveLink("//cdn.example.net/a.jpg"))
        assertEquals("https://other.example/a.jpg", base.resolveLink("https://other.example/a.jpg"))
        assertNull(base.resolveLink(""))
    }

    @Test
    fun siteAddressesAreTidied() {
        assertEquals("https://danbooru.donmai.us", Site.normalizeUrl(" danbooru.donmai.us/ "))
        assertEquals("http://192.168.1.5:8080/booru", Site.normalizeUrl("http://192.168.1.5:8080/booru/"))
        assertEquals("https://example.com", Site.normalizeUrl("https://example.com:443"))
        assertNull(Site.normalizeUrl(""))
    }

    @Test
    fun localNetworkHosts() {
        listOf("192.168.1.5", "10.0.2.2", "172.20.0.1", "127.0.0.1", "nas", "booru.local", "pi.home.arpa", "[fd00::1]", "100.80.1.2")
            .forEach { assertTrue(it, Site.isLocalHost(it)) }
        listOf("danbooru.donmai.us", "8.8.8.8", "172.32.0.1", "192.169.0.1", "[2001:db8::1]")
            .forEach { assertFalse(it, Site.isLocalHost(it)) }
    }

    @Test
    fun htmlEntities() {
        assertEquals("jack-o'-lantern & <3", "jack-o&#039;-lantern &amp; &lt;3".unescapeHtmlEntities())
        assertEquals("é", "&#xe9;".unescapeHtmlEntities())
    }

    @Test
    fun xmlFieldsFromAttributesOrChildren() {
        val root = parseXml("<posts><post id='1'><tags>a b</tags></post></posts>")
        val fields = root.children("post").single().fields()
        assertEquals("1", fields["id"])
        assertEquals("a b", fields["tags"])
    }

    @Test
    fun dtextBecomesPlainText() {
        assertEquals(
            "> earlier words\nsee this and cat",
            dtextToPlain("[quote]earlier words[/quote]\nsee \"this\":[https://x.example] and [[cat]]"),
        )
        assertEquals("bold", dtextToPlain("[b]bold[/b]"))
        assertEquals("Fans\n• one\n• two", dtextToPlain("h5#fans. Fans\n* one\n** two"))
    }

    private fun post(vararg tags: String, rating: Rating = Rating.General) = Post(
        id = 1, previewUrl = null, sampleUrl = null, fileUrl = null, width = 1, height = 1, fileExt = "jpg",
        kind = MediaKind.Image, rating = rating, tags = tags.map { Tag(it) },
    )

    @Test
    fun blacklistRules() {
        val filter = ContentFilter("spoilers\nrating:e -solo\n# a comment\n-everything", setOf(Rating.Questionable))
        assertTrue(filter.hides(post("spoilers", "cat")))
        assertTrue(filter.hides(post("cat", rating = Rating.Explicit)))
        assertFalse(filter.hides(post("solo", rating = Rating.Explicit)))
        assertTrue(filter.hides(post("cat", rating = Rating.Questionable)))
        assertFalse("A rule of only exclusions is ignored", filter.hides(post("cat")))
        assertTrue(ContentFilter.None.isEmpty)
    }

    @Test
    fun ratingsFromEveryEngine() {
        assertEquals(Rating.General, Rating.parse("safe"))
        assertEquals(Rating.Sensitive, Rating.parse("s"))
        assertEquals(Rating.Questionable, Rating.parse("sketchy"))
        assertEquals(Rating.Explicit, Rating.parse("unsafe"))
        assertEquals(Rating.Unknown, Rating.parse("?"))
    }

    @Test
    fun errorMessagesFromEveryEngine() {
        assertEquals("Choose a rating.", Http.errorMessage(422, """{"error":{"status":422,"message":"Choose a rating."}}"""))
        assertEquals("Invalid password.", Http.errorMessage(401, """{"name":"AuthError","title":"Authentication error","description":"Invalid password."}"""))
        assertEquals("Too many requests; try again in a moment (429).", Http.errorMessage(429, "<html></html>"))
    }
}
