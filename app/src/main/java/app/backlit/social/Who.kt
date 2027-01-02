package app.backlit.social

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Someone as Bluesky knows them. */
@kotlinx.serialization.Serializable
data class Person(val did: String, val handle: String = "", val name: String = "", val about: String = "", val avatar: String? = null, val askedAt: Long = 0,
    /** Marked by Bluesky's moderators as something not to put in front of strangers. */
    val flagged: Boolean = false,
    /** The name of the picture chosen in Backlit. It wins over the one from Bluesky. */
    val icon: String? = null,
) {
    /** What to call them in a sentence. */
    val short: String get() = name.ifBlank { handle.substringBefore(".") }.ifBlank { "Someone" }
    val at: String get() = if (handle.isEmpty()) "" else "@$handle"
}

/** Finds the account behind a handle, and the server that keeps it. */
class AddressBook(private val hosts: Hosts) {
    private class Home(val server: String, val handles: List<String>)
    private val homes = ConcurrentHashMap<String, Home>()

    /** The account's lasting name, checked in both directions, or null when there is none. */
    suspend fun find(typed: String): String? {
        val name = clean(typed)
        if (isDid(name)) return name
        if (!HANDLE.matches(name)) return null
        val did = asked(name) ?: written(name) ?: return null
        return did.takeIf { name in home(it).handles }
    }

    private suspend fun asked(handle: String): String? {
        val answer = ask("${hosts.book}/xrpc/com.atproto.identity.resolveHandle?handle=${handle.percent()}")
        if (answer.status == 400) return null
        return answer.orThrow().json.text("did")?.takeIf(::isDid)
    }

    private suspend fun written(handle: String): String? = try {
        hosts.origin("https://$handle")?.let { ask("$it/.well-known/atproto-did", most = 2_000) }?.takeIf { it.ok }?.body?.decodeToString()?.trim()?.takeIf(::isDid)
    } catch (e: IOException) { null }

    /** The server someone's records are on. Asked once while the app runs. */
    suspend fun server(did: String): String = home(did).server

    fun forget(did: String) { homes.remove(did) }

