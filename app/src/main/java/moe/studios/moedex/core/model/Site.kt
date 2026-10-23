package moe.studios.moedex.core.model

import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** The kinds of booru software Moedex can talk to. */
@Serializable
enum class Engine(
    val label: String,
    /** What the site calls the account name field, or null when there is none to fill in. */
    val usernameLabel: String?,
    /** What the site calls the secret field, or null when the engine takes no login. */
    val secretLabel: String?,
    val userIdLabel: String? = null,
    val loginHelp: String,
) {
    Danbooru(
        label = "Danbooru",
        usernameLabel = "Username",
        secretLabel = "API key",
        loginHelp = "Make an API key on your profile page, under API Key. Moedex never needs your password.",
    ),
    Gelbooru(
        label = "Gelbooru",
        usernameLabel = null,
        secretLabel = "API key",
        userIdLabel = "User ID",
        loginHelp = "gelbooru.com answers only signed-in apps: copy both from Settings → Options → API Access Credentials. " +
            "Pasting the whole “&api_key=…&user_id=…” line into the key field works too. Older Gelbooru sites need neither.",
    ),
    Moebooru(
        label = "Moebooru",
        usernameLabel = "Username",
        secretLabel = "Password",
        loginHelp = "Moebooru has no API keys. Moedex keeps only the salted hash the site expects, never the password itself. " +
            "It is checked when you first favorite or comment.",
    ),
    Shimmie2(
        label = "Shimmie2",
        usernameLabel = null,
        secretLabel = null,
        loginHelp = "Shimmie2's API is read-only, so there is nothing to sign in to.",
    ),
    Szurubooru(
        label = "Szurubooru",
        usernameLabel = "Username",
        secretLabel = "Password or token",
        loginHelp = "Give a login token, or your password and Moedex will make a token named “Moedex” and keep only that.",
    ),
    Moekura(
        label = "Moekura",
        usernameLabel = null,
        secretLabel = "API key",
        loginHelp = "Make a key under Settings → API keys (it starts with mka_). Moedex learns your name from it.",
    );

    val takesLogin: Boolean get() = secretLabel != null
}

@Serializable
data class Site(
    val id: String,
    val name: String,
    val engine: Engine,
    /** The site's root, without a trailing slash. */
    val url: String,
    val username: String = "",
    /** API key, login token or password hash, depending on [engine]. */
    val secret: String = "",
    /** Gelbooru's numeric user ID. */
    val userId: String = "",
) {
    val isLoggedIn: Boolean
        get() = when (engine) {
            Engine.Gelbooru -> secret.isNotBlank() && userId.isNotBlank()
            Engine.Moekura -> secret.isNotBlank()
            Engine.Shimmie2 -> false
            else -> secret.isNotBlank() && username.isNotBlank()
        }

    val httpUrl: HttpUrl get() = requireNotNull(url.toHttpUrlOrNull()) { "Not a web address: $url" }

    val host: String get() = url.toHttpUrlOrNull()?.host ?: url

    /** On a private network, which Android 17 lets apps reach only with permission. */
    val isOnLocalNetwork: Boolean get() = isLocalHost(host)

    companion object {
        private val localSuffixes = listOf(".local", ".lan", ".home", ".home.arpa", ".internal", ".localhost")

        /**
         * Whether [host] is a private address or a name only a local network resolves. Names that
         * local DNS maps to a private address can't be told apart without looking them up.
         */
        fun isLocalHost(host: String): Boolean {
            val name = host.lowercase().trim('[', ']')
            if (name == "localhost" || localSuffixes.any { name.endsWith(it) }) return true
            val octets = name.split('.').map { it.toIntOrNull() }
            if (octets.size == 4 && octets.all { it != null && it in 0..255 }) {
                val (a, b) = octets.requireNoNulls()
                return a == 10 || a == 127 || (a == 172 && b in 16..31) || (a == 192 && b == 168) ||
                    (a == 169 && b == 254) || (a == 100 && b in 64..127)
            }
            if (':' in name) return name == "::1" || name.startsWith("fc") || name.startsWith("fd") || name.startsWith("fe80")
            // A single label, like "nas", only resolves on a local network.
            return '.' !in name
        }

        /** Tidies what someone typed into a site address, or returns null when it can't be one. */
        fun normalizeUrl(input: String): String? {
            var text = input.trim().trimEnd('/')
            if (text.isEmpty()) return null
            if (!text.contains("://")) text = "https://$text"
            val url = text.toHttpUrlOrNull() ?: return null
            val path = url.encodedPath.trimEnd('/')
            return "${url.scheme}://${url.host}${if (url.port != HttpUrl.defaultPort(url.scheme)) ":${url.port}" else ""}$path"
        }
    }
}

/** Well-known public sites offered when adding one. */
data class SitePreset(val name: String, val engine: Engine, val url: String, val needsLogin: Boolean = false) {
    companion object {
        val all = listOf(
            SitePreset("Danbooru", Engine.Danbooru, "https://danbooru.donmai.us"),
            SitePreset("Safebooru (Danbooru)", Engine.Danbooru, "https://safebooru.donmai.us"),
            SitePreset("Gelbooru", Engine.Gelbooru, "https://gelbooru.com", needsLogin = true),
            SitePreset("Safebooru", Engine.Gelbooru, "https://safebooru.org"),
            SitePreset("yande.re", Engine.Moebooru, "https://yande.re"),
            SitePreset("Konachan.net", Engine.Moebooru, "https://konachan.net"),
        )
    }
}
