package moe.studios.moedex.core.booru

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.studios.moedex.core.model.MediaKind
import moe.studios.moedex.core.model.Post
import moe.studios.moedex.core.model.PostPage
import moe.studios.moedex.core.model.Rating
import moe.studios.moedex.core.model.Site
import moe.studios.moedex.core.model.Tag
import moe.studios.moedex.core.model.TagCategory
import moe.studios.moedex.core.net.Http
import moe.studios.moedex.core.net.asObject
import moe.studios.moedex.core.net.children
import moe.studios.moedex.core.net.fields
import moe.studios.moedex.core.net.int
import moe.studios.moedex.core.net.orNullIfBlank
import moe.studios.moedex.core.net.parseDate
import moe.studios.moedex.core.net.parseXml
import moe.studios.moedex.core.net.resolveLink
import moe.studios.moedex.core.net.str
import okhttp3.HttpUrl
import okhttp3.Request

/** Shimmie2, through the Danbooru 1 API its danbooru_api extension serves. */
class ShimmieClient(override val site: Site, private val http: Http) : BooruClient {

    override val capabilities = Capabilities()

    override val metatagHints = listOf(
        "order:score_desc", "order:id_asc", "rating=s", "score>=10", "size>=1920x1080", "poster=", "favorited_by=",
    )

    override suspend fun posts(query: String, page: String?, limit: Int): PostPage {
        val number = page?.toIntOrNull() ?: 1
        val url = site.httpUrl.newBuilder().addPathSegments("api/danbooru/find_posts")
            .addQueryParameter("tags", query)
            .addQueryParameter("limit", limit.coerceIn(1, 100).toString())
            .addQueryParameter("page", number.toString())
            .build()
        val posts = parsePosts(http.text(Request.Builder().url(url).get().build()), site.httpUrl)
        return PostPage(posts, if (posts.isEmpty()) null else (number + 1).toString())
    }

    override suspend fun autocomplete(term: String): List<Tag> {
        val url = site.httpUrl.newBuilder().addPathSegments("api/internal/autocomplete").addQueryParameter("s", term).build()
        val json = http.json(Request.Builder().url(url).get().build()).asObject() ?: return emptyList()
        return json.mapNotNull { (name, value) ->
            // Older Shimmie answers {tag: count}; newer {tag: {newtag, count}}, newtag being an alias's target.
            when (value) {
                is JsonPrimitive -> Tag(name, categoryOf(name), value.content.toIntOrNull())
                is JsonObject -> {
                    val target = value.str("newtag").orNullIfBlank()
                    Tag(target ?: name, categoryOf(target ?: name), value.int("count"), antecedent = if (target != null) name else null)
                }
                else -> null
            }
        }.sortedByDescending { it.count ?: 0 }.take(10)
    }

    override fun postUrl(post: Post): String = "${site.url}/post/view/${post.id}"

    override suspend fun verify(): String {
        posts("", null, 1)
        return "Connected"
    }

    companion object {
        private val prefixed = mapOf(
            "artist" to TagCategory.Artist,
            "character" to TagCategory.Character,
            "copyright" to TagCategory.Copyright,
            "series" to TagCategory.Copyright,
            "meta" to TagCategory.Meta,
        )

        /** Shimmie's tag_categories extension names tags "artist:someone"; others stay uncategorised. */
        internal fun categoryOf(tag: String): TagCategory =
            prefixed[tag.substringBefore(':', "").lowercase()] ?: TagCategory.Unknown

        internal fun parsePosts(body: String, base: HttpUrl): List<Post> {
            if (body.isBlank()) return emptyList()
            return parseXml(body).children("post").mapNotNull { element ->
                val row = element.fields()
                val id = row["id"]?.toLongOrNull() ?: return@mapNotNull null
                val fileUrl = base.resolveLink(row["file_url"])
                // Some sites serve files without an extension in the link; the file name has it.
                val ext = row["file_name"]?.substringAfterLast('.', "")?.lowercase().orNullIfBlank()
                    ?: fileUrl?.let(Post::extensionOf)
                Post(
                    id = id,
                    previewUrl = base.resolveLink(row["preview_url"]),
                    sampleUrl = null,
                    fileUrl = fileUrl,
                    width = row["width"]?.toIntOrNull() ?: 0,
                    height = row["height"]?.toIntOrNull() ?: 0,
                    fileExt = ext,
                    kind = MediaKind.fromExtension(ext),
                    rating = Rating.parseThreeLevel(row["rating"]),
                    tags = row["tags"].orEmpty().split(' ').filter { it.isNotEmpty() }.map { Tag(it, categoryOf(it)) },
                    score = row["score"]?.toIntOrNull(),
                    source = row["source"].orNullIfBlank(),
                    uploader = row["author"].orNullIfBlank(),
                    createdAt = parseDate(row["date"]),
                    md5 = row["md5"],
                )
            }
        }
    }
}
