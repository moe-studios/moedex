package moe.studios.moedex.core.booru

// Literal ] and } are escaped: Android's ICU regex rejects a bare } that desktop Java allows.
private val quote = Regex("""\[quote\](.*?)\[/quote\]\n?""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
private val bracketLink = Regex(""""([^"]+)":\[([^\]]+)\]""")
private val bareLink = Regex(""""([^"]+)":(https?://\S+)""")
private val wikiLabel = Regex("""\[\[([^\]|]+)\|([^\]]+)\]\]""")
private val wiki = Regex("""\[\[([^\]]+)\]\]""")
private val tagSearch = Regex("""\{\{([^\}]+)\}\}""")
private val urlTag = Regex("""\[url=([^\]]+)\](.*?)\[/url\]""", RegexOption.IGNORE_CASE)
private val heading = Regex("""^h[1-6](#[\w-]+)?\.\s*""", RegexOption.MULTILINE)
private val listItem = Regex("""^\*+\s+""", RegexOption.MULTILINE)
private val formatting = Regex("""\[/?(b|i|u|s|tn|quote|spoilers?|code|nodtext|expand[^\]]*|br)\]""", RegexOption.IGNORE_CASE)

/** Danbooru's DText as plain text: quotes become "> " lines, list items "• ", links keep their labels, formatting goes. */
fun dtextToPlain(text: String): String {
    var s = text.replace("\r\n", "\n")
    s = quote.replace(s) { match -> match.groupValues[1].trim().lines().joinToString("\n") { "> $it" } + "\n" }
    s = bracketLink.replace(s) { it.groupValues[1] }
    s = bareLink.replace(s) { it.groupValues[1] }
    s = wikiLabel.replace(s) { it.groupValues[2] }
    s = wiki.replace(s) { it.groupValues[1] }
    s = tagSearch.replace(s) { it.groupValues[1] }
    s = urlTag.replace(s) { it.groupValues[2] }
    s = formatting.replace(s, "")
    s = heading.replace(s, "")
    s = listItem.replace(s, "• ")
    return s.trim()
}
