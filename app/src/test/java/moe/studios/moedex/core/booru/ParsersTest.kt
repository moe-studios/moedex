package moe.studios.moedex.core.booru

import kotlinx.serialization.json.JsonObject
import moe.studios.moedex.core.model.MediaKind
import moe.studios.moedex.core.model.PostStatus
import moe.studios.moedex.core.model.Rating
import moe.studios.moedex.core.model.TagCategory
import moe.studios.moedex.core.net.lenientJson
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Parsing of each engine's answers, from responses trimmed from real sites. */
class ParsersTest {

    private fun obj(text: String) = lenientJson.parseToJsonElement(text) as JsonObject

    @Test
    fun danbooruPost() {
        val post = DanbooruClient.parsePost(
            obj(
                """
                {"id":12429648,"created_at":"2026-10-22T17:00:33.866-04:00","score":3,"source":"https://i.pximg.net/a.jpg",
                 "md5":"dcfc93da","rating":"g","image_width":1337,"image_height":1895,"fav_count":2,"file_ext":"jpg",
                 "last_noted_at":null,"parent_id":null,"has_children":false,"file_size":720645,"is_pending":false,
                 "is_flagged":true,"is_deleted":false,"has_active_children":true,
                 "media_asset":{"variants":[
                   {"type":"180x180","url":"https://cdn.donmai.us/180x180/dc.jpg"},
                   {"type":"360x360","url":"https://cdn.donmai.us/360x360/dc.jpg"},
                   {"type":"sample","url":"https://cdn.donmai.us/sample/dc.jpg"}]},
                 "tag_string_general":"1girl long_hair","tag_string_character":"","tag_string_copyright":"original",
                 "tag_string_artist":"catcar0983","tag_string_meta":"highres",
                 "file_url":"https://cdn.donmai.us/original/dc.jpg","large_file_url":"https://cdn.donmai.us/sample/dc.jpg",
                 "preview_file_url":"https://cdn.donmai.us/180x180/dc.jpg"}
                """,
            ),
        )!!
        assertEquals(12429648L, post.id)
        assertEquals("https://cdn.donmai.us/360x360/dc.jpg", post.previewUrl)
        assertEquals("https://cdn.donmai.us/sample/dc.jpg", post.displayUrl(preferOriginal = false))
        assertEquals("https://cdn.donmai.us/original/dc.jpg", post.displayUrl(preferOriginal = true))
        assertEquals(Rating.General, post.rating)
        assertEquals(PostStatus.Flagged, post.status)
        assertTrue(post.hasChildren)
        assertEquals(false, post.hasNotes)
        assertEquals(
            listOf("catcar0983" to TagCategory.Artist, "original" to TagCategory.Copyright, "1girl" to TagCategory.General),
            post.tags.take(3).map { it.name to it.category },
        )
        assertEquals(TagCategory.Meta, post.tags.last().category)
    }

    @Test
    fun danbooruUgoiraPlaysItsWebmSample() {
        val post = DanbooruClient.parsePost(
            obj("""{"id":1,"file_ext":"zip","file_url":"https://x/a.zip","large_file_url":"https://x/sample/a.webm","rating":"s"}"""),
        )!!
        assertEquals(MediaKind.Video, post.kind)
        assertEquals("https://x/sample/a.webm", post.displayUrl(preferOriginal = true))
    }

    @Test
    fun danbooruPagesByIdUnlessOrdered() {
        assertTrue(DanbooruClient.sortsById("cat -dog"))
        assertTrue(DanbooruClient.sortsById(""))
        assertFalse(DanbooruClient.sortsById("cat order:score"))
        assertFalse(DanbooruClient.sortsById("ordfav:alice"))
    }

    @Test
    fun gelbooruLegacyArray() {
        val base = "https://safebooru.org".toHttpUrl()
        val posts = GelbooruClient.parsePosts(
            """
            [{"preview_url":"https:\/\/safebooru.org\/thumbnails\/1621\/thumbnail_4a4b.jpg",
              "sample_url":"https:\/\/safebooru.org\/samples\/1621\/sample_4a4b.jpg",
              "file_url":"https:\/\/safebooru.org\/images\/1621\/4a4b.jpg","directory":1621,"hash":"a09e0f05",
              "width":2480,"height":3508,"id":7254877,"image":"4a4b.jpg","change":1792701037,"owner":"danbooru",
              "parent_id":0,"rating":"general","sample":true,"score":null,"tags":"jack-o&#039;-lantern blonde_hair",
              "source":"","status":"active","has_notes":false,"comment_count":0}]
            """,
            base,
        )
        val post = posts.single()
        assertEquals(7254877L, post.id)
        assertEquals("https://safebooru.org/samples/1621/sample_4a4b.jpg", post.sampleUrl)
        assertEquals("jpg", post.fileExt)
        assertEquals(Rating.General, post.rating)
        assertNull(post.parentId)
        assertNull(post.score)
        assertNull(post.source)
        assertEquals("a09e0f05", post.md5)
        assertEquals(1792701037L, post.createdAt?.epochSecond)
        assertEquals(listOf("jack-o'-lantern", "blonde_hair"), post.tags.map { it.name })
    }

