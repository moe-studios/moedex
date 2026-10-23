package moe.studios.moedex.core.booru

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.studios.moedex.core.model.Comment
import moe.studios.moedex.core.model.MediaKind
import moe.studios.moedex.core.model.Post
import moe.studios.moedex.core.model.PostPage
import moe.studios.moedex.core.model.PostStatus
import moe.studios.moedex.core.model.Rating
import moe.studios.moedex.core.model.Site
import moe.studios.moedex.core.model.Tag
import moe.studios.moedex.core.model.TagCategory
import moe.studios.moedex.core.net.BooruException
import moe.studios.moedex.core.net.Http
import moe.studios.moedex.core.net.arr
import moe.studios.moedex.core.net.asArray
import moe.studios.moedex.core.net.asObject
import moe.studios.moedex.core.net.children
import moe.studios.moedex.core.net.fields
import moe.studios.moedex.core.net.lenientJson
import moe.studios.moedex.core.net.objects
import moe.studios.moedex.core.net.orNullIfBlank
import moe.studios.moedex.core.net.parseDate
import moe.studios.moedex.core.net.parseXml
import moe.studios.moedex.core.net.resolveLink
import moe.studios.moedex.core.net.str
import moe.studios.moedex.core.net.unescapeHtmlEntities
import okhttp3.HttpUrl
import okhttp3.Request

/**
 * Gelbooru's DAPI: gelbooru.com runs 0.2.5, which wraps results in an object and wants an API
 * key; Safebooru and many others run 0.2.0, which answers with bare arrays and XML.
 */
class GelbooruClient(override val site: Site, private val http: Http) : BooruClient {

    override val capabilities = Capabilities(comments = true)

    override val metatagHints = listOf(
        "sort:score", "sort:updated", "rating:general", "rating:sensitive", "-rating:explicit",
        "score:>=10", "width:>=1920", "user:", "md5:",
    )

    private enum class Suggest { Autocomplete2, AutocompletePhp, Dapi }

    /** Which suggestion endpoint answered last; tried in order until one does. */
    private var suggest: Suggest? = null

    /** Off once the site shows it ignores `names` (0.2.0 does), to save requests. */
    private var tagLookupWorks = true

    private val tagCache = HashMap<String, Tag>()

    private fun dapi(s: String, query: HttpUrl.Builder.() -> Unit): Request {
        val url = site.httpUrl.newBuilder()
            .addPathSegment("index.php")
            .addQueryParameter("page", "dapi")
            .addQueryParameter("s", s)
            .addQueryParameter("q", "index")
            .apply(query)
            .apply {
                if (site.secret.isNotBlank()) {
                    addQueryParameter("api_key", site.secret)
                    addQueryParameter("user_id", site.userId)
                }
            }
            .build()
        return Request.Builder().url(url).get().build()
    }

    override suspend fun posts(query: String, page: String?, limit: Int): PostPage {
        val pid = page?.toIntOrNull() ?: 0
        val body = try {
            http.text(
                dapi("post") {
                    addQueryParameter("json", "1")
                    addQueryParameter("tags", query)
                    addQueryParameter("limit", limit.coerceIn(1, 100).toString())
                    addQueryParameter("pid", pid.toString())
                },
            )
        } catch (e: BooruException) {
            if (e.status == 401 && !site.isLoggedIn) {
                throw BooruException("This site needs your API key and user ID. Add them in the site's settings.", 401, e)
            }
            throw e
        }
        val posts = parsePosts(body, site.httpUrl)
        return PostPage(posts, if (posts.isEmpty()) null else (pid + 1).toString())
    }

    override suspend fun autocomplete(term: String): List<Tag> {
        val order = suggest?.let { listOf(it) } ?: Suggest.entries
        for (mode in order) {
            val result = runCatching { suggestWith(mode, term) }.getOrNull() ?: continue
            suggest = mode
            return result
        }
        return emptyList()
    }

