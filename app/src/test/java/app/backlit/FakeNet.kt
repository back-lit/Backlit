package app.backlit

import android.util.Base64
import app.backlit.social.choiceOf
import app.backlit.social.Client
import app.backlit.social.Known
import app.backlit.social.MARK
import app.backlit.social.Pending
import app.backlit.social.Person
import app.backlit.social.Session
import app.backlit.social.SigningKey
import app.backlit.social.markOf
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URLDecoder
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

/** Bluesky in a few lines: address book, everyone's server and the index in one, all in memory. NetTest runs against the real software. */
class FakeNet(private val app: TestApp) {
    val client = Client("")
    val me = did("robin")
    /** By person, or by the room and the person, and then by kind and key. */
    val records = ConcurrentHashMap<String, java.util.concurrent.ConcurrentSkipListMap<String, JsonObject>>()
    val people = ConcurrentHashMap<String, Person>()
    val members = CopyOnWriteArrayList<String>()
    val asked = CopyOnWriteArrayList<String>()
    val sent = CopyOnWriteArrayList<Pair<String, String>>()
    val bskyFollows = CopyOnWriteArrayList<String>()
    /** How long a record takes to arrive, in milliseconds. */
    @Volatile var slow = 0L
    @Volatile var arriving = 0
    @Volatile var refuse: Pair<String, Int>? = null
    /** What is done, and never answered. */
    @Volatile var lose: String? = null
    /** Something that happens there once, right before this is answered. */
    @Volatile var meanwhile: Pair<String, () -> Unit>? = null
    /** Lists of this kind are looked up at once, and come only when this changes. */
    @Volatile var behind: String? = null
    @Volatile var held = 0
    private var next = 0
    /** The most the index names at once. */
    @Volatile var pageOf = 100
    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val url = "http://127.0.0.1:${socket.localPort}"

    // The library in someone's account
    class No(val code: String, val status: Int = 400)
    val shelf = "at:space/$me/${client.library}/self"
    /** Spaces that were made, and how often something was written to them. */
    val rooms = ConcurrentHashMap<String, Int>()
    val files = ConcurrentHashMap<String, ByteArray>()
    /** Titles the server will not take, as it would something too large. */
    val unwanted = CopyOnWriteArrayList<String>()
    fun kept() = box("$shelf/$me").toMap()
    fun games() = kept().filterKeys { it.startsWith(client.game + "/") }.values.filter { it["gone"] == null }
    private fun cidOf(value: JsonObject) = "bafy" + java.security.MessageDigest.getInstance("SHA-256").digest(value.toString().toByteArray()).take(12).joinToString("") { "%02x".format(it) }
    private fun shelfAnswer(what: String, arg: (String) -> String, sent: JsonObject): Any? {
        fun said(name: String) = sent[name]?.jsonPrimitive?.contentOrNull.orEmpty()
        val space = arg("space").ifEmpty { said("space") }
        if (what == "createSpace") return if (rooms.putIfAbsent(shelf, 0) == null) buildJsonObject { put("uri", shelf) } else No("SpaceAlreadyExists")
        if (!rooms.containsKey(space)) return No("SpaceNotFound")
        val box = box("$space/$me")
        return when (what) {
            "deleteSpace" -> { rooms.remove(space); records.remove("$space/$me"); JsonObject(emptyMap()) }
            "getLatestCommit" -> if (rooms[space] == 0) No("RepoNotFound") else buildJsonObject { put("commit", buildJsonObject { put("rev", "rev${rooms[space]}") }) }
            "getRecord" -> box["${arg("collection")}/${arg("rkey")}"]?.let { buildJsonObject { put("uri", "x"); put("cid", cidOf(it)); put("value", it) } }
            "getBlob" -> files[arg("cid")] ?: No("BlobNotFound")
            "listRecords" -> {
                val all = box.filterKeys { it.startsWith(arg("collection") + "/") }.entries.toList(); val from = arg("cursor").ifEmpty { "0" }.toInt(); val most = arg("limit").ifEmpty { "50" }.toInt().also { require(it <= 1000) }
                buildJsonObject {
                    put("records", buildJsonArray { all.drop(from).take(most).forEach { (key, value) -> add(buildJsonObject { put("rkey", key.substringAfter("/")); put("collection", arg("collection")); put("cid", cidOf(value)); if (arg("excludeValues") != "true") put("value", value) }) } })
                    if (from + most < all.size) put("cursor", "${from + most}")
                }
            }
            "applyWrites" -> {
                val writes = sent["writes"]!!.jsonArray.map { it.jsonObject }; if (writes.size > 200 || sent.toString().toByteArray().size > 1_000_000) return No("InvalidRequest")
                writes.forEach { w ->
                    val at = "${w["collection"]!!.jsonPrimitive.content}/${w["rkey"]!!.jsonPrimitive.content}"; val kind = w["\$type"]!!.jsonPrimitive.content.substringAfter("#")
                    if (kind == "create" && at in box) return No("RecordAlreadyExists"); if (kind != "create" && at !in box) return No("RecordNotFound")
                    if (w["value"]?.jsonObject?.get("game")?.jsonObject?.get("title")?.jsonPrimitive?.content in unwanted) return No("InvalidRecord")
                }
                rooms.merge(space, 1, Int::plus)
                buildJsonObject { put("results", buildJsonArray { writes.forEach { w -> val value = w["value"]!!.jsonObject; box["${w["collection"]!!.jsonPrimitive.content}/${w["rkey"]!!.jsonPrimitive.content}"] = value; add(buildJsonObject { put("cid", cidOf(value)) }) } }) }
            }
            else -> null
        }
    }

