package moe.studios.moedex.core.booru

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.studios.moedex.core.model.Comment
import moe.studios.moedex.core.model.MediaKind
import moe.studios.moedex.core.model.Note
import moe.studios.moedex.core.model.Pool
import moe.studios.moedex.core.model.PoolPage
import moe.studios.moedex.core.model.Post
import moe.studios.moedex.core.model.PostPage
import moe.studios.moedex.core.model.PostStatus
import moe.studios.moedex.core.model.Rating
import moe.studios.moedex.core.model.Reactions
import moe.studios.moedex.core.model.Site
import moe.studios.moedex.core.model.Tag
import moe.studios.moedex.core.model.TagCategory
import moe.studios.moedex.core.net.BooruException
import moe.studios.moedex.core.net.Http
import moe.studios.moedex.core.net.arr
import moe.studios.moedex.core.net.asArray
import moe.studios.moedex.core.net.asObject
import moe.studios.moedex.core.net.bool
import moe.studios.moedex.core.net.int
import moe.studios.moedex.core.net.long
import moe.studios.moedex.core.net.obj
import moe.studios.moedex.core.net.objects
import moe.studios.moedex.core.net.orNullIfBlank
import moe.studios.moedex.core.net.parseDate
import moe.studios.moedex.core.net.str
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.Request
import java.security.MessageDigest

/** Moebooru, the engine behind yande.re and Konachan. */
class MoebooruClient(override val site: Site, private val http: Http) : BooruClient {

    override val capabilities = Capabilities(
        comments = true,
        writeComments = site.isLoggedIn,
        notes = true,
        pools = true,
        favorite = site.isLoggedIn,
    )

    override val metatagHints = listOf(
        "order:score", "order:fav", "order:random", "rating:s", "-rating:e", "score:>50",
        "width:>=1920", "vote:3:", "user:", "pool:", "holds:false",
    )

    private val isKonachan = "konachan" in site.host

    private fun url(path: String, query: HttpUrl.Builder.() -> Unit = {}): HttpUrl =
        site.httpUrl.newBuilder().addPathSegments(path).apply(query).apply {
            if (site.isLoggedIn) {
                addQueryParameter("login", site.username)
                addQueryParameter("password_hash", site.secret)
            }
        }.build()

    private fun get(path: String, query: HttpUrl.Builder.() -> Unit = {}) = Request.Builder().url(url(path, query)).get().build()

    private fun postForm(path: String, form: FormBody) = Request.Builder().url(url(path)).post(form).build()

    override suspend fun posts(query: String, page: String?, limit: Int): PostPage {
        val number = page?.toIntOrNull() ?: 1
        val json = http.json(
            get("post.json") {
                addQueryParameter("tags", query)
                addQueryParameter("limit", limit.coerceIn(1, 100).toString())
                addQueryParameter("page", number.toString())
                // Version 2 adds each tag's type, so tags can be grouped like on the site.
                addQueryParameter("api_version", "2")
                addQueryParameter("include_tags", "1")
            },
        )
        val posts = parsePosts(json)
        return PostPage(posts, if (posts.isEmpty()) null else (number + 1).toString())
    }

    override suspend fun autocomplete(term: String): List<Tag> {
        val json = http.json(
            get("tag.json") {
                addQueryParameter("name", "$term*")
                addQueryParameter("order", "count")
                addQueryParameter("limit", "10")
            },
        )
        return json.asArray()?.objects()?.mapNotNull { item ->
            Tag(
                name = item.str("name") ?: return@mapNotNull null,
                category = categoryFromNumber(item.int("type"), isKonachan),
                count = item.int("count"),
            )
        }.orEmpty()
    }

    override suspend fun comments(postId: Long): List<Comment> {
        val json = http.json(get("comment.json") { addQueryParameter("post_id", postId.toString()) })
        return json.asArray()?.objects()?.mapNotNull { item ->
            Comment(
                id = item.long("id") ?: return@mapNotNull null,
                postId = postId,
                author = item.str("creator")?.replace('_', ' '),
                body = dtextToPlain(item.str("body").orEmpty()),
                isHtml = false,
                createdAt = parseDate(item.str("created_at")),
            )
        }.orEmpty().sortedBy { it.id }
    }

    override suspend fun addComment(postId: Long, body: String) {
        http.text(
            postForm(
                "comment/create.json",
                FormBody.Builder().add("comment[post_id]", postId.toString()).add("comment[body]", body).build(),
            ),
        )
    }

    override suspend fun notes(post: Post): List<Note> {
        val json = http.json(get("note.json") { addQueryParameter("post_id", post.id.toString()) })
        return json.asArray()?.objects()?.mapNotNull { item ->
            if (item.bool("is_active") == false) return@mapNotNull null
            Note(
                id = item.long("id") ?: return@mapNotNull null,
                x = item.int("x")?.toFloat() ?: return@mapNotNull null,
                y = item.int("y")?.toFloat() ?: return@mapNotNull null,
                width = item.int("width")?.toFloat() ?: return@mapNotNull null,
                height = item.int("height")?.toFloat() ?: return@mapNotNull null,
                body = item.str("body").orEmpty(),
                isHtml = true,
            )
        }.orEmpty()
    }

