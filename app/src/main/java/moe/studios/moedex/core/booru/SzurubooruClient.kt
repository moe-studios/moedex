package moe.studios.moedex.core.booru

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.put
import moe.studios.moedex.core.model.Comment
import moe.studios.moedex.core.model.MediaKind
import moe.studios.moedex.core.model.Note
import moe.studios.moedex.core.model.Pool
import moe.studios.moedex.core.model.PoolPage
import moe.studios.moedex.core.model.Post
import moe.studios.moedex.core.model.PostPage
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
import moe.studios.moedex.core.net.resolveLink
import moe.studios.moedex.core.net.str
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Base64

/** Szurubooru's REST API, served under /api next to its web client. */
class SzurubooruClient(override val site: Site, private val http: Http) : BooruClient {

    override val capabilities = Capabilities(
        comments = true,
        writeComments = site.isLoggedIn,
        notes = true,
        pools = true,
        favorite = site.isLoggedIn,
        vote = site.isLoggedIn,
    )

    override val metatagHints = listOf(
        "sort:score", "sort:fav-count", "sort:random", "safety:safe", "-safety:unsafe", "type:video",
        "fav:", "uploader:", "pool:", "tag-count:<5",
    )

    private val postFields = listOf(
        "id", "thumbnailUrl", "contentUrl", "type", "mimeType", "safety", "canvasWidth", "canvasHeight", "tags",
        "score", "ownScore", "ownFavorite", "favoriteCount", "commentCount", "noteCount", "user", "creationTime",
        "source", "checksumMD5", "relationCount",
    ).joinToString(",")

    private fun api(path: String, query: HttpUrl.Builder.() -> Unit = {}, token: String? = site.secret): Request.Builder {
        val url = site.httpUrl.newBuilder().addPathSegment("api").addPathSegments(path).apply(query).build()
        return Request.Builder().url(url).header("Accept", "application/json").apply {
            if (site.username.isNotBlank() && !token.isNullOrBlank()) header("Authorization", tokenHeader(site.username, token))
        }
    }

    private fun jsonBody(json: JsonObject): RequestBody = json.toString().toRequestBody("application/json".toMediaType())

    override suspend fun posts(query: String, page: String?, limit: Int): PostPage {
        val offset = page?.toIntOrNull() ?: 0
        val json = http.json(
            api("posts/", {
                addQueryParameter("offset", offset.toString())
                addQueryParameter("limit", limit.coerceIn(1, 100).toString())
                addQueryParameter("query", query)
                addQueryParameter("fields", postFields)
            }).get().build(),
        ).asObject() ?: throw BooruException("The site didn't answer with posts.")
        val results = json.arr("results")?.objects().orEmpty()
        val posts = results.mapNotNull { parsePost(it, site.httpUrl) }
        val total = json.long("total") ?: 0
        val nextOffset = offset + results.size
        return PostPage(posts, if (results.isNotEmpty() && nextOffset < total) nextOffset.toString() else null)
    }

    override suspend fun autocomplete(term: String): List<Tag> {
        val json = http.json(
            api("tags/", {
                addQueryParameter("query", "${escape(term)}* sort:usages")
                addQueryParameter("limit", "10")
                addQueryParameter("fields", "names,category,usages")
            }).get().build(),
        ).asObject()
        return json?.arr("results")?.objects()?.mapNotNull(::parseTag).orEmpty()
    }

    override suspend fun comments(postId: Long): List<Comment> {
        val json = http.json(
            api("comments/", {
                addQueryParameter("query", "post:$postId")
                addQueryParameter("limit", "100")
                addQueryParameter("fields", "id,postId,user,text,creationTime,score")
            }).get().build(),
        ).asObject()
        return json?.arr("results")?.objects()?.mapNotNull { item ->
            Comment(
                id = item.long("id") ?: return@mapNotNull null,
                postId = postId,
                author = item.obj("user")?.str("name"),
                body = item.str("text").orEmpty(),
                isHtml = false,
                createdAt = parseDate(item.str("creationTime")),
                score = item.int("score"),
            )
        }.orEmpty().sortedBy { it.createdAt }
    }

