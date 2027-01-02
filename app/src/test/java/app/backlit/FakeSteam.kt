package app.backlit

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URLDecoder
import kotlinx.serialization.json.*

/** Answers like Steam's shop, from a hundred and some games it really sells. */
class FakeSteam {
    private val all = Json.parseToJsonElement(javaClass.classLoader!!.getResourceAsStream("steam-shop.json")!!.reader().readText()).jsonObject
    val games = all.getValue("games").jsonArray.map { it.jsonObject }
    val asked = java.util.concurrent.CopyOnWriteArrayList<String>()
    @Volatile var down = false
    private val server = com.sun.net.httpserver.HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
    val url = "http://127.0.0.1:${server.address.port}"

    private val JsonObject.id get() = getValue("appid").jsonPrimitive.long
    private fun JsonObject.tags() = getValue("tags").jsonArray.map { it.jsonObject.getValue("tagid").jsonPrimitive.int }

    init {
        server.executor = java.util.concurrent.Executors.newFixedThreadPool(4) { Thread(it).apply { isDaemon = true } }
        server.createContext("/") { call ->
            val path = call.requestURI.path; asked += call.requestURI.toString()
            val ask = call.requestURI.rawQuery?.substringAfter("input_json=", "")?.takeIf { it.isNotEmpty() }?.let { Json.parseToJsonElement(URLDecoder.decode(it.substringBefore('&'), "UTF-8")).jsonObject }
            val said: JsonElement? = when {
                down -> null
                "GetMostPlayedGames" in path -> buildJsonObject { put("rollup_date", 1_790_000_000); put("ranks", all.getValue("chart")) }
                "IStoreQueryService" in path -> ask!!.getValue("query").jsonObject.let { q ->
                    val must = q.getValue("filters").jsonObject.getValue("tagids_must_match").jsonArray.map { it.jsonObject.getValue("tagids").jsonArray.single().jsonPrimitive.int }
                    val from = q.getValue("start").jsonPrimitive.int
                    buildJsonObject { put("store_items", JsonArray(games.filter { g -> g.tags().containsAll(must) }.drop(from).take(q.getValue("count").jsonPrimitive.int))) }
                }
                "GetItems" in path -> ask!!.getValue("ids").jsonArray.map { it.jsonObject.id }.let { ids -> buildJsonObject { put("store_items", JsonArray(games.filter { it.id in ids })) } }
                else -> null
            }
            val bytes = if (said == null) ByteArray(0) else """{"response":$said}""".toByteArray()
            call.sendResponseHeaders(if (said == null) 503 else 200, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            call.responseBody.use { it.write(bytes) }
        }
        server.start()
    }

    fun stop() = server.stop(0)
}