    override suspend fun pools(query: String, page: String?): PoolPage {
        val number = page?.toIntOrNull() ?: 1
        val json = http.json(
            get("pool.json") {
                query.trim().takeIf { it.isNotEmpty() }?.let { addQueryParameter("query", it) }
                addQueryParameter("page", number.toString())
            },
        )
        val pools = json.asArray()?.objects()?.mapNotNull { item ->
            Pool(
                id = item.long("id") ?: return@mapNotNull null,
                name = item.str("name") ?: return@mapNotNull null,
                postCount = item.int("post_count"),
                description = item.str("description").orNullIfBlank(),
                updatedAt = parseDate(item.str("updated_at")),
            )
        }.orEmpty()
        return PoolPage(pools, if (pools.isEmpty()) null else (number + 1).toString())
    }

    override suspend fun reactions(post: Post): Reactions? {
        if (!site.isLoggedIn) return null
        val favorited = runCatching { posts("id:${post.id} vote:3:${site.username}", null, 1).posts.isNotEmpty() }.getOrNull()
        return Reactions(favorited = favorited)
    }

    override suspend fun setFavorite(post: Post, favorite: Boolean): Reactions {
        // Moebooru keeps favorites as votes: 3 is a favorite, 0 takes it back.
        val json = http.json(
            postForm(
                "post/vote.json",
                FormBody.Builder().add("id", post.id.toString()).add("score", if (favorite) "3" else "0").build(),
            ),
        ).asObject()
        if (json?.bool("success") == false) throw BooruException(json.str("reason") ?: "The site refused the favorite.")
        return Reactions(favorited = favorite, score = json?.int("score"))
    }

    override fun favoritesQuery(): String? = if (site.isLoggedIn) "vote:3:${site.username} order:vote" else null

    override fun postUrl(post: Post): String = "${site.url}/post/show/${post.id}"

    override suspend fun verify(): String {
        posts("", null, 1)
        if (site.username.isBlank()) return "Connected"
        val users = http.json(get("user.json") { addQueryParameter("name", site.username) }).asArray()?.objects().orEmpty()
        if (users.none { it.str("name").equals(site.username, ignoreCase = true) }) {
            throw BooruException("There's no user named ${site.username} on this site.")
        }
        return "Found ${site.username}. The password is checked when you first favorite or comment."
    }

    override suspend fun prepareLogin(username: String, secretInput: String, userId: String): Site =
        site.copy(username = username.trim(), secret = passwordHash(secretInput, isKonachan), userId = "")

    companion object {
        /** Moebooru hashes the password with a salt each site picks; these are the two in wide use. */
        fun passwordHash(password: String, konachan: Boolean): String {
            val salted = if (konachan) "So-I-Heard-You-Like-Mupkids-?--$password--" else "choujin-steiner--$password--"
            return MessageDigest.getInstance("SHA-1").digest(salted.toByteArray()).joinToString("") { "%02x".format(it) }
        }

        internal fun categoryFromNumber(number: Int?, konachan: Boolean): TagCategory = when (number) {
            // yande.re's 5 is "circle" (artist groups); Konachan's is "style".
            5 -> if (konachan) TagCategory.Meta else TagCategory.Artist
            6 -> TagCategory.Meta
            else -> TagCategory.fromDanbooruNumber(number)
        }

        internal fun parsePosts(json: kotlinx.serialization.json.JsonElement): List<Post> {
            val wrapped = json.asObject()
            val items = (wrapped?.arr("posts") ?: json.asArray())?.objects()
                ?: throw BooruException("The site didn't answer with posts.")
            val types = wrapped?.obj("tags")?.mapValues { (_, value) -> (value as? JsonPrimitive)?.content }.orEmpty()
            return items.mapNotNull { parsePost(it, types) }
        }

        internal fun parsePost(item: JsonObject, tagTypes: Map<String, String?>): Post? {
            val id = item.long("id") ?: return null
            val fileUrl = item.str("file_url").orNullIfBlank()
            val ext = item.str("file_ext").orNullIfBlank() ?: fileUrl?.let(Post::extensionOf)
            val sampleUrl = item.str("sample_url").orNullIfBlank()?.takeIf { it != fileUrl }
            return Post(
                id = id,
                previewUrl = item.str("preview_url").orNullIfBlank(),
                sampleUrl = sampleUrl,
                fileUrl = fileUrl,
                width = item.int("width") ?: 0,
                height = item.int("height") ?: 0,
                fileExt = ext,
                kind = MediaKind.fromExtension(ext),
                rating = Rating.parseThreeLevel(item.str("rating")),
                tags = item.str("tags").orEmpty().split(' ').filter { it.isNotEmpty() }.map { name ->
                    Tag(name, if (tagTypes.isEmpty()) TagCategory.Unknown else TagCategory.fromName(tagTypes[name]))
                },
                fileSize = item.long("file_size"),
                score = item.int("score"),
                source = item.str("source").orNullIfBlank(),
                uploader = item.str("author").orNullIfBlank()?.replace('_', ' '),
                createdAt = parseDate(item.str("created_at")),
                md5 = item.str("md5"),
                status = when (item.str("status")) {
                    "pending" -> PostStatus.Pending
                    "flagged" -> PostStatus.Flagged
                    "deleted" -> PostStatus.Deleted
                    else -> PostStatus.Active
                },
                parentId = item.long("parent_id"),
                hasChildren = item.bool("has_children") ?: false,
                hasNotes = item.long("last_noted_at")?.let { it > 0 },
            )
        }
    }
}