    fun did(name: String) = "did:plc:" + name.lowercase().padEnd(24, 'a').take(24)
    private fun box(where: String) = records.getOrPut(where) { java.util.concurrent.ConcurrentSkipListMap() }
    fun room(owner: String) = "at:space/$owner/${client.friends}/self"

    fun person(name: String, about: String = "", handle: String = "${name.lowercase()}.bsky.social"): String = did(name).also { people[it] = Person(it, handle, name, about); put(it, client.profile, "self", buildJsonObject { }) }
    fun icon(did: String, name: String) = put(did, client.profile, "self", buildJsonObject { put("icon", name) })
    fun put(where: String, kind: String, key: String, value: JsonObject) { box(where)["$kind/$key"] = value }
    fun follow(from: String, to: String) = put(from, client.follow, to, buildJsonObject { put("subject", to) })

    fun share(by: String, title: String, hoursAgo: Int, kind: String = "finished", score: Int? = null, minutes: Int? = null, platform: String = "", text: String = "", cover: String? = null, friends: Boolean = false, spoilers: Boolean = false, games: List<Pair<String, String?>> = emptyList(), marked: Boolean = !friends, more: JsonObject = JsonObject(emptyMap()), studio: String = MADE[title].orEmpty()): String {
        val key = "k%06d".format(1000 - hoursAgo) + next++
        val where = if (friends) "${room(by)}/$by" else by
        put(where, client.share, key, buildJsonObject {
            put("createdAt", Instant.now().minusSeconds(hoursAgo * 3600L).toString()); put("kind", kind); if (marked) put("app", MARK)
            put(if (games.isEmpty()) "game" else "list", buildJsonObject {
                put(if (games.isEmpty()) "title" else "name", title); if (games.isEmpty() && studio.isNotEmpty()) put("studio", studio)
                if (games.isNotEmpty()) { put("size", games.size); put("games", buildJsonArray { games.forEach { (one, art) -> add(buildJsonObject { put("title", one); art?.let { put("cover", blob(it)) } }) } }) }
            })
            cover?.let { put("cover", blob(it)) }; score?.let { put("score", it) }; minutes?.let { put("minutes", it) }; if (platform.isNotEmpty()) put("platform", platform); if (text.isNotEmpty()) put("text", text); if (spoilers) put("spoilers", true); more.forEach { (k, v) -> put(k, v) }
        })
        return if (friends) "$where/${client.share}/$key" else "at://$by/${client.share}/$key"
    }

