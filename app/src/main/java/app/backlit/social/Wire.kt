package app.backlit.social

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Where to ask. The tests point these at servers of their own, and only there may an address be on this machine. */
data class Hosts(
    /** Bluesky's public address book: handles, names, pictures and who follows whom. */
    val book: String = "https://public.api.bsky.app",
    val plc: String = "https://plc.directory",
    /** Knows who keeps records of one kind, tried in this order. */
    val relays: List<String> = listOf("https://relay1.us-east.bsky.network", "https://bsky.network"),
    /** Knows what points at a record. Run by volunteers, so everything works without it, with fewer replies found. */
    val links: String = "https://constellation.microcosm.blue",
    /** Where someone without an account makes one, and who gets the reports. */
    val home: String = "https://bsky.social",
    val moderation: String = "did:plc:ar7c4by46qjdydhdevvrndac#atproto_labeler",
    val local: Boolean = false,
)

/** An answer that is not the one hoped for. [code] is the server's own word for it. */
class AtpException(val status: Int, val code: String, message: String) : IOException(message)

class Answer(val status: Int, val body: ByteArray, private val headers: Map<String, String>) {
    fun header(name: String) = headers[name.lowercase()]
    val json: JsonObject by lazy { runCatching { Json.parseToJsonElement(body.decodeToString()) as? JsonObject }.getOrNull() ?: JsonObject(emptyMap()) }
    val ok get() = status in 200..299
    fun orThrow(): Answer = if (ok) this else throw AtpException(status, json.text("error").orEmpty(), json.text("message") ?: json.text("error_description") ?: "HTTP $status")
}

internal class Body(val type: String, val bytes: ByteArray) {
    companion object {
        fun json(value: JsonElement) = Body("application/json", value.toString().toByteArray())
        fun form(fields: Map<String, String>) = Body("application/x-www-form-urlencoded", query(fields.toList()).toByteArray())
    }
}

/** One question to one server. Answers longer than [most] are dropped, so nobody can fill the phone. */
internal suspend fun ask(url: String, headers: Map<String, String> = emptyMap(), body: Body? = null, most: Int = 3_000_000, method: String = if (body == null) "GET" else "POST"): Answer = withContext(Dispatchers.IO) {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 8_000
        connection.readTimeout = 15_000
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.setRequestProperty("Accept", "*/*")
        connection.setRequestProperty("User-Agent", "Backlit")
        headers.forEach(connection::setRequestProperty)
        connection.requestMethod = method
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", body.type)
            connection.outputStream.use { it.write(body.bytes) }
        } else if (method == "POST") {
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(0)
            connection.outputStream.close()
        }
        val status = connection.responseCode
        val stream = if (status >= 400) connection.errorStream else connection.inputStream
        Answer(status, stream?.use { it.upTo(most) } ?: ByteArray(0), connection.headerFields.filterKeys { it != null }.entries.associate { (name, all) -> name.lowercase() to all.last() })
    } finally {
        connection.disconnect()
    }
}

private fun InputStream.upTo(most: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val part = ByteArray(16_384)
    while (true) {
        val n = read(part)
        if (n < 0) return out.toByteArray()
        out.write(part, 0, n)
        if (out.size() > most) throw IOException("The answer is too long")
    }
}

/** The address of a server someone else named. Only the open internet by name, never a machine in the user's own network. */
internal fun Hosts.origin(address: String?): String? {
    val uri = try { URI(address?.trim() ?: return null) } catch (e: java.net.URISyntaxException) { return null }
    val host = uri.host?.lowercase() ?: return null
    if (uri.userInfo != null) return null
    val port = if (uri.port > 0) ":${uri.port}" else ""
    if (local && uri.scheme == "http" && (host == "localhost" || host == "127.0.0.1")) return "http://$host$port"
    val named = '.' in host && !host.startsWith("[") && host.last().isLetter() && LOCAL_NAMES.none { host.endsWith(it) }
    return if (uri.scheme == "https" && named && port.isEmpty()) "https://$host" else null
}

private val LOCAL_NAMES = listOf(".local", ".localhost", ".internal", ".lan", ".home", ".arpa", ".test", ".invalid", ".onion")

internal fun query(fields: List<Pair<String, String>>) = fields.joinToString("&") { (k, v) -> "${k.percent()}=${v.percent()}" }

internal fun String.percent(): String = java.net.URLEncoder.encode(this, "UTF-8").replace("+", "%20")

internal fun JsonElement?.obj(): JsonObject? = this as? JsonObject
internal fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
internal fun JsonObject.number(key: String): Long? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.contentOrNull?.toLongOrNull()
internal fun JsonObject.yes(key: String): Boolean = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.contentOrNull == "true"
internal fun JsonObject.all(key: String): List<JsonObject> = (this[key] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
