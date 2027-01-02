package app.backlit.data

import java.security.MessageDigest
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.json.longOrNull

/**
 * A game as it is kept in the user's account, and how two phones' versions of it become one.
 * Numbers that only mean something on one phone are left out. What names another game names its [key][record].
 */
object Kept {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val none = JsonObject(emptyMap())

    /** What stores and databases say of a game, and when they were asked. It is kept along, but it alone is no reason to write. */
    private val LOOKED_UP = setOf(
        "price", "fullPrice", "currency", "priceAskedAt", "toldPrice", "toldLeaving", "others", "othersVotes", "othersAskedAt",
        "igdbPlayers", "igdbVotes", "igdbScore", "metacritic", "liked", "igdbAskedAt", "aboutAskedAt", "seriesAskedAt", "detailsTried", "featsDone", "featsAll", "featsAskedAt", "steamLow", "xboxLow", "xboxPlayed",
    )
    /** These only ever go up, so the higher one is the later one. */
    private val COUNTERS = setOf("touchedAt", "steamMinutes", "xboxMinutes")
    /** Many things in one text, and what stands between them. */
    private val TOGETHER = listOf("lists" to "|", "moods" to "|", "links" to "\n")
    private val COUNTED = listOf(FROM_STEAM to "steamMinutes", FROM_XBOX to "xboxMinutes")

    // Writing

    /** Servers count no further than 2^53, so longer numbers travel as text. */
    private fun safe(e: JsonElement): JsonElement = when (e) {
        is JsonObject -> JsonObject(e.mapValues { safe(it.value) })
        is JsonArray -> JsonArray(e.map(::safe))
        is JsonPrimitive -> if (!e.isString && e.longOrNull?.let { it > MOST || it < -MOST } == true) JsonPrimitive(e.content) else e
    }

    internal fun <T> plain(form: KSerializer<T>, item: T, vararg less: String): JsonObject = JsonObject((safe(json.encodeToJsonElement(form, item)) as JsonObject) - less.toSet())
    internal fun <T> read(form: KSerializer<T>, from: JsonElement?, vararg more: Pair<String, JsonElement>): T? =
        try { json.decodeFromJsonElement(form, JsonObject((from as? JsonObject ?: none) + more)) } catch (e: IllegalArgumentException) { null }

    /** Everything about a game. [key] says what another one is called, or null when it is not kept. */
    fun record(entry: GameEntry, key: (Long) -> String?): JsonObject = JsonObject(buildMap<String, JsonElement> {
        put("game", plain(Game.serializer(), entry.game, "id", "parentId", "apart"))
        entry.game.parentId?.let(key)?.let { put("parent", JsonPrimitive(it)) }
        fun list(name: String, all: List<JsonElement>) { if (all.isNotEmpty()) put(name, JsonArray(all)) }
        list("apart", entry.game.apartIds.mapNotNull(key).sorted().map { JsonPrimitive(it) })
        list("playthroughs", entry.playthroughs.sortedBy { it.playthrough.id }.map { p ->
            JsonObject(plain(Playthrough.serializer(), p.playthrough, "id", "gameId") + ("sessions" to JsonArray(p.sessions.sortedBy { it.id }.map { plain(Session.serializer(), it, "id", "playthroughId") })))
        })
        list("steps", entry.steps.sortedBy { it.id }.map { plain(Step.serializer(), it, "id", "gameId") })
        list("awards", entry.awards.sortedWith(compareBy({ it.year }, { it.kind })).map { plain(Award.serializer(), it, "gameId") })
        list("opinions", entry.opinions.sortedBy { it.id }.map { plain(Opinion.serializer(), it, "id", "gameId") })
    })

    /** Null for something that is no game. Its numbers are all 0, and [Library.take] gives it new ones. */
    fun entry(record: JsonObject): GameEntry? {
        val zero = JsonPrimitive(0)
        val game = read(Game.serializer(), record["game"], "id" to zero)?.takeIf { it.title.isNotBlank() } ?: return null
        return GameEntry(
            game.copy(id = 0, parentId = null, apart = "", coverFile = game.coverFile?.let(::fileName), iconFile = game.iconFile?.let(::fileName))
                // The web page wrote where a game is in the store as if Steam counted its hours.
                .let { if (it.steamAppId != null && it.uncounted) it.copy(steamAppId = null, priceId = it.priceId ?: it.steamAppId) else it },
            all(record, "playthroughs").mapNotNull { p ->
                PlaythroughWithSessions(read(Playthrough.serializer(), p, "id" to zero, "gameId" to zero) ?: return@mapNotNull null, all(p, "sessions").mapNotNull { s ->
                    read(Session.serializer(), s, "id" to zero, "playthroughId" to zero)?.let { it.copy(photos = it.photoFiles.mapNotNull(::fileName).joinToString("\n")) }
                })
            },
            all(record, "steps").mapNotNull { read(Step.serializer(), it, "id" to zero, "gameId" to zero) },
            all(record, "awards").mapNotNull { read(Award.serializer(), it, "gameId" to zero) },
            all(record, "opinions").mapNotNull { read(Opinion.serializer(), it, "id" to zero, "gameId" to zero) },
        )
    }