    override suspend fun addComment(postId: Long, body: String) {
        http.text(
            api("comments/").post(
                jsonBody(
                    buildJsonObject {
                        put("text", body)
                        put("postId", postId)
                    },
                ),
            ).build(),
        )
    }

    override suspend fun notes(post: Post): List<Note> {
        val json = http.json(
            api("post/${post.id}", { addQueryParameter("fields", "notes,canvasWidth,canvasHeight") }).get().build(),
        ).asObject() ?: return emptyList()
        val width = json.int("canvasWidth")?.toFloat() ?: post.width.toFloat()
        val height = json.int("canvasHeight")?.toFloat() ?: post.height.toFloat()
        return json.arr("notes")?.objects()?.mapIndexedNotNull { index, note ->
            // Notes are polygons in 0–1 coordinates; a box around one is close enough to show it.
            val points = note.arr("polygon")?.mapNotNull { point ->
                val pair = point as? JsonArray ?: return@mapNotNull null
                val x = (pair.getOrNull(0) as? JsonPrimitive)?.floatOrNull ?: return@mapNotNull null
                val y = (pair.getOrNull(1) as? JsonPrimitive)?.floatOrNull ?: return@mapNotNull null
                x to y
            }.orEmpty()
            if (points.isEmpty()) return@mapIndexedNotNull null
            val left = points.minOf { it.first }
            val top = points.minOf { it.second }
            Note(
                id = index.toLong(),
                x = left * width,
                y = top * height,
                width = (points.maxOf { it.first } - left) * width,
                height = (points.maxOf { it.second } - top) * height,
                body = note.str("text").orEmpty(),
                isHtml = false,
            )
        }.orEmpty()
    }

    override suspend fun pools(query: String, page: String?): PoolPage {
        val offset = page?.toIntOrNull() ?: 0
        val json = http.json(
            api("pools/", {
                addQueryParameter("offset", offset.toString())
                addQueryParameter("limit", "20")
                addQueryParameter("query", query.trim().takeIf { it.isNotEmpty() }?.let { "*${escape(it)}*" }.orEmpty())
                addQueryParameter("fields", "id,names,postCount,description,category,lastEditTime,posts")
            }).get().build(),
        ).asObject() ?: throw BooruException("The site didn't answer with pools.")
        val results = json.arr("results")?.objects().orEmpty()
        val pools = results.mapNotNull { item ->
            Pool(
                id = item.long("id") ?: return@mapNotNull null,
                name = item.arr("names")?.firstOrNull()?.let { (it as? JsonPrimitive)?.content } ?: return@mapNotNull null,
                postCount = item.int("postCount"),
                description = item.str("description").orNullIfBlank(),
                category = item.str("category"),
                updatedAt = parseDate(item.str("lastEditTime")),
                coverUrl = item.arr("posts")?.objects()?.firstOrNull()?.str("thumbnailUrl")?.let(site.httpUrl::resolveLink),
            )
        }
        val nextOffset = offset + results.size
        return PoolPage(pools, if (results.isNotEmpty() && nextOffset < (json.long("total") ?: 0)) nextOffset.toString() else null)
    }

    override suspend fun setFavorite(post: Post, favorite: Boolean): Reactions {
        val builder = api("post/${post.id}/favorite", { addQueryParameter("fields", postFields) })
        val request = (if (favorite) builder.post(jsonBody(JsonObject(emptyMap()))) else builder.delete()).build()
        return reactionsOf(http.json(request).asObject())
    }

    override suspend fun vote(post: Post, score: Int): Reactions {
        val request = api("post/${post.id}/score", { addQueryParameter("fields", postFields) })
            .put(jsonBody(buildJsonObject { put("score", score) }))
            .build()
        return reactionsOf(http.json(request).asObject())
    }

    private fun reactionsOf(post: JsonObject?) = Reactions(
        favorited = post?.bool("ownFavorite"),
        favCount = post?.int("favoriteCount"),
        score = post?.int("score"),
        vote = post?.int("ownScore"),
    )

