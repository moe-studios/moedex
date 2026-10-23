package moe.studios.moedex.core.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A request a site answered with an error, or one that couldn't be made. */
class BooruException(message: String, val status: Int? = null, cause: Throwable? = null) : IOException(message, cause)

/** Thrown for features an engine doesn't have, so screens can hide them instead. */
class UnsupportedFeatureException(feature: String) : UnsupportedOperationException("This site doesn't offer $feature.")

val lenientJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

class Http(val client: OkHttpClient) {

    /** The body of a successful response; anything else becomes a [BooruException]. */
    suspend fun text(request: Request): String {
        val response = try {
            client.newCall(request).await()
        } catch (e: IOException) {
            throw BooruException(e.message ?: "Couldn't reach the site.", cause = e)
        }
        return withContext(Dispatchers.IO) {
            response.use {
                val body = it.body.string()
                if (!it.isSuccessful) throw BooruException(errorMessage(it.code, body), it.code)
                body
            }
        }
    }

    suspend fun json(request: Request): JsonElement {
        val body = text(request)
        return try {
            lenientJson.parseToJsonElement(body.ifBlank { "null" })
        } catch (e: IllegalArgumentException) {
            throw BooruException("The site's answer wasn't JSON. Is the engine right?", cause = e)
        }
    }

    companion object {
        fun createClient(userAgent: String): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request()
                chain.proceed(
                    if (request.header("User-Agent") == null) {
                        request.newBuilder().header("User-Agent", userAgent).build()
                    } else {
                        request
                    },
                )
            }
            .build()

        internal fun errorMessage(status: Int, body: String): String {
            val fromBody = runCatching { lenientJson.parseToJsonElement(body) }.getOrNull()
                ?.let { findMessage(it) }
                ?.takeIf { it.isNotBlank() && it.length < 500 }
            return fromBody ?: when (status) {
                401 -> "The site wants you to sign in (401)."
                403 -> "The site refused the request (403)."
                404 -> "Not found (404)."
                429 -> "Too many requests; try again in a moment (429)."
                in 500..599 -> "The site had a problem ($status)."
                else -> "The site answered $status."
            }
        }

        private fun findMessage(element: JsonElement): String? {
            val obj = element as? JsonObject ?: return null
            (obj["error"] as? JsonObject)?.let { inner -> inner.str("message")?.let { return it } }
            return obj.str("message") ?: obj.str("description") ?: obj.str("reason") ?: obj.str("error") ?: obj.str("title")
        }
    }
}

suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(
        object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                continuation.resume(response) { _, value, _ -> value.close() }
            }
        },
    )
}