    /** What the app writes for a score that counts. */
    fun rate(by: String, title: String, tenths: Int, hoursAgo: Int, text: String = "", kind: String = "finished", minutes: Int? = null, cover: String? = null, spoilers: Boolean = false, feels: List<String> = emptyList()): String {
        val uri = share(by, title, hoursAgo, kind, tenths, minutes, text = text, cover = cover, spoilers = spoilers, more = JsonObject(if (feels.isEmpty()) emptyMap() else mapOf("feels" to buildJsonArray { feels.forEach { add(JsonPrimitive("backlit:feel/${it.lowercase()}")) } })))
        val key = client.share + "/" + uri.substringAfterLast("/")
        records[by]!!.computeIfPresent(key) { _, had -> JsonObject(had + buildJsonObject { put("rating", true); put("about", markOf(title)); put("scored", "backlit:score/$tenths"); if (text.isNotEmpty()) put("said", markOf(title)) }) }
        return uri
    }

    fun goal(by: String, year: Int, target: Int, best: String, tenths: Int, hoursAgo: Int) = put(by, client.share, "goal-$year", buildJsonObject {
        put("createdAt", Instant.now().minusSeconds(hoursAgo * 3600L).toString()); put("kind", "goal"); put("app", MARK)
        put("goal", buildJsonObject { put("year", year); put("target", target); put("done", target); put("games", buildJsonArray { add(buildJsonObject { put("title", best); put("score", tenths) }) }) })
    })

    /** What someone shows of their library. */
    fun page(by: String, target: Int, done: Int, shelves: List<Pair<String, List<Pair<String, String?>>>>, favorites: List<Triple<String, String, Int>>) = put(by, client.profile, "self", buildJsonObject {
        put("icon", "fox")
        put("page", buildJsonObject {
            put("goal", buildJsonObject { put("year", java.time.LocalDate.now().year); put("target", target); put("done", done) })
            put("shelves", buildJsonArray { shelves.forEach { (id, games) -> add(buildJsonObject { put("id", id); put("size", games.size); put("games", buildJsonArray { games.forEach { (title, art) -> add(buildJsonObject { put("title", title); art?.let { put("cover", blob(it)) } }) } }) }) } })
            put("favorites", buildJsonArray { favorites.forEach { (title, art, score) -> add(buildJsonObject { put("title", title); put("cover", blob(art)); put("score", score) }) } })
        })
    })

    fun say(by: String, uri: String, text: String, minutesAgo: Int, to: String? = null) = put(by, client.reply, "r%06d".format(99999 - minutesAgo), buildJsonObject { to?.let { put("parent", buildJsonObject { put("uri", it); put("cid", "bafy") }) }; put("subject", buildJsonObject { put("uri", uri); put("cid", "bafy") }); put("text", text); put("createdAt", Instant.now().minusSeconds(minutesAgo * 60L).toString()) })
    /** Asks which game to play next. */
    fun ask(by: String, hoursAgo: Int, vararg games: Pair<String, String?>) = share(by, "x", hoursAgo, "vote", games = games.toList()).also { uri ->
        records[by]!!.computeIfPresent(client.share + "/" + uri.substringAfterLast("/")) { _, had -> JsonObject(had - "list" + ("vote" to had["list"]!!)) }
    }
    fun like(by: String, uri: String, choice: Int? = null) = put(by, client.like, "l${next++}", buildJsonObject { put("subject", buildJsonObject { put("uri", uri); put("cid", "bafy") }); choice?.let { put("choice", choiceOf(it)) }; put("createdAt", Instant.now().toString()) })
    internal fun blob(name: String) = buildJsonObject { put("\$type", "blob"); put("ref", buildJsonObject { put("\$link", "bafkrei" + name.replace("-", "2").padEnd(40, '7')) }); put("mimeType", "image/jpeg"); put("size", 100) }

