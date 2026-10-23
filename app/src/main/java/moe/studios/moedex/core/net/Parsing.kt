package moe.studios.moedex.core.net

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

// JSON: engines disagree on whether numbers are strings, so every reader accepts both.

fun JsonElement?.asObject(): JsonObject? = this as? JsonObject

fun JsonElement?.asArray(): JsonArray? = this as? JsonArray

fun JsonElement?.asLong(): Long? {
    val value = this as? JsonPrimitive ?: return null
    if (value is JsonNull) return null
    return value.content.toLongOrNull()
}

fun JsonObject.str(key: String): String? {
    val value = this[key] as? JsonPrimitive ?: return null
    if (value is JsonNull) return null
    return value.content
}

fun JsonObject.long(key: String): Long? {
    val text = str(key) ?: return null
    return text.toLongOrNull() ?: text.toDoubleOrNull()?.toLong()
}

fun JsonObject.int(key: String): Int? = long(key)?.toInt()

fun JsonObject.bool(key: String): Boolean? = when (str(key)?.lowercase()) {
    "true", "1", "yes" -> true
    "false", "0", "no" -> false
    else -> null
}

fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray

fun JsonArray.objects(): List<JsonObject> = mapNotNull { it as? JsonObject }

/** A non-blank string, or null. */
fun String?.orNullIfBlank(): String? = this?.takeIf { it.isNotBlank() }

// XML, for the older APIs that speak nothing else. DOM parsing works on both Android and the JVM.

fun parseXml(text: String): Element {
    val factory = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = false
        isExpandEntityReferences = false
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
    }
    try {
        return factory.newDocumentBuilder().parse(InputSource(StringReader(text.trim()))).documentElement
    } catch (e: Exception) {
        throw BooruException("The site's answer wasn't valid XML. Is the engine right?", cause = e)
    }
}

fun Element.children(name: String? = null): List<Element> {
    val list = ArrayList<Element>()
    val nodes = childNodes
    for (i in 0 until nodes.length) {
        val node = nodes.item(i)
        if (node.nodeType == Node.ELEMENT_NODE && (name == null || node.nodeName == name)) list += node as Element
    }
    return list
}

/** An element's fields, whether a site writes them as attributes or as child elements. */
fun Element.fields(): Map<String, String> {
    val map = HashMap<String, String>()
    val attributes = attributes
    for (i in 0 until attributes.length) {
        val attribute = attributes.item(i)
        map[attribute.nodeName] = attribute.nodeValue
    }
    for (child in children()) {
        map.putIfAbsent(child.nodeName, child.textContent)
    }
    return map
}

private val htmlEntity = Regex("&(#x?[0-9a-fA-F]+|amp|lt|gt|quot|apos);")

/** Gelbooru escapes tags as HTML; this undoes the entities it uses. */
fun String.unescapeHtmlEntities(): String = htmlEntity.replace(this) { match ->
    when (val entity = match.groupValues[1]) {
        "amp" -> "&"
        "lt" -> "<"
        "gt" -> ">"
        "quot" -> "\""
        "apos" -> "'"
        else -> {
            val code = if (entity.startsWith("#x")) entity.drop(2).toIntOrNull(16) else entity.drop(1).toIntOrNull()
            code?.let { String(Character.toChars(it)) } ?: match.value
        }
    }
}

// Dates.

private val gelbooruDate = DateTimeFormatter.ofPattern("EEE MMM dd HH:mm:ss Z yyyy", Locale.US)
private val plainDateTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm[:ss]", Locale.US)

/** Reads the date formats the engines use: RFC 3339, Unix seconds, Gelbooru's and Shimmie's. */
fun parseDate(value: String?): Instant? {
    val text = value?.trim().orNullIfBlank() ?: return null
    text.toLongOrNull()?.let { seconds -> return if (seconds > 0) Instant.ofEpochSecond(seconds) else null }
    return try {
        OffsetDateTime.parse(text).toInstant()
    } catch (_: DateTimeParseException) {
        try {
            OffsetDateTime.parse(text, gelbooruDate).toInstant()
        } catch (_: DateTimeParseException) {
            try {
                LocalDateTime.parse(text, plainDateTime).toInstant(ZoneOffset.UTC)
            } catch (_: DateTimeParseException) {
                runCatching { Instant.parse(text) }.getOrNull()
            }
        }
    }
}

// URLs.

/** Resolves a possibly relative link against a site's root. */
fun HttpUrl.resolveLink(link: String?): String? {
    val text = link?.trim().orNullIfBlank() ?: return null
    if (text.startsWith("//")) return "$scheme:$text"
    text.toHttpUrlOrNull()?.let { return it.toString() }
    val base = if (encodedPath.endsWith("/")) this else newBuilder().encodedPath("$encodedPath/").build()
    return base.resolve(text)?.toString()
}
