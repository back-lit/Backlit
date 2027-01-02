package app.backlit.data

import app.backlit.BuildConfig
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Who is asking, and where to complain. Wikipedia turns away whoever does not say so. */
const val AGENT = "Backlit/${BuildConfig.VERSION_NAME} (+https://github.com/back-lit/Backlit)"

/** Until when a service does not want to be asked, if it said so. */
private val resting = ConcurrentHashMap<String, Long>()
private const val HOUR = 3_600_000L

/** How long the service behind [url] still wants to be left alone. */
internal fun restOf(url: String): Long = resting[URL(url).authority]?.let { it - System.currentTimeMillis() }?.coerceAtLeast(0) ?: 0

/** Status and body. The body is empty unless the status is 200. Throws IOException when there is no answer. */
internal fun http(url: String, headers: Map<String, String> = emptyMap(), post: String? = null, redirects: Boolean = true, opened: (HttpURLConnection) -> Unit = {}): Pair<Int, String> {
    if (restOf(url) > 0) return 429 to ""
    val connection = URL(url).openConnection() as HttpURLConnection
    opened(connection)
    connection.connectTimeout = 10_000
    connection.readTimeout = 20_000
    connection.setRequestProperty("Accept", "application/json")
    connection.setRequestProperty("User-Agent", AGENT)
    headers.forEach(connection::setRequestProperty)
    connection.instanceFollowRedirects = redirects
    return try {
        if (post != null) {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.outputStream.use { it.write(post.toByteArray()) }
        }
        val status = connection.responseCode
        if (status == 429 || status == 503) connection.getHeaderField("Retry-After")?.trim()?.toLongOrNull()?.takeIf { it > 0 }?.let { resting[connection.url.authority] = System.currentTimeMillis() + minOf(it * 1000, HOUR) }
        status to if (status == 200) connection.inputStream.bufferedReader().use { it.readText() } else ""
    } finally {
        connection.disconnect()
    }
}

/** The same for somebody who may stop waiting: then the connection is closed too. A service that asks for a few seconds gets them. */
internal suspend fun fetch(url: String, headers: Map<String, String> = emptyMap(), post: String? = null, redirects: Boolean = true): Pair<Int, String> = withContext(Dispatchers.IO) {
    var open: HttpURLConnection? = null
    try {
        coroutineScope {
            val watch = launch(start = CoroutineStart.UNDISPATCHED) { try { awaitCancellation() } finally { open?.disconnect() } }
            var answer = http(url, headers, post, redirects) { open = it }
            val rest = restOf(url)
            if (answer.first != 200 && rest in 1..SHORT) { delay(rest); answer = http(url, headers, post, redirects) { open = it } }
            open = null
            watch.cancel()
            answer
        }
    } catch (e: IOException) {
        // Closing it from outside looks like a lost connection.
        ensureActive()
        throw e
    }
}
private const val SHORT = 5_000L

internal fun String.encoded(): String = URLEncoder.encode(this, "UTF-8")