    private suspend fun suggestWith(mode: Suggest, term: String): List<Tag> = when (mode) {
        Suggest.Autocomplete2 -> {
            val url = site.httpUrl.newBuilder().addPathSegment("index.php")
                .addQueryParameter("page", "autocomplete2")
                .addQueryParameter("term", term)
                .addQueryParameter("type", "tag_query")
                .addQueryParameter("limit", "10")
                .build()
            val items = http.json(Request.Builder().url(url).get().build()).asArray()
                ?: throw BooruException("Not a list.")
            items.objects().mapNotNull { item ->
                Tag(
                    name = item.str("value") ?: return@mapNotNull null,
                    category = TagCategory.fromName(item.str("category")),
                    count = item.str("post_count")?.toIntOrNull(),
                )
            }
        }
        Suggest.AutocompletePhp -> {
            val url = site.httpUrl.newBuilder().addPathSegment("autocomplete.php").addQueryParameter("q", term).build()
            val items = http.json(Request.Builder().url(url).get().build()).asArray()
                ?: throw BooruException("Not a list.")
            items.objects().mapNotNull { item ->
                val name = item.str("value") ?: return@mapNotNull null
                val count = item.str("label")?.let { countInLabel.find(it)?.groupValues?.get(1)?.toIntOrNull() }
                Tag(name.unescapeHtmlEntities(), TagCategory.Unknown, count)
            }
        }
        Suggest.Dapi -> {
            val body = http.text(
                dapi("tag") {
                    addQueryParameter("json", "1")
                    addQueryParameter("name_pattern", "$term%")
                    addQueryParameter("orderby", "count")
                    addQueryParameter("limit", "10")
                },
            )
            parseTags(body).sortedByDescending { it.count ?: 0 }
        }
    }

    override suspend fun tagDetails(names: Collection<String>): Map<String, Tag> {
        val wanted = names.map { it.lowercase() }.toSet()
        val missing = wanted - tagCache.keys
        if (missing.isNotEmpty() && tagLookupWorks) {
            for (chunk in missing.chunked(100)) {
                val found = runCatching {
                    parseTags(
                        http.text(
                            dapi("tag") {
                                addQueryParameter("json", "1")
                                addQueryParameter("names", chunk.joinToString(" "))
                                addQueryParameter("limit", chunk.size.toString())
                            },
                        ),
                    )
                }.getOrNull() ?: break
                val matching = found.filter { it.name.lowercase() in chunk }
                if (matching.isEmpty() && found.isNotEmpty()) {
                    tagLookupWorks = false
                    break
                }
                matching.forEach { tagCache[it.name.lowercase()] = it }
            }
        }
        return wanted.mapNotNull { name -> tagCache[name]?.let { name to it } }.toMap()
    }

    override suspend fun comments(postId: Long): List<Comment> {
        val body = http.text(dapi("comment") { addQueryParameter("post_id", postId.toString()) })
        val rows: List<Map<String, String>> = when {
            body.isBlank() -> emptyList()
            body.trimStart().startsWith("<") -> parseXml(body).children().map { it.fields() }
            else -> lenientJson.parseToJsonElement(body).let { json ->
                (json.asArray() ?: json.asObject()?.arr("comment")).orEmptyObjects().map(::flatten)
            }
        }
        return rows.mapNotNull { row ->
            Comment(
                id = row["id"]?.toLongOrNull() ?: return@mapNotNull null,
                postId = postId,
                author = row["creator"]?.replace('_', ' '),
                body = row["body"].orEmpty().unescapeHtmlEntities(),
                isHtml = false,
                createdAt = parseDate(row["created_at"]),
            )
        }.sortedBy { it.id }
    }

    override fun postUrl(post: Post): String = "${site.url}/index.php?page=post&s=view&id=${post.id}"

    override suspend fun verify(): String {
        posts("", null, 1)
        return if (site.isLoggedIn) "Connected with your API key" else "Connected"
    }

    override suspend fun prepareLogin(username: String, secretInput: String, userId: String): Site {
        // The site shows credentials as "&api_key=…&user_id=…"; accept that line pasted whole.
        val pasted = secretInput.trim()
        if ("api_key=" in pasted) {
            val parameters = pasted.trimStart('&', '?').split('&').mapNotNull {
                val (key, value) = it.split('=', limit = 2).takeIf { pair -> pair.size == 2 } ?: return@mapNotNull null
                key to value
            }.toMap()
            return site.copy(
                username = "",
                secret = parameters["api_key"].orEmpty(),
                userId = parameters["user_id"] ?: userId.trim(),
            )
        }
        return site.copy(username = "", secret = pasted, userId = userId.trim())
    }