    override fun favoritesQuery(): String? = if (site.isLoggedIn) "fav:${escape(site.username)}" else null

    override fun postUrl(post: Post): String = "${site.url}/post/${post.id}"

    override suspend fun verify(): String {
        if (site.isLoggedIn) {
            val user = http.json(api("user/${site.username}", { addQueryParameter("bump-login", "true") }).get().build()).asObject()
            val name = user?.str("name") ?: throw BooruException("The site didn't answer with your account.")
            return "Signed in as $name" + (user.str("rank")?.let { " ($it)" } ?: "")
        }
        val info = http.json(api("info").get().build()).asObject()
            ?: throw BooruException("This doesn't look like a Szurubooru site.")
        val name = info.obj("config")?.str("name")
        val count = info.long("postCount")
        return listOfNotNull(name?.let { "Connected to $it" } ?: "Connected", count?.let { "$it posts" }).joinToString(" · ")
    }

    override suspend fun prepareLogin(username: String, secretInput: String, userId: String): Site {
        val name = username.trim()
        val secret = secretInput.trim()
        if (name.isEmpty()) throw BooruException("Szurubooru needs your username too.")
        // A working token is kept as it is; otherwise it's a password, traded for a token.
        val asToken = site.copy(username = name, secret = secret)
        val tokenWorks = runCatching {
            http.text(SzurubooruClient(asToken, http).api("user/$name").get().build())
        }.isSuccess
        if (tokenWorks) return asToken

        val request = api("user-token/$name", token = null)
            .header("Authorization", Credentials.basic(name, secret))
            .post(
                jsonBody(
                    buildJsonObject {
                        put("enabled", true)
                        put("note", "Moedex")
                    },
                ),
            )
            .build()
        val token = http.json(request).asObject()?.str("token")
            ?: throw BooruException("The site didn't hand out a token.")
        return site.copy(username = name, secret = token, userId = "")
    }

    companion object {
        fun tokenHeader(username: String, token: String): String =
            "Token " + Base64.getEncoder().encodeToString("$username:$token".toByteArray())

        /** Szurubooru reads ":" as a named token and "\" as an escape; anything else is fine as it is. */
        internal fun escape(text: String): String = text.replace("\\", "\\\\").replace(":", "\\:")

        internal fun parseTag(item: JsonObject): Tag? {
            val name = item.arr("names")?.firstOrNull()?.let { (it as? JsonPrimitive)?.content } ?: return null
            return Tag(name, TagCategory.fromName(item.str("category")), item.int("usages"))
        }

        internal fun parsePost(item: JsonObject, base: HttpUrl): Post? {
            val id = item.long("id") ?: return null
            val contentUrl = base.resolveLink(item.str("contentUrl"))
            val ext = contentUrl?.let(Post::extensionOf) ?: item.str("mimeType")?.substringAfter('/')
            val kind = when (item.str("type")) {
                "video" -> MediaKind.Video
                "animation" -> MediaKind.Animated
                "flash", "youtube" -> MediaKind.Unsupported
                else -> MediaKind.fromExtension(ext)
            }
            return Post(
                id = id,
                previewUrl = base.resolveLink(item.str("thumbnailUrl")),
                sampleUrl = null,
                fileUrl = contentUrl,
                width = item.int("canvasWidth") ?: 0,
                height = item.int("canvasHeight") ?: 0,
                fileExt = ext,
                kind = kind,
                rating = Rating.parse(item.str("safety")),
                tags = item.arr("tags")?.objects()?.mapNotNull(::parseTag).orEmpty(),
                score = item.int("score"),
                favCount = item.int("favoriteCount"),
                source = item.str("source").orNullIfBlank(),
                uploader = item.obj("user")?.str("name"),
                createdAt = parseDate(item.str("creationTime")),
                md5 = item.str("checksumMD5"),
                hasNotes = item.int("noteCount")?.let { it > 0 },
                commentCount = item.int("commentCount"),
                favorited = item.bool("ownFavorite"),
                ownVote = item.int("ownScore"),
            )
        }
    }
}
