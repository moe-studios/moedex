package moe.studios.moedex.core.booru

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonObject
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
import moe.studios.moedex.core.net.asLong
import moe.studios.moedex.core.net.asObject
import moe.studios.moedex.core.net.bool
import moe.studios.moedex.core.net.int
import moe.studios.moedex.core.net.long
import moe.studios.moedex.core.net.obj
import moe.studios.moedex.core.net.objects
import moe.studios.moedex.core.net.orNullIfBlank
import moe.studios.moedex.core.net.parseDate
import moe.studios.moedex.core.net.str
import okhttp3.Credentials
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.Request

/** Danbooru 2's API, as on danbooru.donmai.us and its forks. */
class DanbooruClient(override val site: Site, private val http: Http) : BooruClient {

    override val capabilities = Capabilities(
        comments = true,
        writeComments = site.isLoggedIn,
        notes = true,
        pools = true,
        favorite = site.isLoggedIn,
        vote = site.isLoggedIn,
    )

    override val metatagHints = listOf(
        "order:rank", "order:score", "order:favcount", "rating:g", "is:sfw", "-rating:e",
        "age:<1w", "score:>100", "ordfav:", "user:", "pool:", "status:deleted",
    )

    private fun request(path: String, query: HttpUrl.Builder.() -> Unit = {}): Request.Builder {
        val url = site.httpUrl.newBuilder().addPathSegments(path).apply(query).build()
        return Request.Builder().url(url).apply {
            if (site.isLoggedIn) header("Authorization", Credentials.basic(site.username, site.secret))
        }
    }

    override suspend fun posts(query: String, page: String?, limit: Int): PostPage {
        val json = http.json(
            request("posts.json") {
                addQueryParameter("tags", query)
                addQueryParameter("limit", limit.coerceIn(1, 200).toString())
                page?.let { addQueryParameter("page", it) }
            }.get().build(),
        )
        val posts = json.asArray()?.objects()?.mapNotNull(::parsePost)
            ?: throw BooruException("The site didn't answer with posts.")
        val next = when {
            posts.isEmpty() -> null
            // Searches in id order page by "before this id", which stays fast and doesn't repeat posts.
            sortsById(query) -> "b${posts.minOf { it.id }}"
            else -> ((page?.toIntOrNull() ?: 1) + 1).toString()
        }
        return PostPage(posts, next)
    }

    override suspend fun autocomplete(term: String): List<Tag> {
        val json = http.json(
            request("autocomplete.json") {
                addQueryParameter("search[query]", term)
                addQueryParameter("search[type]", "tag_query")
                addQueryParameter("limit", "10")
            }.get().build(),
        )
        return json.asArray()?.objects()?.mapNotNull { item ->
            val value = item.str("value") ?: return@mapNotNull null
            Tag(
                name = value,
                category = TagCategory.fromDanbooruNumber(item.int("category")),
                count = item.int("post_count"),
                antecedent = item.str("antecedent"),
            )
        }.orEmpty()
    }

    override suspend fun comments(postId: Long): List<Comment> {
        val json = http.json(
            request("comments.json") {
                addQueryParameter("group_by", "comment")
                addQueryParameter("search[post_id]", postId.toString())
                addQueryParameter("limit", "200")
                addQueryParameter("only", "id,post_id,body,score,created_at,is_deleted,creator")
            }.get().build(),
        )
        return json.asArray()?.objects()?.mapNotNull { item ->
            if (item.bool("is_deleted") == true) return@mapNotNull null
            Comment(
                id = item.long("id") ?: return@mapNotNull null,
                postId = postId,
                author = item.obj("creator")?.str("name")?.replace('_', ' '),
                body = dtextToPlain(item.str("body").orEmpty()),
                isHtml = false,
                createdAt = parseDate(item.str("created_at")),
                score = item.int("score"),
            )
        }.orEmpty().sortedBy { it.id }
    }

    override suspend fun addComment(postId: Long, body: String) {
        http.text(
            request("comments.json").post(
                FormBody.Builder()
                    .add("comment[post_id]", postId.toString())
                    .add("comment[body]", body)
                    .build(),
            ).build(),
        )
    }

    override suspend fun notes(post: Post): List<Note> {
        val json = http.json(
            request("notes.json") {
                addQueryParameter("search[post_id]", post.id.toString())
                addQueryParameter("search[is_active]", "true")
                addQueryParameter("limit", "1000")
            }.get().build(),
        )
        return json.asArray()?.objects()?.mapNotNull { item ->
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
            request("pools.json") {
                query.trim().takeIf { it.isNotEmpty() }?.let {
                    addQueryParameter("search[name_matches]", "*${it.replace(' ', '_')}*")
                }
                addQueryParameter("search[order]", "updated_at")
                addQueryParameter("limit", "20")
                addQueryParameter("page", number.toString())
            }.get().build(),
        )
        val items = json.asArray()?.objects().orEmpty()
        val firstPosts = items.associate { item ->
            item.long("id") to item.arr("post_ids")?.firstOrNull().asLong()
        }
        val covers = coverUrls(firstPosts.values.filterNotNull())
        val pools = items.mapNotNull { item ->
            val id = item.long("id") ?: return@mapNotNull null
            Pool(
                id = id,
                name = item.str("name") ?: return@mapNotNull null,
                postCount = item.int("post_count"),
                description = item.str("description")?.let(::dtextToPlain).orNullIfBlank(),
                category = item.str("category"),
                updatedAt = parseDate(item.str("updated_at")),
                coverUrl = firstPosts[id]?.let(covers::get),
            )
        }
        return PoolPage(pools, if (items.isEmpty()) null else (number + 1).toString())
    }