    companion object {
        private val countInLabel = Regex("""\((\d+)\)\s*$""")

        private fun kotlinx.serialization.json.JsonArray?.orEmptyObjects(): List<JsonObject> = this?.objects().orEmpty()

        private fun flatten(item: JsonObject): Map<String, String> =
            item.mapNotNull { (key, value) -> (value as? JsonPrimitive)?.let { key to it.content } }.toMap()

        internal fun parsePosts(body: String, base: HttpUrl): List<Post> {
            val text = body.trim()
            if (text.isEmpty()) return emptyList()
            val rows: List<Map<String, String>> = if (text.startsWith("<")) {
                parseXml(text).children("post").map { it.fields() }
            } else {
                val json = lenientJson.parseToJsonElement(text)
                (json.asArray() ?: json.asObject()?.arr("post")).orEmptyObjects().map(::flatten)
            }
            return rows.mapNotNull { parsePost(it, base) }
        }

        internal fun parsePost(row: Map<String, String>, base: HttpUrl): Post? {
            val id = row["id"]?.toLongOrNull() ?: return null
            val image = row["image"].orNullIfBlank()
            val directory = row["directory"].orNullIfBlank()
            val fileUrl = base.resolveLink(row["file_url"])
                ?: if (image != null && directory != null) base.resolveLink("images/$directory/$image") else null
            val hasSample = row["sample"]?.let { it == "1" || it.equals("true", ignoreCase = true) }
            val sampleUrl = base.resolveLink(row["sample_url"]).takeIf { hasSample != false && it != fileUrl }
            val previewUrl = base.resolveLink(row["preview_url"])
                ?: if (image != null && directory != null) {
                    base.resolveLink("thumbnails/$directory/thumbnail_${image.substringBeforeLast('.')}.jpg")
                } else {
                    null
                }
            val ext = image?.substringAfterLast('.', "")?.lowercase().orNullIfBlank() ?: fileUrl?.let(Post::extensionOf)

            return Post(
                id = id,
                previewUrl = previewUrl,
                sampleUrl = sampleUrl,
                fileUrl = fileUrl,
                width = row["width"]?.toIntOrNull() ?: 0,
                height = row["height"]?.toIntOrNull() ?: 0,
                fileExt = ext,
                kind = MediaKind.fromExtension(ext),
                rating = Rating.parse(row["rating"]),
                tags = row["tags"].orEmpty().unescapeHtmlEntities().split(' ')
                    .filter { it.isNotEmpty() }
                    .map { Tag(it) },
                score = row["score"]?.toIntOrNull(),
                source = row["source"].orNullIfBlank(),
                uploader = row["owner"].orNullIfBlank()?.replace('_', ' '),
                createdAt = parseDate(row["created_at"]) ?: parseDate(row["change"]),
                md5 = row["md5"] ?: row["hash"],
                status = when (row["status"]?.lowercase()) {
                    "pending" -> PostStatus.Pending
                    "flagged" -> PostStatus.Flagged
                    "deleted" -> PostStatus.Deleted
                    else -> PostStatus.Active
                },
                parentId = row["parent_id"]?.toLongOrNull()?.takeIf { it > 0 },
                hasChildren = row["has_children"].equals("true", ignoreCase = true),
                hasNotes = row["has_notes"]?.equals("true", ignoreCase = true),
                commentCount = row["comment_count"]?.toIntOrNull(),
            )
        }

        internal fun parseTags(body: String): List<Tag> {
            val text = body.trim()
            if (text.isEmpty()) return emptyList()
            val rows: List<Map<String, String>> = if (text.startsWith("<")) {
                parseXml(text).children("tag").map { it.fields() }
            } else {
                val json = lenientJson.parseToJsonElement(text)
                (json.asArray() ?: json.asObject()?.arr("tag")).orEmptyObjects().map(::flatten)
            }
            return rows.mapNotNull { row ->
                Tag(
                    name = row["name"]?.unescapeHtmlEntities() ?: return@mapNotNull null,
                    category = TagCategory.fromDanbooruNumber(row["type"]?.toIntOrNull()).let {
                        // Gelbooru's 6 is "deprecated", which reads best among general tags.
                        if (row["type"] == "6") TagCategory.General else it
                    },
                    count = row["count"]?.toIntOrNull(),
                )
            }
        }
    }
}