    /** Puts the app in the state it has after joining. */
    fun joined(ended: Boolean = false, names: String = client.root, home: File = app.filesDir, scope: String = client.scope(true)) {
        app.netUrl = url
        val folder = File(home, "social").apply { mkdirs() }
        if (!ended) File(folder, "session.json").writeText(Json.encodeToString(Session(me, url, url, "$url/token", null, "http://localhost", SigningKey.kept().first, "access", "refresh", System.currentTimeMillis() + 3_600_000, scope)))
        File(folder, "known.json").writeText(Json.encodeToString(Known(me = me, names = names)))
    }

    /** Leaves the app waiting for the browser and returns the end of the address it would come back to. */
    fun pending(): String {
        File(app.filesDir, "social").apply { mkdirs() }.resolve("pending.json").writeText(Json.encodeToString(Pending(me, url, url, "$url/token", null, client.id(true), "http://localhost", SigningKey.kept().first, "state", "secret", System.currentTimeMillis())))
        return "state=state&code=code&iss=" + java.net.URLEncoder.encode(url, "UTF-8")
    }

    private fun rows(where: String, kind: String, uri: String) = box(where).filterKeys { it.startsWith("$kind/") }.entries.reversed().map { (key, value) -> buildJsonObject { put("uri", "$uri/$key"); put("rkey", key.substringAfter("/")); put("collection", kind); put("cid", "bafy$key"); put("value", value) } }

