package moe.studios.moedex.core.booru

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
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
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Moekura's own API under /api/v1 (see its /api/docs). */
class MoekuraClient(override val site: Site, private val http: Http) : BooruClient {

    override val capabilities = Capabilities(
        comments = true,
        writeComments = site.isLoggedIn,
        notes = true,
        pools = true,
        favorite = site.isLoggedIn,
        vote = site.isLoggedIn,
    )

    override val metatagHints = listOf(
        "order:rank", "order:score", "order:favcount", "order:random", "rating:g", "is:sfw", "-rating:e",
        "ordfav:", "user:", "pool:", "has:notes", "status:pending",
    )

    private fun api(path: String, query: HttpUrl.Builder.() -> Unit = {}, key: String = site.secret): Request.Builder {
        val url = site.httpUrl.newBuilder().addPathSegments("api/v1").addPathSegments(path).apply(query).build()
        return Request.Builder().url(url).apply {
            if (key.isNotBlank()) header("Authorization", "Bearer $key")
        }
    }

    private fun json(body: JsonObject) = body.toString().toRequestBody("application/json".toMediaType())

    override suspend fun posts(query: String, page: String?, limit: Int): PostPage {
        val json = http.json(
            api("posts", {
                addQueryParameter("tags", query)
                addQueryParameter("limit", limit.coerceIn(1, 200).toString())
                page?.let { addQueryParameter("page", it) }
            }).get().build(),
        ).asObject() ?: throw BooruException("The site didn't answer with posts.")
        val posts = json.arr("posts")?.objects()?.mapNotNull(::parsePost).orEmpty()
        return PostPage(posts, json.str("next_page").orNullIfBlank())
    }

    override suspend fun autocomplete(term: String): List<Tag> {
        val json = http.json(api("tags/autocomplete", { addQueryParameter("q", term) }).get().build())
        return json.asArray()?.objects()?.mapNotNull { item ->
            Tag(
                name = item.str("name") ?: return@mapNotNull null,
                category = TagCategory.fromName(item.str("category")),
                count = item.int("post_count"),
                antecedent = item.str("antecedent"),
            )
        }.orEmpty()
    }

    override suspend fun comments(postId: Long): List<Comment> {
        val json = http.json(api("comments", { addQueryParameter("post_id", postId.toString()) }).get().build()).asObject()
        return json?.arr("comments")?.objects()?.mapNotNull { item ->
            if (item.bool("is_deleted") == true) return@mapNotNull null
            Comment(
                id = item.long("id") ?: return@mapNotNull null,
                postId = postId,
                author = item.str("creator")?.replace('_', ' '),
                body = item.str("html") ?: item.str("body").orEmpty(),
                isHtml = item.str("html") != null,
                createdAt = parseDate(item.str("created_at")),
                score = item.int("score"),
            )
        }.orEmpty().sortedBy { it.id }
    }

    override suspend fun addComment(postId: Long, body: String) {
        http.text(api("posts/$postId/comments").post(json(buildJsonObject { put("body", body) })).build())
    }

    override suspend fun notes(post: Post): List<Note> {
        val json = http.json(api("posts/${post.id}/notes").get().build())
        return json.asArray()?.objects()?.mapNotNull { item ->
            if (item.bool("is_active") == false) return@mapNotNull null
            Note(
                id = item.long("id") ?: return@mapNotNull null,
                x = item.int("x")?.toFloat() ?: return@mapNotNull null,
                y = item.int("y")?.toFloat() ?: return@mapNotNull null,
                width = item.int("width")?.toFloat() ?: return@mapNotNull null,
                height = item.int("height")?.toFloat() ?: return@mapNotNull null,
                body = item.str("html") ?: item.str("body").orEmpty(),
                isHtml = item.str("html") != null,
            )
        }.orEmpty()
    }

    override suspend fun pools(query: String, page: String?): PoolPage {
        val json = http.json(
            api("pools", {
                query.trim().takeIf { it.isNotEmpty() }?.let { addQueryParameter("name", "*${it.replace(' ', '_')}*") }
                page?.let { addQueryParameter("page", it) }
            }).get().build(),
        ).asObject() ?: throw BooruException("The site didn't answer with pools.")
        val pools = json.arr("pools")?.objects()?.mapNotNull { item ->
            if (item.bool("is_deleted") == true) return@mapNotNull null
            Pool(
                id = item.long("id") ?: return@mapNotNull null,
                name = item.str("name") ?: return@mapNotNull null,
                postCount = item.int("post_count"),
                description = item.str("description").orNullIfBlank()?.let(::dtextToPlain),
                category = item.str("category"),
                updatedAt = parseDate(item.str("updated_at")),
            )
        }.orEmpty()
        return PoolPage(pools, json.str("next_page").orNullIfBlank())
    }

