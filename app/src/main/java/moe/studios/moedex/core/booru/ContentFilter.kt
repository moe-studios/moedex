package moe.studios.moedex.core.booru

import moe.studios.moedex.core.model.Post
import moe.studios.moedex.core.model.Rating

/**
 * Hides posts on this device: by rating, and by a blacklist written like Danbooru's, one rule a
 * line. A rule hides posts that have all its tags and none of its "-" ones; `rating:e` works too.
 */
class ContentFilter(blacklist: String, private val hiddenRatings: Set<Rating>) {

    private class Rule(val include: List<String>, val exclude: List<String>)

    private val rules = blacklist.lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .mapNotNull { line ->
            val words = splitQuery(line.lowercase())
            val include = words.filterNot { it.startsWith("-") }
            // A rule of only exclusions would hide nearly everything, so it's ignored.
            if (include.isEmpty()) null else Rule(include, words.filter { it.startsWith("-") }.map { it.drop(1) })
        }

    val isEmpty: Boolean get() = rules.isEmpty() && hiddenRatings.isEmpty()

    fun hides(post: Post): Boolean =
        post.rating in hiddenRatings ||
            rules.any { rule -> rule.include.all { has(post, it) } && rule.exclude.none { has(post, it) } }

    private fun has(post: Post, word: String): Boolean {
        if (word.startsWith("rating:")) {
            return word.removePrefix("rating:").split(',').any { Rating.parse(it) == post.rating }
        }
        return word in post.tagNames
    }

    companion object {
        val None = ContentFilter("", emptySet())
    }
}