    private fun answer(path: String, q: Map<String, List<String>>, raw: ByteArray): Any? {
        fun arg(name: String) = q[name]?.firstOrNull().orEmpty()
        val sent = runCatching { Json.parseToJsonElement(raw.decodeToString()).jsonObject }.getOrNull() ?: JsonObject(emptyMap())
        fun said(name: String) = sent[name]?.jsonPrimitive?.contentOrNull.orEmpty()
        fun profile(p: Person) = buildJsonObject { put("did", p.did); put("handle", p.handle); put("displayName", p.name); put("description", p.about); p.avatar?.let { put("avatar", it) }; if (p.flagged) put("labels", buildJsonArray { add(buildJsonObject { put("val", "porn") }) }) }
        fun written(uri: String, where: String, key: String): JsonObject { put(where, said("collection"), key, sent["record"]!!.jsonObject); return buildJsonObject { put("uri", "$uri/${said("collection")}/$key"); put("cid", "bafy$key") } }
        if (path.startsWith("/did:")) return buildJsonObject { put("id", path.drop(1)); put("alsoKnownAs", buildJsonArray { add("at://" + people[path.drop(1)]?.handle) }); put("service", buildJsonArray { add(buildJsonObject { put("id", "#atproto_pds"); put("type", "AtprotoPersonalDataServer"); put("serviceEndpoint", url) }) }) }
        if ("atproto.space." in path && (client.library in arg("space") || client.library in said("space") || said("spaceType") == client.library)) return shelfAnswer(path.substringAfterLast('.'), ::arg, sent)
        return when (path.substringAfterLast('/')) {
            "token" -> buildJsonObject { put("access_token", "access"); put("refresh_token", "refresh"); put("token_type", "DPoP"); put("sub", me); put("expires_in", 3600); put("scope", client.scope(true)) }
            "oauth-protected-resource" -> buildJsonObject { put("authorization_servers", buildJsonArray { add(url) }) }
            "com.atproto.identity.resolveHandle" -> people.values.find { it.handle == arg("handle") }?.let { p -> buildJsonObject { put("did", p.did) } }
            "app.bsky.actor.getProfiles" -> buildJsonObject { put("profiles", buildJsonArray { q["actors"].orEmpty().mapNotNull { people[it] }.forEach { add(profile(it)) } }) }
            "app.bsky.actor.searchActorsTypeahead" -> buildJsonObject { put("actors", buildJsonArray { people.values.filter { arg("q").lowercase() in it.handle }.sortedBy { it.handle }.forEach { add(profile(it)) } }) }
            "app.bsky.graph.getFollows" -> buildJsonObject { put("follows", buildJsonArray { bskyFollows.mapNotNull { people[it] }.forEach { add(profile(it)) } }) }
            "com.atproto.sync.listReposByCollection" -> buildJsonObject { put("repos", buildJsonArray { records.filter { "${client.profile}/self" in it.value }.keys.forEach { add(buildJsonObject { put("did", it) }) } }) }
            "blue.microcosm.links.getManyToMany", "blue.microcosm.links.getManyToManyCounts" -> {
                val (kind, field) = arg("source").split(":"); val to = arg("pathToOther"); require(!to.startsWith("."))
                val hits = records.filter { it.key.startsWith("did:") }.flatMap { (did, all) -> all.filter { (key, value) -> key.startsWith("$kind/") && (if ("." in field) (value[field.substringBefore(".")] as? JsonObject)?.get(field.substringAfter(".")) else value[field]).let { it as? JsonPrimitive }?.content == arg("subject") }.flatMap { (key, value) -> (if (to.endsWith("[]")) (value[to.dropLast(2)] as? JsonArray).orEmpty() else listOfNotNull(value[to])).mapNotNull { it as? JsonPrimitive }.map { Triple(did, key.substringAfter("/"), it.content) } } }
                if (path.endsWith("Counts")) buildJsonObject { put("counts_by_other_subject", buildJsonArray { hits.groupBy { it.third }.toSortedMap().forEach { (score, all) -> add(buildJsonObject { put("subject", score); put("total", all.size); put("distinct", all.distinctBy { it.first }.size) }) } }); put("cursor", JsonNull) }
                else buildJsonObject { put("items", buildJsonArray { hits.drop(arg("cursor").ifEmpty { "0" }.toInt()).take(arg("limit").toInt()).forEach { (did, key, score) -> add(buildJsonObject { put("linkRecord", buildJsonObject { put("did", did); put("collection", kind); put("rkey", key) }); put("otherSubject", score) }) } }); (arg("cursor").ifEmpty { "0" }.toInt() + arg("limit").toInt()).let { on -> if (hits.size > on) put("cursor", "$on") else put("cursor", JsonNull) } }
            }
            "blue.microcosm.links.getBacklinks" -> {
                val (kind, field) = arg("source").split(":")
                fun points(value: JsonObject) = if (field.endsWith("[]")) (value[field.dropLast(2)] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }.find { it == arg("subject") } else (if ("." in field) value[field.substringBefore(".")]?.jsonObject?.get(field.substringAfter(".")) else value[field])?.let { it as? JsonPrimitive }?.content
                val hits = records.filter { it.key.startsWith("did:") }.flatMap { (did, all) -> all.filter { (key, value) -> key.startsWith("$kind/") && arg("subject") == points(value) }.map { (key, value) -> Triple(did, key.substringAfter("/"), value["createdAt"]?.jsonPrimitive?.content.orEmpty()) } }.sortedByDescending { it.third }
                val from = arg("cursor").ifEmpty { "0" }.toInt(); val most = arg("limit").toInt().coerceAtMost(pageOf)
                buildJsonObject { put("total", hits.size); if (from + most < hits.size) put("cursor", "${from + most}"); put("records", buildJsonArray { hits.drop(from).take(most).forEach { (did, key, _) -> add(buildJsonObject { put("did", did); put("collection", kind); put("rkey", key) }) } }) }
            }
            "com.atproto.sync.getLatestCommit" -> buildJsonObject { put("rev", box(arg("did")).hashCode().toString()) }
            "com.atproto.repo.listRecords" -> buildJsonObject { put("records", JsonArray(rows(arg("repo"), arg("collection"), "at://${arg("repo")}").take(arg("limit").toInt()))) }
            "com.atproto.repo.getRecord" -> box(arg("repo"))["${arg("collection")}/${arg("rkey")}"]?.let { buildJsonObject { put("uri", "at://x"); put("cid", "bafy"); put("value", it) } }
            "com.atproto.repo.createRecord" -> written("at://${said("repo")}", said("repo"), said("rkey").also { next++ })
            "com.atproto.repo.putRecord" -> { arriving++; Thread.sleep(slow); written("at://${said("repo")}", said("repo"), said("rkey")) }
            "com.atproto.repo.deleteRecord" -> { box(said("repo")).remove("${said("collection")}/${said("rkey")}"); JsonObject(emptyMap()) }
            "com.atproto.repo.applyWrites" -> { sent["writes"]!!.jsonArray.map { it.jsonObject }.forEach { box(said("repo")).remove("${it["collection"]!!.jsonPrimitive.content}/${it["rkey"]!!.jsonPrimitive.content}") }; JsonObject(emptyMap()) }
            "com.atproto.repo.uploadBlob" -> buildJsonObject { blob("up${next++}").let { files[it["ref"]!!.jsonObject["\$link"]!!.jsonPrimitive.content] = raw; put("blob", it) } }
            "com.atproto.sync.getBlob", "com.atproto.space.getBlob" -> app.javaClass.classLoader!!.getResourceAsStream("covers/${arg("cid").removePrefix("bafkrei").trimEnd('7').replace("2", "-")}.png")?.readBytes()
            "com.atproto.memberspace.listMembers" -> buildJsonObject { put("members", buildJsonArray { members.forEach { add(buildJsonObject { put("did", it) }) } }) }
            "com.atproto.memberspace.putMembers" -> { sent["members"]!!.jsonArray.forEach { members.addIfAbsent(it.jsonObject["did"]!!.jsonPrimitive.content) }; JsonObject(emptyMap()) }
            "com.atproto.memberspace.removeMembers" -> { sent["dids"]!!.jsonArray.forEach { members.remove(it.jsonPrimitive.content) }; JsonObject(emptyMap()) }
            "com.atproto.space.getDelegationToken" -> buildJsonObject { put("token", "letter") }
            "com.atproto.space.authorizeSpaceSync" -> buildJsonObject { put("credential", "e30." + Base64.encodeToString("{\"exp\":${System.currentTimeMillis() / 1000 + 600}}".toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING) + ".x") }
            "com.atproto.space.listWriters" -> buildJsonObject { put("repos", buildJsonArray { records.keys.filter { it.startsWith(arg("space") + "/") }.forEach { add(buildJsonObject { put("repo", it.substringAfterLast('/')) }) } }) }
            "com.atproto.space.listRecords" -> buildJsonObject { put("records", JsonArray(rows("${arg("space")}/${arg("repo")}", arg("collection"), "${arg("space")}/${arg("repo")}"))) }
            "com.atproto.space.createRecord" -> written("${said("space")}/${said("repo")}", "${said("space")}/${said("repo")}", said("rkey").also { next++ })
            "com.atproto.space.putRecord" -> written("${said("space")}/${said("repo")}", "${said("space")}/${said("repo")}", said("rkey"))
            "com.atproto.space.deleteRecord" -> { box("${said("space")}/${said("repo")}").remove("${said("collection")}/${said("rkey")}"); JsonObject(emptyMap()) }
            "com.atproto.space.createSpace", "com.atproto.space.deleteSpace", "com.atproto.moderation.createReport" -> JsonObject(emptyMap())
            else -> null
        }
    }