    /** Names of pictures are made by the app. Anything else could point somewhere else on the phone. */
    private fun fileName(name: String) = name.takeIf { NAME.matches(it) }

    internal fun all(from: JsonObject, name: String): List<JsonObject> = (from[name] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
    internal fun names(from: JsonObject, name: String): List<String> = (from[name] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
    fun files(entry: GameEntry): List<String> = (listOfNotNull(entry.game.coverFile, entry.game.iconFile) + entry.photoFiles).distinct()

    /** The same for as long as nothing changed that is worth writing. */
    fun digest(record: JsonObject): String {
        val game = record["game"] as? JsonObject ?: none
        val told = unordered(JsonObject(record - "\$type" - "art" + ("game" to JsonObject(game - LOOKED_UP))))
        return MessageDigest.getInstance("SHA-256").digest(told.toString().toByteArray()).take(10).joinToString("") { "%02x".format(it) }
    }

    /** Servers put the names in an order of their own. */
    private fun sorted(e: JsonObject): Map<String, JsonElement> = e.toSortedMap().mapValues { ordered(it.value) }
    private fun ordered(e: JsonElement): JsonElement = when (e) { is JsonObject -> JsonObject(sorted(e)); is JsonArray -> JsonArray(e.map(::ordered)); else -> e }
    /** The order something was written in says nothing, and two phones need not agree on it. */
    private fun unordered(e: JsonElement): JsonElement = when (e) { is JsonObject -> JsonObject(e.toSortedMap().mapValues { unordered(it.value) }); is JsonArray -> JsonArray(e.map(::unordered).sortedBy { it.toString() }); else -> e }

    /** A newer version of the app may keep more about a game. What this one does not know of goes back as it came. */
    fun carried(mine: JsonObject, last: JsonObject?): JsonObject {
        if (last == null) return mine
        val game = (last["game"] as? JsonObject).orEmpty().filterKeys { it !in FIELDS }
        val rest = last.filterKeys { it !in PARTS }
        return if (game.isEmpty() && rest.isEmpty()) mine else JsonObject(mine + rest + ("game" to JsonObject((mine["game"] as? JsonObject).orEmpty() + game)))
    }

    // Two versions

    /**
     * What two phones did, together. [base] is what both knew before, or null when they never met.
     * Where only one of them changed something, that counts. Where both did, it is what stands on this phone, except that nothing written is lost for nothing.
     */
    fun merged(base: JsonObject?, mine: JsonObject, theirs: JsonObject): JsonObject {
        // Without anything both knew, such as on a phone that was set up from a backup, the side that was used last is asked first.
        val first = base != null || fresh(mine) > fresh(theirs)
        val b = base?.let { JsonObject(sorted(it)) }; val m = JsonObject(sorted(if (first) mine else theirs)); val t = JsonObject(sorted(if (first) theirs else mine))
        // Hours that a service counts are right only together with where its counting stands, so they come from one side.
        val behind = COUNTED.associate { (source, counter) -> source to (number(t, counter) > number(m, counter)) }
        return JsonObject((m.keys + t.keys).mapNotNull { k ->
            when (k) {
                "playthroughs" -> plays(b?.let { all(it, k) }, m, t, behind).takeIf { it.isNotEmpty() }?.let { k to JsonArray(it) }
                "art" -> k to JsonObject((m[k] as? JsonObject ?: none) + (t[k] as? JsonObject ?: none))
                "game" -> k to game(b?.get(k) as? JsonObject, m[k] as? JsonObject ?: none, t[k] as? JsonObject ?: none, behind)
                else -> both(b?.get(k), m[k], t[k])?.let { k to it }
            }
        }.toMap())
    }

    /** When something was last done with it that leaves a date. */
    private fun fresh(record: JsonObject) = maxOf(number(record, "touchedAt"), number(record, "ratedOn") * 86_400_000L)

    private fun number(record: JsonObject, name: String) = ((record["game"] as? JsonObject)?.get(name) as? JsonPrimitive)?.longOrNull ?: 0

    private fun game(b: JsonObject?, m: JsonObject, t: JsonObject, behind: Map<String, Boolean>): JsonObject {
        val all = (both(b, m, t) as JsonObject).toMutableMap()
        TOGETHER.forEach { (k, by) -> if (m[k] != t[k] && m[k] != b?.get(k) && t[k] != b?.get(k)) {
            fun of(o: JsonObject?) = (o?.get(k) as? JsonPrimitive)?.contentOrNull.orEmpty().split(by).filter { it.isNotBlank() }.map(::JsonPrimitive)
            together(of(b), of(m), of(t)).joinToString(by) { (it as JsonPrimitive).content }.let { if (it.isEmpty()) all.remove(k) else all[k] = JsonPrimitive(it) }
        } }
        COUNTERS.forEach { k -> listOfNotNull(m[k], t[k]).maxByOrNull { (it as? JsonPrimitive)?.longOrNull ?: 0 }?.let { all[k] = it } }
        // How far ahead this phone was, and what was played offline, belongs to the same count.
        listOf(FROM_STEAM to "steamAhead", FROM_STEAM to "steamOffline", FROM_STEAM to "steamOwed", FROM_XBOX to "xboxAhead").forEach { (source, k) -> if (m[k] != t[k]) (if (behind[source] == true) t[k] else m[k]).let { if (it == null) all.remove(k) else all[k] = it } }
        return JsonObject(all)
    }

    /** Three ways: what both knew, this phone and the other. Null is what is not there. */
    internal fun both(b: JsonElement?, m: JsonElement?, t: JsonElement?): JsonElement? = when {
        m == t || m == b -> t
        t == b -> m
        m is JsonObject && t is JsonObject -> JsonObject((m.keys + t.keys).mapNotNull { k -> both((b as? JsonObject)?.get(k), m[k], t[k])?.let { k to it } }.toMap())
        m is JsonArray && t is JsonArray -> JsonArray(together(b as? JsonArray ?: JsonArray(emptyList()), m, t))
        else -> m ?: t
    }

    /** Lists are what is in them. The same thing can be in one twice, as with two evenings of one hour each. */
    private fun together(b: List<JsonElement>, m: List<JsonElement>, t: List<JsonElement>): List<JsonElement> {
        val was = b.groupingBy { it }.eachCount(); val here = m.groupingBy { it }.eachCount(); val there = t.groupingBy { it }.eachCount()
        val left = (here.keys + there.keys).associateWith { e ->
            val x = was[e] ?: 0; val y = here[e] ?: 0; val z = there[e] ?: 0
            if (y == x) z else if (z == x) y else if (y > x && z > x) maxOf(y, z) else if (y < x && z < x) minOf(y, z) else (y + z - x).coerceAtLeast(0)
        }.toMutableMap()
        return (t + m).filter { e -> val n = left.getValue(e); left[e] = n - 1; n > 0 }
    }

    private fun bare(p: JsonObject) = JsonObject(p - "sessions")
    private fun one(a: JsonObject, b: JsonObject) = a["startedOn"] == b["startedOn"] && a["platform"] == b["platform"]
    private fun alike(a: JsonObject, b: JsonObject): Boolean {
        fun fits(k: String) = a[k] == null || b[k] == null || a[k] == b[k]
        return fits("startedOn") && fits("platform")
    }

    private fun plays(b: List<JsonObject>?, mine: JsonObject, theirs: JsonObject, behind: Map<String, Boolean>): List<JsonObject> {
        val m = all(mine, "playthroughs"); val t = all(theirs, "playthroughs")
        if (m == t || m == b) return t
        if (t == b) return m
        if (b == null && m.isNotEmpty() && t.isNotEmpty() && COUNTED.any { (_, counter) -> number(mine, counter) > 0 && number(theirs, counter) > 0 }) {
            // Both phones counted the same hours from the start. Adding them up would count them twice, so the one that knows more of them counts.
            fun known(all: List<JsonObject>) = all.sumOf { all(it, "sessions").size }
            val (more, less) = if (known(t) > known(m)) t to m else m to t
            val said = less.flatMap { all(it, "sessions") }
            return more.mapIndexed { i, p -> JsonObject(p + ("sessions" to JsonArray(withWords(all(p, "sessions"), said, rest = i == more.lastIndex)))) }
        }
        val before = b.orEmpty()
        val (m1, m2) = follow(before, m); val (t1, t2) = follow(before, t)
        val kept = before.indices.mapNotNull { i ->
            val x = m1[i]; val y = t1[i]
            if (x != null && y != null) play(before[i], x, y, behind) else (x ?: y)?.takeIf { it != before[i] }
        }
        val rest = m2.toMutableList()
        val added = t2.map { p -> val same = rest.find { one(it, p) } ?: rest.find { b == null && alike(it, p) }; if (same == null) p else { rest.remove(same); play(null, same, p, behind) } }
        return kept + added + rest
    }

    /** Finds each playthrough of [before] in [now], and what is new there. */
    private fun follow(before: List<JsonObject>, now: List<JsonObject>): Pair<Map<Int, JsonObject>, List<JsonObject>> {
        val left = now.toMutableList(); val found = HashMap<Int, JsonObject>()
        for (like in listOf<(JsonObject, JsonObject) -> Boolean>({ a, n -> bare(a) == bare(n) }, ::one, { a, n -> all(a, "sessions").let { it.isNotEmpty() && all(n, "sessions").containsAll(it) } }, ::alike))
            before.forEachIndexed { i, a -> if (i !in found) left.find { like(a, it) }?.let { found[i] = it; left.remove(it) } }
        return found to left
    }

    private fun play(b: JsonObject?, m: JsonObject, t: JsonObject, behind: Map<String, Boolean>): JsonObject {
        val base = b?.let { all(it, "sessions") }.orEmpty(); val here = all(m, "sessions"); val there = all(t, "sessions")
        fun of(all: List<JsonObject>, source: String?) = all.filter { s -> val from = (s["source"] as? JsonPrimitive)?.contentOrNull; if (source == null) COUNTED.none { it.first == from } else from == source }
        val counted = COUNTED.flatMap { (source, _) ->
            val x = of(base, source); val y = of(here, source); val z = of(there, source)
            if (y == z || y == x) z else if (z == x) y else if (behind[source] == true) withWords(z, y) else withWords(y, z)
        }
        @Suppress("UNCHECKED_CAST") val own = if (b == null) paired(of(here, null), of(there, null)) else together(of(base, null), of(here, null), of(there, null)) as List<JsonObject>
        val sessions = if (counted.isEmpty()) own else (own + counted).sortedBy { (it["playedOn"] as? JsonPrimitive)?.longOrNull ?: 0 }
        return JsonObject((both(b?.let(::bare), bare(m), bare(t)) as JsonObject) + ("sessions" to JsonArray(sessions)))
    }

    /**
     * Entries of two sides that share no memory. As many minutes on the same day are the same evening, whatever was written about it since and
     * whatever its pictures are called, and it keeps the words of both.
     */
    private fun paired(m: List<JsonObject>, t: List<JsonObject>): List<JsonObject> {
        val left = m.toMutableList()
        fun evening(s: JsonObject) = listOf(s["playedOn"], s["minutes"], s["source"])
        val same = t.associateWith { s -> t.count { it == s }.coerceAtMost(m.count { it == s }) }.toMutableMap()
        same.forEach { (s, n) -> repeat(n) { left.remove(s) } }
        return t.map { s ->
            val n = same.getValue(s); if (n > 0) { same[s] = n - 1; return@map s }
            val close = left.filter { evening(it) == evening(s) }
            val one = close.find { it["note"] == s["note"] } ?: close.find { "note" !in it || "note" !in s } ?: close.firstOrNull() ?: return@map s
            left.remove(one)
            val (x, y) = text(one, "note") to text(s, "note")
            val note = if (y in x) x else if (x in y) y else "$x\n$y"
            val photos = listOf(text(one, "photos"), text(s, "photos")).maxBy { it.lines().count(String::isNotBlank) }
            JsonObject(s + one + listOf("note" to note, "photos" to photos).filter { it.second.isNotEmpty() }.associate { (k, v) -> k to JsonPrimitive(v) })
        } + left
    }
    private fun text(s: JsonObject, name: String) = (s[name] as? JsonPrimitive)?.contentOrNull.orEmpty()

    /** What the user wrote about a day goes with it, whoever counted the day. With [rest], days that are not here come along. */
    private fun withWords(all: List<JsonObject>, others: List<JsonObject>, rest: Boolean = false): List<JsonObject> {
        val now = all.toMutableList()
        others.filter { o -> WORDS.any { it in o } && o !in all }.forEach { o ->
            val at = now.indexOfFirst { it["playedOn"] == o["playedOn"] && it["source"] == o["source"] && WORDS.none { w -> w in it } }
            if (at >= 0) now[at] = JsonObject(now[at] + o.filterKeys { it in WORDS })
            else if (rest && now.none { it["playedOn"] == o["playedOn"] && WORDS.all { w -> it[w] == o[w] } }) now += JsonObject(o + ("minutes" to JsonPrimitive(0)))
        }
        return now
    }

    // Finding a game

    /** The game of this phone that [record] is about, among those that are not kept yet. */
    fun same(record: GameEntry, here: List<GameEntry>): GameEntry? {
        val game = record.game
        fun differ(x: Any?, y: Any?) = x != null && y != null && x != y
        fun could(o: Game) = !differ(o.steamAppId, game.steamAppId) && !differ(o.xboxId, game.xboxId) && !differ(o.phonePackage, game.phonePackage) && (o.year == null || game.year == null || kotlin.math.abs(o.year - game.year) <= 1)
        return here.find { game.steamAppId != null && it.game.steamAppId == game.steamAppId } ?: here.find { game.xboxId != null && it.game.xboxId == game.xboxId }
            ?: core(game.title).takeIf { it.isNotEmpty() }?.let { title -> here.filter { core(it.game.title) == title && could(it.game) }.let { all -> all.find { it.game.year == game.year } ?: all.firstOrNull() } }
    }

    // What belongs to no game

    /** Challenges, series and smart lists, with [more] beside them. */
    internal fun rest(all: Library.Rest, more: Map<String, JsonElement>): JsonObject = JsonObject(buildMap {
        fun <T> list(name: String, form: KSerializer<T>, from: List<T>, vararg less: String) { if (from.isNotEmpty()) put(name, JsonArray(from.map { plain(form, it, *less) })) }
        list("challenges", Challenge.serializer(), all.challenges, "id")
        list("smartLists", SmartList.serializer(), all.lists, "id")
        // Which games a series has can be looked up again. Which of them the user sent away cannot.
        val volumes = all.volumes.sortedWith(compareBy({ !it.left }, { it.series }, { it.title }))
        var room = 300_000
        val some = volumes.associate { "${it.series}\n${it.title}" to plain(Volume.serializer(), it, "series", "title") }.filter { (k, v) -> room -= k.length + v.toString().length; room > 0 }
        if (some.isNotEmpty()) put("volumes", JsonObject(some))
        putAll(more)
    })

    fun carriedRest(mine: JsonObject, last: JsonObject?): JsonObject = JsonObject(last.orEmpty().filterKeys { it !in RESTS } + mine)

    fun markRest(record: JsonObject): String = digest(JsonObject(record - "volumes" + ("left" to JsonArray((record["volumes"] as? JsonObject).orEmpty().filterValues { (it as? JsonObject)?.get("left") == JsonPrimitive(true) }.keys.sorted().map { JsonPrimitive(it) }))))

    internal fun restOf(record: JsonObject): Library.Rest {
        val zero = JsonPrimitive(0)
        return Library.Rest(
            all(record, "challenges").mapNotNull { read(Challenge.serializer(), it, "id" to zero) },
            (record["volumes"] as? JsonObject).orEmpty().mapNotNull { (k, v) -> read(Volume.serializer(), v, "series" to JsonPrimitive(k.substringBefore("\n")), "title" to JsonPrimitive(k.substringAfter("\n"))) },
            all(record, "smartLists").mapNotNull { read(SmartList.serializer(), it, "id" to zero) },
        )
    }

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    private val FIELDS = Game.serializer().descriptor.elementNames.toSet()
    /** "subscriptions" is what older versions wrote. It is left out of what this one writes. */
    private val RESTS = setOf("\$type", "challenges", "smartLists", "subscriptions", "volumes", "look", "people")
    private val PARTS = setOf("\$type", "game", "parent", "apart", "playthroughs", "steps", "awards", "opinions", "art")
    private const val MOST = 9_007_199_254_740_991L
    private val WORDS = listOf("note", "photos", "feel")
    private val NAME = Regex("[A-Za-z0-9_-]{1,80}\\.[A-Za-z0-9]{1,5}")
}
