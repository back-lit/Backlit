package app.backlit.social

/** What others did about something of the user's. */
enum class What { LIKED_POST, LIKED_COMMENT, COMMENTED, ANSWERED, FOLLOWED }

/** One line of the list behind the bell. Likes of the same thing are one line. [found] is when this phone first saw the latest of it, 0 for what was there before. */
class Happening(val what: What, val by: List<String>, val post: Post?, val reply: Reply?, val at: Long, val found: Long) {
    val key get() = "$what ${reply?.uri ?: post?.uri ?: by.first()}"
    /** Where the share it is about can be found, also when it is not on this phone. */
    val about: String? get() = post?.uri ?: reply?.subject
}

private class Deed(val key: String, val what: What, val by: String, val post: Post? = null, val reply: Reply? = null, val at: Long = 0)

/** Everything others did that concerns the user, worked out from what was read anyway. */
private fun deeds(k: Known): List<Deed> {
    val me = k.me ?: return emptyList()
    val posts = k.posts[me].orEmpty().associateBy { it.uri }
    val standing = k.standing()
    val said = standing.filter { it.by == me }.associateBy { it.uri }
    fun other(did: String) = did != me && !k.hidden(did)
    return k.likes.filter { other(it.by) }.mapNotNull { like ->
        posts[like.subject]?.let { Deed(like.uri, What.LIKED_POST, like.by, it) } ?: said[like.subject]?.let { Deed(like.uri, What.LIKED_COMMENT, like.by, reply = it) }
    } + standing.filter { other(it.by) }.mapNotNull { reply ->
        if (reply.parent in said) Deed(reply.uri, What.ANSWERED, reply.by, posts[reply.subject], reply, reply.at) else posts[reply.subject]?.let { Deed(reply.uri, What.COMMENTED, reply.by, it, reply, reply.at) }
    } + k.followers.filter(::other).map { Deed("follow $it", What.FOLLOWED, it) }
}

internal fun happenings(k: Known): List<Happening> {
    val seen = k.noticed.orEmpty()
    return deeds(k).groupBy { d -> if (d.what == What.LIKED_POST || d.what == What.LIKED_COMMENT) "${d.what} ${d.post?.uri ?: d.reply?.uri}" else d.key }.values.map { all ->
        // Nobody writes down when a like was given, so it counts from when it was seen.
        val sorted = all.sortedByDescending { seen[it.key] ?: 0 }
        val first = sorted.first()
        val found = seen[first.key] ?: 0
        Happening(first.what, sorted.map { it.by }.distinct(), first.post, first.reply, if (first.at > 0) first.at else found, found)
    }.sortedByDescending { it.at }.take(MOST_ACTIVITY)
}

/** Whoever liked something of the user's, so that their name can be learned. */
internal fun Known.activityBy(): List<String> = deeds(this).map { it.by }.distinct().take(200)

/** Remembers when each thing was first seen. With [begin] the counting starts, and all there is by then is old. Something taken back and done again is not news twice. */
internal fun Known.noted(now: Long, begin: Boolean = false): Known {
    val was = noticed ?: return if (!begin || me == null) this else copy(noticed = deeds(this).associate { it.key to 0L }, lookedAt = now)
    val all = deeds(this).map { it.key }
    val fresh = all.filter { it !in was }
    if (fresh.isEmpty()) return this
    val both = was + fresh.associateWith { now }
    return copy(noticed = if (both.size <= 2000) both else both.filterKeys(all.toHashSet()::contains))
}

private const val MOST_ACTIVITY = 60

/** Who wrote a public share and its key, or null for anything that is not one. */
internal fun shareAt(uri: String, kind: String): Pair<String, String>? {
    val parts = uri.removePrefix("at://").split("/")
    return if (uri.startsWith("at://") && parts.size == 3 && AddressBook.isDid(parts[0]) && parts[1] == kind && isKey(parts[2])) parts[0] to parts[2] else null
}

private val KEY = Regex("""[A-Za-z0-9._:~-]{1,512}""")
private fun isKey(text: String) = KEY.matches(text) && text != "." && text != ".."

/**
 * Links to a share or a person. They lead to the app's own page on the web, which opens Backlit where it is installed and shows the share to everyone else.
 * Whoever wrote a link, it can only ever open one of these two.
 */
class Way(val person: String?, val post: String?) {
    companion object {
        fun to(home: String, post: Post): String? = if (home.isEmpty() || post.friends) null else "$home/?post=${post.by}/${post.key}"
        fun to(home: String, person: String): String? = if (home.isEmpty()) null else "$home/?person=$person"

        /** [query] is the end of the address, after its question mark. */
        fun read(query: String?, kind: String): Way? {
            val asked = query.orEmpty().split("&").filter { "=" in it }.associate { it.substringBefore("=") to runCatching { java.net.URLDecoder.decode(it.substringAfter("="), "UTF-8") }.getOrDefault("") }
            asked["post"]?.let { return shareAt("at://" + it.substringBefore("/") + "/$kind/" + it.substringAfter("/", ""), kind)?.let { (did, key) -> Way(null, "at://$did/$kind/$key") } }
            return asked["person"]?.takeIf(AddressBook::isDid)?.let { Way(it, null) }
        }
    }
}