    init {
        thread(isDaemon = true) { while (!socket.isClosed) runCatching { val visitor = socket.accept(); thread(isDaemon = true) { runCatching { visitor.use { serve(it.getInputStream(), it.getOutputStream()) } } } } }
    }

    private fun serve(from: InputStream, to: java.io.OutputStream) {
        val head = ByteArrayOutputStream()
        while (!head.toByteArray().let { it.size >= 4 && it.decodeToString(it.size - 4, it.size) == "\r\n\r\n" }) head.write(from.read().also { if (it < 0) return })
        val lines = head.toString().lines()
        val body = ByteArray(lines.find { it.startsWith("Content-Length:", true) }?.substringAfter(":")?.trim()?.toInt() ?: 0).also { var at = 0; while (at < it.size) at += from.read(it, at, it.size - at) }
        val address = lines.first().split(" ")[1]
        val q = address.substringAfter("?", "").split("&").filter { "=" in it }.groupBy({ it.substringBefore("=") }, { URLDecoder.decode(it.substringAfter("="), "UTF-8") })
        val path = URLDecoder.decode(address.substringBefore("?"), "UTF-8")
        asked += address
        if (body.isNotEmpty()) sent += path.substringAfterLast('/') to body.decodeToString()
        meanwhile?.takeIf { it.first in path }?.let { meanwhile = null; it.second() }
        val no = refuse?.takeIf { it.first in path }
        val answer = if (no != null) null else synchronized(this) { answer(path, q, body) }
        if (lose?.let { it in path } == true) return
        if ("listRecords" in path && behind != null && q["collection"]?.first() == behind) { held++; while (behind != null) Thread.sleep(20) }
        val off = answer as? No
        val bytes = answer as? ByteArray ?: (off?.let { buildJsonObject { put("error", it.code) } } ?: answer ?: buildJsonObject { put("error", if (no?.second == 401) "invalid_token" else "RecordNotFound") }).toString().toByteArray()
        to.write("HTTP/1.1 ${no?.second ?: off?.status ?: if (answer == null) 400 else 200} Reply\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
        to.write(bytes); to.flush()
    }

    fun stop() = socket.close()

    /** The people of the mockup. Robin has the phone. */
    fun neighbourhood() {
        person("Robin", handle = "robin.bsky.social"); val mira = person("Mira", "Mostly platformers. Slow, but thorough."); val jonas = person("Jonas"); val ada = person("Ada", handle = "ada.example.com"); val noor = person("Noor"); val teo = person("Teo")
        listOf(mira, jonas).forEach { follow(me, it) }; follow(mira, me); follow(mira, ada); follow(noor, me)
        bskyFollows += listOf(noor, teo)
        val celeste = share(mira, "Celeste", 2, score = 92, minutes = 1260, platform = "Nintendo Switch", text = "Hard, but it never felt unkind. The last climb had me standing up.", cover = "celeste")
        share(jonas, "Rainy Sunday games", 5, "list", games = listOf("Tunic" to "tunic", "Outer Wilds" to "outer-wilds", "Balatro" to "balatro", "Hades" to "hades", "Citizen Sleeper" to null))
        share(jonas, "Balatro", 9, "started", platform = "Android", cover = "balatro")
        share(mira, "Hades", 30, score = 88, minutes = 3300, platform = "Steam Deck", text = "One more run turned into forty.", cover = "hades", friends = true)
        share(mira, "Hollow Knight", 400, score = 95, minutes = 2800, platform = "PC", text = "The dead father is the final boss.", spoilers = true, cover = "hollow-knight")
        share(mira, "Tunic", 900, score = 81, minutes = 900, platform = "PC", cover = "tunic")
        say(jonas, celeste, "The strawberries nearly broke me.", 90); say(noor, celeste, "Same, and I would do it all again. The music in the last chapter helps a lot.", 40)
        share(noor, "Outer Wilds", 14, score = 97, minutes = 1500, platform = "PC", text = "I wish I could play it for the first time again.", cover = "outer-wilds"); share(teo, "Not for strangers", 1)
        people[teo] = people[teo]!!.copy(flagged = true)
        icon(mira, "fox"); icon(jonas, "dice"); icon(noor, "planet"); icon(ada, "from-a-later-version")
        like(jonas, celeste); like(noor, celeste); like(ada, celeste)
    }
}

/** Hades is left out, as in a share from before posts named the studio. */
private val MADE = mapOf("Celeste" to "Maddy Makes Games", "Hollow Knight" to "Team Cherry", "Outer Wilds" to "Mobius Digital", "Tunic" to "Isometricorp Games", "Balatro" to "LocalThunk")
