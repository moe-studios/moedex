package moe.studios.moedex.core.model

import androidx.compose.runtime.Immutable
import java.time.Instant

/** How explicit a post is, normalised across engines to Danbooru's four levels. */
enum class Rating(val label: String) {
    General("General"),
    Sensitive("Sensitive"),
    Questionable("Questionable"),
    Explicit("Explicit"),
    Unknown("Unrated");

    companion object {
        /** Reads the rating spellings the supported engines use. */
        fun parse(value: String?): Rating = when (value?.trim()?.lowercase()) {
            "g", "general", "safe", "s_safe" -> General
            "s", "sensitive" -> Sensitive
            "q", "questionable", "sketchy" -> Questionable
            "e", "explicit", "unsafe" -> Explicit
            else -> Unknown
        }

        /** Moebooru and Shimmie predate Danbooru's four levels: their "s" is safe, not sensitive. */
        fun parseThreeLevel(value: String?): Rating =
            if (value?.trim()?.lowercase() == "s") General else parse(value)
    }
}

/** Tag categories in the order Danbooru-style sites list them. */
enum class TagCategory(val label: String) {
    Artist("Artists"),
    Copyright("Copyrights"),
    Character("Characters"),
    General("General"),
    Meta("Meta"),
    Other("Other"),
    Unknown("Tags");

    companion object {
        /** Danbooru, Gelbooru and Moebooru number their categories the same way, mostly. */
        fun fromDanbooruNumber(number: Int?): TagCategory = when (number) {
            0 -> General
            1 -> Artist
            3 -> Copyright
            4 -> Character
            5 -> Meta
            null -> Unknown
            else -> Other
        }

        fun fromName(name: String?): TagCategory = when (name?.trim()?.lowercase()) {
            null, "" -> Unknown
            "general", "tag", "default", "tags" -> General
            "artist", "artists", "circle", "studio" -> Artist
            "copyright", "copyrights", "series", "franchise" -> Copyright
            "character", "characters" -> Character
            "meta", "metadata", "style", "faults", "medium" -> Meta
            else -> Other
        }
    }
}

@Immutable
data class Tag(
    val name: String,
    val category: TagCategory = TagCategory.Unknown,
    val count: Int? = null,
    /** For a suggestion reached through an alias: what was typed. */
    val antecedent: String? = null,
) {
    val displayName: String get() = name.replace('_', ' ')
}

enum class PostStatus { Active, Pending, Flagged, Deleted }

enum class MediaKind {
    Image, Animated, Video, Unsupported;

    companion object {
        private val video = setOf("mp4", "webm", "m4v", "mkv", "mov")
        private val animated = setOf("gif", "apng")
        private val image = setOf("jpg", "jpeg", "png", "webp", "avif", "jxl", "bmp", "heic", "heif")

        fun fromExtension(ext: String?): MediaKind = when (ext?.lowercase()) {
            in video -> Video
            in animated -> Animated
            in image, null, "" -> Image
            else -> Unsupported
        }
    }
}

@Immutable
data class Post(
    val id: Long,
    val previewUrl: String?,
    val sampleUrl: String?,
    val fileUrl: String?,
    val width: Int,
    val height: Int,
    val fileExt: String?,
    val kind: MediaKind,
    val rating: Rating,
    val tags: List<Tag>,
    val fileSize: Long? = null,
    val score: Int? = null,
    val favCount: Int? = null,
    val source: String? = null,
    val uploader: String? = null,
    val createdAt: Instant? = null,
    val md5: String? = null,
    val status: PostStatus = PostStatus.Active,
    val parentId: Long? = null,
    val hasChildren: Boolean = false,
    /** `null` when the engine doesn't say. */
    val hasNotes: Boolean? = null,
    val commentCount: Int? = null,
    val favorited: Boolean? = null,
    val ownVote: Int? = null,
) {
    val aspectRatio: Float
        get() = if (width > 0 && height > 0) width.toFloat() / height else 1f

    val tagNames: Set<String> by lazy(LazyThreadSafetyMode.PUBLICATION) { tags.mapTo(HashSet()) { it.name.lowercase() } }

    /** What the viewer should load: a video file for videos, the sample or original otherwise. */
    fun displayUrl(preferOriginal: Boolean): String? = when (kind) {
        MediaKind.Video -> listOf(fileUrl, sampleUrl).firstOrNull { it != null && extensionOf(it) in videoExtensions }
        // Samples of animations are still images, so animations always use the file.
        MediaKind.Animated -> fileUrl ?: sampleUrl
        MediaKind.Image -> if (preferOriginal) fileUrl ?: sampleUrl else sampleUrl ?: fileUrl
        MediaKind.Unsupported -> sampleUrl?.takeIf { extensionOf(it) in imageExtensions } ?: previewUrl
    }

    companion object {
        private val videoExtensions = setOf("mp4", "webm", "m4v", "mkv", "mov")
        private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "avif", "gif")

        /** The extension of a URL's path, ignoring its query. */
        fun extensionOf(url: String): String? {
            val path = url.substringBefore('?').substringBefore('#').substringAfterLast('/')
            return path.substringAfterLast('.', "").lowercase().takeIf { it.isNotEmpty() && it.length <= 5 }
        }
    }
}

data class PostPage(val posts: List<Post>, val next: String?)

@Immutable
data class Comment(
    val id: Long,
    val postId: Long,
    val author: String?,
    val body: String,
    /** True when [body] is HTML the site rendered. */
    val isHtml: Boolean,
    val createdAt: Instant?,
    val score: Int? = null,
)

/** A translation box, in the original image's pixels. */
@Immutable
data class Note(
    val id: Long,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val body: String,
    val isHtml: Boolean,
)

@Immutable
data class Pool(
    val id: Long,
    val name: String,
    val postCount: Int?,
    val description: String? = null,
    val category: String? = null,
    val updatedAt: Instant? = null,
    val coverUrl: String? = null,
) {
    val displayName: String get() = name.replace('_', ' ')
}

data class PoolPage(val pools: List<Pool>, val next: String?)

/** The signed-in viewer's part in a post, as far as the site tells. */
data class Reactions(
    val favorited: Boolean? = null,
    val favCount: Int? = null,
    val score: Int? = null,
    val vote: Int? = null,
)
