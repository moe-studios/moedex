package moe.studios.moedex.core.booru

import moe.studios.moedex.core.model.Comment
import moe.studios.moedex.core.model.Engine
import moe.studios.moedex.core.model.Note
import moe.studios.moedex.core.model.Pool
import moe.studios.moedex.core.model.PoolPage
import moe.studios.moedex.core.model.Post
import moe.studios.moedex.core.model.PostPage
import moe.studios.moedex.core.model.Reactions
import moe.studios.moedex.core.model.Site
import moe.studios.moedex.core.model.Tag
import moe.studios.moedex.core.net.Http
import moe.studios.moedex.core.net.UnsupportedFeatureException

/** What a site's API lets a client do. Features that need an account are only on when signed in. */
data class Capabilities(
    val autocomplete: Boolean = true,
    val comments: Boolean = false,
    val writeComments: Boolean = false,
    val notes: Boolean = false,
    val pools: Boolean = false,
    val favorite: Boolean = false,
    val vote: Boolean = false,
)

/** One booru site, spoken to in its engine's API. */
interface BooruClient {
    val site: Site
    val capabilities: Capabilities

    /** Search hints shown under an empty search box. */
    val metatagHints: List<String>

    /** One page of a search. [page] is null for the first page, then the previous page's [PostPage.next]. */
    suspend fun posts(query: String, page: String?, limit: Int): PostPage

    /** Tags starting with [term], most used first. */
    suspend fun autocomplete(term: String): List<Tag> = emptyList()

    /** Categories and counts for tags a post lists without them. Missing names are left out. */
    suspend fun tagDetails(names: Collection<String>): Map<String, Tag> = emptyMap()

    /** A post's comments, oldest first. */
    suspend fun comments(postId: Long): List<Comment> = throw UnsupportedFeatureException("comments")

    suspend fun addComment(postId: Long, body: String): Unit = throw UnsupportedFeatureException("commenting")

    suspend fun notes(post: Post): List<Note> = throw UnsupportedFeatureException("notes")

    suspend fun pools(query: String, page: String?): PoolPage = throw UnsupportedFeatureException("pools")

    /** A search listing a pool's posts, in the pool's order where the engine can. */
    fun poolQuery(pool: Pool): String = "pool:${pool.id}"

    /** Whether the signed-in viewer favorited or voted on [post], for engines that don't say in search results. */
    suspend fun reactions(post: Post): Reactions? = null

    suspend fun setFavorite(post: Post, favorite: Boolean): Reactions = throw UnsupportedFeatureException("favorites")

    /** [score] is 1, -1, or 0 to take a vote back. */
    suspend fun vote(post: Post, score: Int): Reactions = throw UnsupportedFeatureException("voting")

    /** A search for the signed-in account's favorites, or null when there's no such search. */
    fun favoritesQuery(): String? = null

    /** The post's page on the site, for sharing and opening in a browser. */
    fun postUrl(post: Post): String

    /**
     * Checks the address and login with a cheap request, returning something to show, such as
     * "Signed in as alice". Throws when the site can't be used as configured.
     */
    suspend fun verify(): String

    /**
     * Turns what someone typed into the secret field into what [Site.secret] keeps: a password
     * hash for Moebooru, a token for Szurubooru, the key for everything else.
     */
    suspend fun prepareLogin(username: String, secretInput: String, userId: String): Site =
        site.copy(username = username.trim(), secret = secretInput.trim(), userId = userId.trim())

    companion object {
        fun create(site: Site, http: Http): BooruClient = when (site.engine) {
            Engine.Danbooru -> DanbooruClient(site, http)
            Engine.Gelbooru -> GelbooruClient(site, http)
            Engine.Moebooru -> MoebooruClient(site, http)
            Engine.Shimmie2 -> ShimmieClient(site, http)
            Engine.Szurubooru -> SzurubooruClient(site, http)
            Engine.Moekura -> MoekuraClient(site, http)
        }
    }
}

/** Splits a search into its words, keeping parenthesised groups' words separate. */
fun splitQuery(query: String): List<String> = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