    private suspend fun home(did: String): Home = homes[did] ?: run {
        val page = when {
            did.startsWith("did:plc:") -> "${hosts.plc}/$did"
            did.startsWith("did:web:") -> hosts.origin("https://" + did.removePrefix("did:web:"))?.let { "$it/.well-known/did.json" }
            else -> null
        } ?: throw AtpException(0, "UnknownAccount", "No way to look up $did")
        val doc = ask(page, most = 200_000).orThrow().json
        if (doc.text("id") != did) throw AtpException(0, "UnknownAccount", "The answer is about someone else")
        val server = doc.all("service").find { (it.text("id") == "#atproto_pds" || it.text("id") == "$did#atproto_pds") && it.text("type") == "AtprotoPersonalDataServer" }?.text("serviceEndpoint")
        val names = (doc["alsoKnownAs"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.filter { it.startsWith("at://") }.map { it.removePrefix("at://").lowercase() }
        Home(hosts.origin(server) ?: throw AtpException(0, "UnknownAccount", "This account has no server"), names).also { homes[did] = it }
    }

    /** Names and pictures, 25 at a time. Whoever has no Bluesky profile is left out. */
    suspend fun people(dids: Collection<String>, now: Long): List<Person> = dids.distinct().chunked(25).flatMap { some ->
        ask("${hosts.book}/xrpc/app.bsky.actor.getProfiles?" + query(some.map { "actors" to it })).orThrow().json.all("profiles").mapNotNull { personOf(it, now) }
    }

    suspend fun search(words: String, now: Long): List<Person> =
        ask("${hosts.book}/xrpc/app.bsky.actor.searchActorsTypeahead?" + query(listOf("q" to words.trim().removePrefix("@"), "limit" to "12"))).orThrow().json.all("actors").mapNotNull { personOf(it, now) }

    /** Everyone [did] follows on Bluesky, up to 2000. */
    suspend fun follows(did: String): List<Person> {
        val all = mutableListOf<Person>()
        var cursor: String? = null
        repeat(20) {
            val page = ask("${hosts.book}/xrpc/app.bsky.graph.getFollows?" + query(listOfNotNull("actor" to did, "limit" to "100", cursor?.let { "cursor" to it }))).orThrow().json
            all += page.all("follows").mapNotNull { personOf(it, 0) }
            cursor = page.text("cursor") ?: return all
        }
        return all
    }

    /** Everyone who keeps records of [collection], or null when no relay answers. */
    suspend fun keepers(collection: String): Set<String>? {
        for (relay in hosts.relays) try {
            val all = LinkedHashSet<String>()
            var cursor: String? = null
            for (page in 0 until 10) {
                val answer = ask("$relay/xrpc/com.atproto.sync.listReposByCollection?" + query(listOfNotNull("collection" to collection, "limit" to "1000", cursor?.let { "cursor" to it }))).orThrow().json
                all += answer.all("repos").mapNotNull { it.text("did")?.takeIf(::isDid) }
                cursor = answer.text("cursor") ?: break
            }
            return all
        } catch (e: IOException) { continue }
        return null
    }

    /** Records of kind [collection] whose field [path] points at [subject]: who wrote each and its key. Null when nobody answers. */
    suspend fun pointers(subject: String, collection: String, path: String, most: Int = 100, cursor: String? = null): Links? = try {
        val answer = ask("${hosts.links}/xrpc/blue.microcosm.links.getBacklinks?" + query(listOfNotNull("subject" to subject, "source" to "$collection:$path", "limit" to "$most", cursor?.let { "cursor" to it }))).orThrow().json
        Links(answer.number("total")?.toInt() ?: 0, answer.all("records").mapNotNull { r -> r.text("did")?.takeIf(::isDid)?.let { did -> r.text("rkey")?.let { did to it } } }, answer.text("cursor"))
    } catch (e: IOException) { null }

    /** Every rating of a game: how many people gave each score. Null when the index is away. Up to five hundred are counted by person, so nobody counts twice, and beyond that those who did are taken off again. */
    suspend fun scores(game: String, collection: String): Map<Int, Int>? = tally(game, "$collection:about", "scored", ::scoreIn)

    /** How many of the others voted for each game of a vote. [me] is left out, and so is their own vote, [mine], where only sums are to be had. */
    suspend fun votes(post: String, collection: String, me: String?, mine: Int?): Map<Int, Int>? = tally(post, "$collection:subject.uri", "choice", ::choiceIn, me, mine)

    /** How a game felt. Only what each person said last counts, and nobody counts twice. */
    suspend fun feels(game: String, collection: String): Felt? = try {
        val some = mutableListOf<Triple<String, String, String>>()
        var on: String? = null
        for (page in 0 until 5) {
            val json = ask("${hosts.links}/xrpc/blue.microcosm.links.getManyToMany?" + query(listOf("subject" to game, "source" to "$collection:about", "pathToOther" to "feels[]", "limit" to "100") + listOfNotNull(on?.let { "cursor" to it }))).orThrow().json
            json.all("items").forEach { r -> val by = r["linkRecord"].obj(); by?.text("did")?.let { did -> feelIn(r.text("otherSubject").orEmpty())?.let { some += Triple(did, by.text("rkey").orEmpty(), it) } } }
            on = json.text("cursor") ?: break
        }
        val each = some.groupBy { it.first }.values.map { all -> all.maxOf { it.second }.let { last -> all.filter { it.second == last }.map { it.third }.toSet() } }
        Felt(each.size, each.flatten().groupingBy { it }.eachCount())
    } catch (e: IOException) { null }

    private suspend fun tally(subject: String, source: String, path: String, read: (String) -> Int?, me: String? = null, mine: Int? = null): Map<Int, Int>? = try {
        val asked = listOf("subject" to subject, "source" to source, "pathToOther" to path, "limit" to "100")
        val some = mutableListOf<kotlinx.serialization.json.JsonObject>()
        var on: String? = null
        for (page in 0 until 5) { val json = ask("${hosts.links}/xrpc/blue.microcosm.links.getManyToMany?" + query(asked + listOfNotNull(on?.let { "cursor" to it }))).orThrow().json; some += json.all("items"); on = json.text("cursor"); if (on == null) break }
        val each = some
            .mapNotNull { r -> val by = r["linkRecord"].obj(); by?.text("did")?.takeIf { it != me }?.let { did -> read(r.text("otherSubject").orEmpty())?.let { Triple(did, by.text("rkey").orEmpty(), it) } } }
            // Keys go up with time, so the last word of each person counts.
            .groupBy { it.first }.values
        // Of the sums, what the people read so far gave beside their last word is taken off, or one account could count once for every score.
        if (on == null) each.map { all -> all.maxBy { it.second }.third }.groupingBy { it }.eachCount()
        else each.flatMap { all -> all.map { it.third }.toSet() - all.maxBy { it.second }.third }.groupingBy { it }.eachCount().let { twice -> ask("${hosts.links}/xrpc/blue.microcosm.links.getManyToManyCounts?" + query(asked)).orThrow().json.all("counts_by_other_subject")
            .mapNotNull { c -> read(c.text("subject").orEmpty())?.let { s -> s to ((c.number("distinct") ?: 0) - (if (s == mine) 1 else 0) - (twice[s] ?: 0)).coerceIn(0, 10_000_000).toInt() } }.filter { it.second > 0 }.toMap() }
    } catch (e: IOException) { null }

    private fun personOf(it: kotlinx.serialization.json.JsonObject, now: Long): Person? {
        val did = it.text("did")?.takeIf(::isDid) ?: return null
        // Pictures come only from Bluesky's own shelf, whatever a profile says.
        val picture = it.text("avatar")?.takeIf { a -> a.startsWith("https://cdn.bsky.app/") }
        return Person(did, it.text("handle").orEmpty().takeIf { h -> h != "handle.invalid" }.orEmpty().take(253), tidy(it.text("displayName"), 64), tidy(it.text("description"), 300, lines = true), picture, now, it.all("labels").any { l -> l.text("val") in FLAGS && l["neg"].toString() != "true" })
    }

    companion object {
        private val FLAGS = setOf("!hide", "!takedown", "!warn", "!suspend", "spam", "impersonation", "threat", "intolerant", "porn", "sexual", "nudity", "graphic-media")
        private val HANDLE = Regex("""([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]([a-z0-9-]{0,61}[a-z0-9])?""")
        private val DID = Regex("""did:(plc:[a-z2-7]{24}|web:[a-zA-Z0-9.-]{1,200})""")
        fun isDid(text: String) = DID.matches(text)

        /** What people type or paste: "@Robin", "robin.bsky.social" or the address of a profile. */
        fun clean(typed: String): String {
            // Keyboards and messengers like to slip in marks nobody sees.
            val name = typed.filter { it.code in 33..126 }.substringAfter("/profile/").substringBefore("/").substringBefore("?").removePrefix("@")
            if (name.startsWith("did:")) return name
            return name.lowercase().trimEnd('.').let { if (it.isNotEmpty() && '.' !in it) "$it.bsky.social" else it }
        }
    }
}

/** What points at something, newest first, and where the next page starts. */
class Links(val total: Int, val from: List<Pair<String, String>>, val more: String? = null) {
    /** How many people that is. Beyond one page there is only the sum, in which someone can count more than once. */
    val people: Int get() = if (more == null) from.distinctBy { it.first }.size else total
}

/** Text by someone else, without what could upset a screen: no odd marks, no tower of lines, no more than fits. */
internal fun tidy(text: String?, most: Int, lines: Boolean = false): String {
    val calm = text.orEmpty().filter { (it == '\n' && lines) || !(it.isISOControl() || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' || it == '\u200E' || it == '\u200F') }
        .replace(Regex("""\n{3,}"""), "\n\n").trim()
    if (calm.length <= most) return calm
    // Not through the middle of an emoji.
    return calm.take(if (calm[most - 1].isHighSurrogate()) most - 1 else most).trimEnd() + "\u2026"
}