    @Test
    fun gelbooruWrappedObjectWithoutSample() {
        val posts = GelbooruClient.parsePosts(
            """
            {"@attributes":{"limit":1,"offset":0,"count":5},"post":[{"id":9,"created_at":"Thu Oct 22 16:59:42 -0500 2026",
              "score":"12","width":"100","height":"50","md5":"abc","directory":"ab\/cd","image":"abc.png","rating":"explicit",
              "file_url":"https://img.gelbooru.com/images/ab/cd/abc.png","sample_url":"","sample":0,
              "preview_url":"https://img.gelbooru.com/thumbnails/ab/cd/thumbnail_abc.jpg","tags":"cat","has_children":"true",
              "parent_id":"0","status":"active","has_notes":"true"}]}
            """,
            "https://gelbooru.com".toHttpUrl(),
        )
        val post = posts.single()
        assertNull(post.sampleUrl)
        assertEquals(Rating.Explicit, post.rating)
        assertEquals(12, post.score)
        assertTrue(post.hasChildren)
        assertEquals(true, post.hasNotes)
        assertEquals(1792706382L, post.createdAt?.epochSecond)
    }

    @Test
    fun gelbooruEmptyAnswers() {
        val base = "https://gelbooru.com".toHttpUrl()
        assertTrue(GelbooruClient.parsePosts("", base).isEmpty())
        assertTrue(GelbooruClient.parsePosts("[]", base).isEmpty())
        assertTrue(GelbooruClient.parsePosts("""{"@attributes":{"limit":40,"offset":0,"count":0}}""", base).isEmpty())
    }

    @Test
    fun gelbooruXmlTags() {
        val tags = GelbooruClient.parseTags(
            """<?xml version="1.0" encoding="UTF-8"?><tags type="array"><tag type="0" count="2" name="catch_that_man" ambiguous="false" id="29953"/>
            <tag type="4" count="1" name="cathy_taymor" ambiguous="false" id="71447"/></tags>""",
        )
        assertEquals(listOf("catch_that_man", "cathy_taymor"), tags.map { it.name })
        assertEquals(listOf(TagCategory.General, TagCategory.Character), tags.map { it.category })
        assertEquals(2, tags.first().count)
    }

    @Test
    fun moebooruVersionTwoGroupsTags() {
        val posts = MoebooruClient.parsePosts(
            lenientJson.parseToJsonElement(
                """
                {"posts":[{"id":1271103,"tags":"animal_ears maid p_(p25234112)","created_at":1792702680,"author":"tagme",
                  "source":"https://www.fanbox.cc/x","score":0,"md5":"dda1","file_size":2979713,"file_ext":"png",
                  "file_url":"https://files.yande.re/image/dda1/a.png","preview_url":"https://assets.yande.re/data/preview/dd/a1/dda1.jpg",
                  "sample_url":"https://files.yande.re/sample/dda1/a.jpg","rating":"s","has_children":false,"parent_id":null,
                  "status":"active","width":2068,"height":2741,"last_noted_at":0}],
                 "pool_posts":[],"pools":[],"tags":{"animal_ears":"general","maid":"general","p_(p25234112)":"artist"}}
                """,
            ),
        )
        val post = posts.single()
        assertEquals(Rating.General, post.rating)
        assertEquals("https://files.yande.re/sample/dda1/a.jpg", post.sampleUrl)
        assertEquals(TagCategory.Artist, post.tags.single { it.name == "p_(p25234112)" }.category)
        assertEquals(false, post.hasNotes)
        assertEquals(1792702680L, post.createdAt?.epochSecond)
    }

    @Test
    fun moebooruPlainArrayLeavesTagsUncategorised() {
        val posts = MoebooruClient.parsePosts(
            lenientJson.parseToJsonElement("""[{"id":5,"tags":"a b","file_url":"https://k/x.jpg","sample_url":"https://k/x.jpg","rating":"q"}]"""),
        )
        val post = posts.single()
        assertNull("A sample that is the file itself isn't a sample", post.sampleUrl)
        assertEquals("jpg", post.fileExt)
        assertTrue(post.tags.all { it.category == TagCategory.Unknown })
    }

    @Test
    fun moebooruPasswordHashes() {
        assertEquals("1fc0adf8544b5cb927ac1895f8e67c042e6e8dba", MoebooruClient.passwordHash("hunter2", konachan = false))
        assertEquals("80a114d2973833fb8d6c18ef9274b4b9597b4a2a", MoebooruClient.passwordHash("hunter2", konachan = true))
    }