    private suspend fun coverUrls(postIds: List<Long>): Map<Long, String> {
        if (postIds.isEmpty()) return emptyMap()
        return runCatching {
            posts("id:${postIds.joinToString(",")}", null, postIds.size).posts
                .mapNotNull { post -> post.previewUrl?.let { post.id to it } }
                .toMap()
        }.getOrDefault(emptyMap())
    }

    override fun poolQuery(pool: Pool): String = "ordpool:${pool.id}"

    override suspend fun reactions(post: Post): Reactions? {
        if (!site.isLoggedIn) return null
        return coroutineScope {
            val favorited = async {
                runCatching { posts("id:${post.id} fav:${site.username}", null, 1).posts.isNotEmpty() }.getOrNull()
            }
            val vote = async {
                runCatching {
                    http.json(
                        request("post_votes.json") {
                            addQueryParameter("search[post_id]", post.id.toString())
                            addQueryParameter("search[user_name]", site.username)
                            addQueryParameter("limit", "1")
                        }.get().build(),
                    ).asArray()?.objects()?.firstOrNull()?.int("score") ?: 0
                }.getOrNull()
            }
            Reactions(favorited = favorited.await(), vote = vote.await())
        }
    }

    override suspend fun setFavorite(post: Post, favorite: Boolean): Reactions {
        if (favorite) {
            http.text(request("favorites.json").post(FormBody.Builder().add("post_id", post.id.toString()).build()).build())
        } else {
            http.text(request("favorites/${post.id}.json").delete().build())
        }
        return Reactions(favorited = favorite)
    }

    override suspend fun vote(post: Post, score: Int): Reactions {
        if (score == 0) {
            http.text(request("posts/${post.id}/votes.json").delete().build())
        } else {
            http.text(
                request("posts/${post.id}/votes.json") { addQueryParameter("score", score.toString()) }
                    .post(FormBody.Builder().build())
                    .build(),
            )
        }
        return Reactions(vote = score)
    }

    override fun favoritesQuery(): String? = if (site.isLoggedIn) "ordfav:${site.username}" else null

    override fun postUrl(post: Post): String = "${site.url}/posts/${post.id}"

    override suspend fun verify(): String {
        if (site.isLoggedIn) {
            val profile = http.json(request("profile.json").get().build()).asObject()
                ?: throw BooruException("The site didn't answer with a profile.")
            val name = profile.str("name") ?: throw BooruException("The API key wasn't accepted.")
            val level = profile.str("level_string")
            return "Signed in as ${name.replace('_', ' ')}" + (level?.let { " ($it)" } ?: "")
        }
        posts("", null, 1)
        return "Connected"
    }

    companion object {
        private val orderPrefixes = listOf("order:", "ordfav:", "ordpool:", "ordfavgroup:", "random:")

        internal fun sortsById(query: String): Boolean =
            splitQuery(query).none { word -> orderPrefixes.any { word.lowercase().removePrefix("-").startsWith(it) } }

        internal fun parsePost(item: JsonObject): Post? {
            val id = item.long("id") ?: return null
            val variants = item.obj("media_asset")?.arr("variants")?.objects().orEmpty()
            fun variant(type: String) = variants.firstOrNull { it.str("type") == type }?.str("url")

            val fileExt = item.str("file_ext")
            val large = item.str("large_file_url")
            var kind = MediaKind.fromExtension(fileExt)
            // Ugoira are zips of frames; Danbooru converts them to a WebM sample.
            if (fileExt == "zip" && large?.let(Post::extensionOf) in setOf("webm", "mp4")) kind = MediaKind.Video

            val tags = buildList {
                fun addAll(field: String, category: TagCategory) {
                    item.str(field)?.split(' ')?.filter { it.isNotEmpty() }?.forEach { add(Tag(it, category)) }
                }
                addAll("tag_string_artist", TagCategory.Artist)
                addAll("tag_string_copyright", TagCategory.Copyright)
                addAll("tag_string_character", TagCategory.Character)
                addAll("tag_string_general", TagCategory.General)
                addAll("tag_string_meta", TagCategory.Meta)
                if (isEmpty()) addAll("tag_string", TagCategory.Unknown)
            }

            return Post(
                id = id,
                previewUrl = variant("360x360") ?: item.str("preview_file_url") ?: variant("180x180"),
                sampleUrl = large,
                fileUrl = item.str("file_url"),
                width = item.int("image_width") ?: 0,
                height = item.int("image_height") ?: 0,
                fileExt = fileExt,
                kind = kind,
                rating = Rating.parse(item.str("rating")),
                tags = tags,
                fileSize = item.long("file_size"),
                score = item.int("score"),
                favCount = item.int("fav_count"),
                source = item.str("source").orNullIfBlank(),
                createdAt = parseDate(item.str("created_at")),
                md5 = item.str("md5"),
                status = when {
                    item.bool("is_deleted") == true -> PostStatus.Deleted
                    item.bool("is_flagged") == true -> PostStatus.Flagged
                    item.bool("is_pending") == true -> PostStatus.Pending
                    else -> PostStatus.Active
                },
                parentId = item.long("parent_id"),
                hasChildren = item.bool("has_active_children") ?: item.bool("has_children") ?: false,
                hasNotes = if (item.containsKey("last_noted_at")) item.str("last_noted_at") != null else null,
            )
        }
    }
}