    override fun poolQuery(pool: Pool): String = "ordpool:${pool.id}"

    override suspend fun reactions(post: Post): Reactions? {
        if (!site.isLoggedIn || site.username.isBlank()) return null
        val favorited = runCatching { posts("id:${post.id} fav:${site.username}", null, 1).posts.isNotEmpty() }.getOrNull()
        return Reactions(favorited = favorited)
    }

    override suspend fun setFavorite(post: Post, favorite: Boolean): Reactions {
        val builder = api("posts/${post.id}/favorite")
        val request = (if (favorite) builder.put(json(JsonObject(emptyMap()))) else builder.delete()).build()
        return reactionsOf(http.json(request).asObject())
    }

    override suspend fun vote(post: Post, score: Int): Reactions {
        val request = api("posts/${post.id}/vote").put(json(buildJsonObject { put("score", score) })).build()
        return reactionsOf(http.json(request).asObject())
    }

    private fun reactionsOf(json: JsonObject?) = Reactions(
        favorited = json?.bool("favorited"),
        favCount = json?.int("fav_count"),
        score = json?.int("score"),
        vote = json?.int("vote"),
    )

    override fun favoritesQuery(): String? =
        if (site.isLoggedIn && site.username.isNotBlank()) "ordfav:${site.username}" else null

    override fun postUrl(post: Post): String = "${site.url}/posts/${post.id}"

    override suspend fun verify(): String {
        if (site.isLoggedIn) {
            val me = http.json(api("me").get().build()).asObject()
            val name = me?.str("name") ?: throw BooruException("The API key wasn't accepted.")
            return "Signed in as $name" + (me.str("role")?.let { " ($it)" } ?: "")
        }
        posts("", null, 1)
        return "Connected"
    }

    override suspend fun prepareLogin(username: String, secretInput: String, userId: String): Site {
        val key = secretInput.trim()
        val me = http.json(api("me", key = key).get().build()).asObject()
        val name = me?.str("name") ?: throw BooruException("The API key wasn't accepted.")
        return site.copy(username = name, secret = key, userId = "")
    }

    companion object {
        internal fun parsePost(item: JsonObject): Post? {
            val id = item.long("id") ?: return null
            val file = item.obj("file")
            val variants = item.arr("variants")?.objects().orEmpty()
            val mediaType = file?.str("media_type")
            val frames = file?.int("frames") ?: 1
            val kind = when {
                mediaType == "mp4" || mediaType == "webm" -> MediaKind.Video
                mediaType == "gif" || frames > 1 -> MediaKind.Animated
                else -> MediaKind.fromExtension(mediaType)
            }
            val thumbs = variants.filter { it.str("kind")?.startsWith("thumb") == true }
                .sortedBy { maxOf(it.int("width") ?: 0, it.int("height") ?: 0) }
            // The smallest thumbnail at least 300px across stays sharp in a three-column grid.
            val thumb = thumbs.firstOrNull { maxOf(it.int("width") ?: 0, it.int("height") ?: 0) >= 300 } ?: thumbs.lastOrNull()
            val sample = variants.firstOrNull { it.str("kind") == "sample" }
            val poster = variants.firstOrNull { it.str("kind") == "poster" }
            val tags = item.arr("tags")?.objects()?.mapNotNull { tag ->
                Tag(tag.str("name") ?: return@mapNotNull null, TagCategory.fromName(tag.str("category")))
            }.orEmpty()

            return Post(
                id = id,
                previewUrl = thumb?.str("url") ?: poster?.str("url"),
                sampleUrl = if (kind == MediaKind.Image) sample?.str("url") else null,
                fileUrl = file?.str("url"),
                width = file?.int("width") ?: 0,
                height = file?.int("height") ?: 0,
                fileExt = mediaType?.let { if (it == "jpeg") "jpg" else it },
                kind = kind,
                rating = Rating.parse(item.str("rating")),
                tags = tags,
                fileSize = file?.long("size"),
                score = item.int("score"),
                favCount = item.int("fav_count"),
                source = item.str("source").orNullIfBlank(),
                uploader = item.str("uploader")?.replace('_', ' '),
                createdAt = parseDate(item.str("created_at")),
                md5 = file?.str("md5"),
                status = when (item.str("status")) {
                    "pending" -> PostStatus.Pending
                    "flagged" -> PostStatus.Flagged
                    "deleted" -> PostStatus.Deleted
                    else -> PostStatus.Active
                },
                parentId = item.long("parent_id"),
                hasNotes = item.int("note_count")?.let { it > 0 },
                commentCount = item.int("comment_count"),
            )
        }
    }
}