    @Test
    fun shimmieXmlWithRelativeLinks() {
        val posts = ShimmieClient.parsePosts(
            """<posts count='479' offset='0'><post id='7487201' md5='4ac19ddc' file_name='4ac19ddc.png'
            file_url='https://r34i.paheal-cdn.net/4a/c1/4ac19ddc' height='583' width='979'
            preview_url='/_thumbs/4ac19ddc/thumb.jpg' rating='?' date='2026-10-22 08:55:53'
            tags='Cat artist:kurzaen mewgenics' score='0' author='someone'></post></posts>""",
            "https://booru.example.com/shimmie".toHttpUrl(),
        )
        val post = posts.single()
        assertEquals("png", post.fileExt)
        assertEquals(MediaKind.Image, post.kind)
        assertEquals("https://booru.example.com/_thumbs/4ac19ddc/thumb.jpg", post.previewUrl)
        assertEquals(Rating.Unknown, post.rating)
        assertEquals(TagCategory.Artist, post.tags.single { it.name == "artist:kurzaen" }.category)
        assertEquals(1792659353L, post.createdAt?.epochSecond)
    }

    @Test
    fun szurubooruPostResolvesDataLinks() {
        val post = SzurubooruClient.parsePost(
            obj(
                """
                {"id":42,"safety":"sketchy","type":"video","mimeType":"video/webm","canvasWidth":640,"canvasHeight":360,
                 "contentUrl":"data/posts/42_abc.webm","thumbnailUrl":"data/generated-thumbnails/42_abc.jpg",
                 "tags":[{"names":["cat","neko"],"category":"default","usages":10},{"names":["someone"],"category":"artist","usages":3}],
                 "score":2,"ownScore":1,"ownFavorite":true,"favoriteCount":4,"commentCount":1,"noteCount":0,
                 "user":{"name":"alice"},"creationTime":"2026-01-02T03:04:05.000000Z","checksumMD5":"ff"}
                """,
            ),
            "https://szuru.example.com".toHttpUrl(),
        )!!
        assertEquals("https://szuru.example.com/data/posts/42_abc.webm", post.fileUrl)
        assertEquals("https://szuru.example.com/data/posts/42_abc.webm", post.displayUrl(preferOriginal = false))
        assertEquals(MediaKind.Video, post.kind)
        assertEquals(Rating.Questionable, post.rating)
        assertEquals(listOf("cat" to TagCategory.General, "someone" to TagCategory.Artist), post.tags.map { it.name to it.category })
        assertEquals(true, post.favorited)
        assertEquals(1, post.ownVote)
        assertEquals(false, post.hasNotes)
    }

    @Test
    fun szurubooruTokenHeaderAndEscaping() {
        assertEquals("Token YWxpY2U6dG9rLTEyMw==", SzurubooruClient.tokenHeader("alice", "tok-123"))
        assertEquals("""a\:b\\c""", SzurubooruClient.escape("""a:b\c"""))
    }

    @Test
    fun moekuraPostPicksAThumbnailAndSample() {
        val post = MoekuraClient.parsePost(
            obj(
                """
                {"id":7,"rating":"q","status":"pending","locks":[],"source":"","description":"","parent_id":3,"score":5,
                 "fav_count":1,"comment_count":2,"note_count":1,"uploader":"some_one","created_at":"2026-10-01T10:00:00Z",
                 "tags":[{"name":"cat","category":"general"},{"name":"alice","category":"artist"},{"name":"wip","category":"progress"}],
                 "file":{"url":"https://b.example/files/a.png","media_type":"png","width":2000,"height":1000,"size":1234,
                   "frames":1,"has_audio":false,"sha256":"00","md5":"11","processed":true},
                 "variants":[{"kind":"thumb-150","url":"https://b.example/t150.webp","format":"webp","width":150,"height":75,"size":1},
                   {"kind":"thumb-360","url":"https://b.example/t360.webp","format":"webp","width":360,"height":180,"size":1},
                   {"kind":"thumb-720","url":"https://b.example/t720.webp","format":"webp","width":720,"height":360,"size":1},
                   {"kind":"sample","url":"https://b.example/sample.jpg","format":"jpeg","width":1500,"height":750,"size":1}]}
                """,
            ),
        )!!
        assertEquals("https://b.example/t360.webp", post.previewUrl)
        assertEquals("https://b.example/sample.jpg", post.sampleUrl)
        assertEquals(PostStatus.Pending, post.status)
        assertEquals(Rating.Questionable, post.rating)
        assertEquals(3L, post.parentId)
        assertEquals("some one", post.uploader)
        assertEquals(TagCategory.Other, post.tags.single { it.name == "wip" }.category)
        assertEquals(true, post.hasNotes)
    }

    @Test
    fun moekuraAnimatedWebpIsAnimated() {
        val post = MoekuraClient.parsePost(
            obj("""{"id":8,"rating":"g","status":"active","tags":[],"variants":[],"file":{"url":"https://b/x.webp","media_type":"webp","width":1,"height":1,"frames":12}}"""),
        )!!
        assertEquals(MediaKind.Animated, post.kind)
        assertEquals("https://b/x.webp", post.displayUrl(preferOriginal = false))
    }
}
