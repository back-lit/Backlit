package app.backlit.data

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Status and body. The body is empty unless the status is 200. Throws IOException when there is no answer. */
internal fun http(url: String, headers: Map<String, String> = emptyMap(), post: String? = null, redirects: Boolean = true): Pair<Int, String> {
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.connectTimeout = 10_000
    connection.readTimeout = 20_000
    connection.setRequestProperty("Accept", "application/json")
    connection.setRequestProperty("User-Agent", "Backlit")
    headers.forEach(connection::setRequestProperty)
    connection.instanceFollowRedirects = redirects
    return try {
        if (post != null) {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.outputStream.use { it.write(post.toByteArray()) }
        }
        val status = connection.responseCode
        status to if (status == 200) connection.inputStream.bufferedReader().use { it.readText() } else ""
    } finally {
        connection.disconnect()
    }
}

internal fun String.encoded(): String = URLEncoder.encode(this, "UTF-8")
