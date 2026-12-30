package app.backlit.social

import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** How the app names itself to Bluesky, and what its records are called. */
data class Client(
    /** The address of the page that describes the app, or empty while there is none. */
    val page: String,
) {
    /** "io.github.name" for a page on name.github.io, which is also where Bluesky sends people back to. */
    private val owner = page.removePrefix("https://").substringBefore("/").split(".").reversed().joinToString(".")
    val hosted get() = page.isNotEmpty()
    /** Every record of the app starts with this. Without a page nobody owns a name, so the one reserved for trying things is used. */
    val root = if (hosted) "$owner.backlit" else "test.backlit"
    val scheme = if (hosted) owner else "app.backlit"

    val profile = "$root.profile"
    val share = "$root.share"
    val follow = "$root.follow"
    val like = "$root.like"
    val reply = "$root.reply"
    val friends = "$root.friends"
    /** The user's own library, in a place only they can read. */
    val library = "$root.library"
    val game = "$root.game"
    val extras = "$root.extras"
    val kinds get() = listOf(profile, share, follow, like, reply)

    private val base get() = "atproto " + kinds.joinToString(" ") { "repo:$it" } + " repo:$POST?action=create&action=delete blob:image/* rpc:com.atproto.moderation.createReport?aud=*"
    private val space get() = " space:$friends?authority=*&collection=$share&collection=$like&collection=$reply&manage=create&manage=update&manage=delete" +
        " space:$library?collection=$game&collection=$extras&manage=create&manage=update&manage=delete"
    fun scope(withFriends: Boolean) = if (withFriends) base + space else base

    fun id(withFriends: Boolean) = if (hosted) page else "http://localhost?" + query(listOf("redirect_uri" to "http://127.0.0.1$BACK", "scope" to scope(withFriends)))

    companion object {
        const val POST = "app.bsky.feed.post"
        const val BACK = "/back"
    }
}

/** What is kept between two visits. Never in a backup, and never on another phone. */
@Serializable
data class Session(
    val did: String, val server: String, val issuer: String, val tokens: String, val revoke: String? = null, val client: String,
    val key: String, val access: String, val refresh: String, val until: Long, val scope: String,
)

/** A sign-in that is waiting for the browser. */
@Serializable
data class Pending(
    val did: String?, val server: String?, val issuer: String, val tokens: String, val revoke: String?, val client: String, val redirect: String,
    val key: String, val state: String, val secret: String, val at: Long,
)

enum class SignInProblem { NO_SUCH_HANDLE, OFFLINE, REFUSED, CANCELLED, STALE }

class SignInException(val problem: SignInProblem, cause: Throwable? = null) : Exception(problem.name, cause)

/** The conversation with a Bluesky server about who this is. The password is only ever typed in the browser. */
class SignIn(private val hosts: Hosts, private val book: AddressBook, val client: Client, private val now: () -> Long = System::currentTimeMillis) {
    private val nonces = ConcurrentHashMap<String, String>()
    @Volatile private var skew = 0L

    private class Server(val issuer: String, val authorize: String, val tokens: String, val push: String, val revoke: String?, val creates: Boolean)

    /** Prepares a sign-in and returns the page to open. Without a [handle] it leads to a new account. [redirect] is where the browser goes afterwards. */
    suspend fun start(handle: String?, redirect: String): Pair<String, Pending> = guarded {
        val did = handle?.let { book.find(it) ?: throw SignInException(SignInProblem.NO_SUCH_HANDLE) }
        val server = did?.let { book.server(it) }
        val at = ask((server ?: hosts.home) + "/.well-known/oauth-protected-resource").let { answer ->
            if (answer.ok) (answer.json["authorization_servers"] as? JsonArray)?.firstOrNull().let { (it as? JsonPrimitive)?.contentOrNull } else null
        }
        val door = door(hosts.origin(at) ?: server ?: hosts.home)
        val (name, key) = SigningKey.kept()
        val state = randomText(18)
        val secret = randomText(48)
        suspend fun push(friends: Boolean) = form(door.push, key, buildMap {
            put("client_id", client.id(friends)); put("response_type", "code"); put("redirect_uri", redirect); put("scope", client.scope(friends)); put("state", state)
            put("code_challenge", sha256(secret.toByteArray()).url64()); put("code_challenge_method", "S256")
            if (handle != null) put("login_hint", AddressBook.clean(handle)) else if (door.creates) put("prompt", "create")
        })
        // An older server does not know friends-only shares yet. The rest works there too.
        var friends = true
        val pushed = push(true).let { first -> if (!first.ok && first.json.text("error") == "invalid_scope") { friends = false; push(false) } else first }.orThrow().json
        val request = pushed.text("request_uri") ?: throw SignInException(SignInProblem.REFUSED)
        door.authorize + "?" + query(listOf("client_id" to client.id(friends), "request_uri" to request)) to
            Pending(did, server, door.issuer, door.tokens, door.revoke, client.id(friends), redirect, name, state, secret, now())
    }

    /** Turns what the browser came back with into a session. */
    suspend fun finish(pending: Pending, back: Map<String, String>): Session = guarded {
        if (back["state"] != pending.state || back["iss"] != pending.issuer) throw SignInException(SignInProblem.STALE)
        if (back["error"] != null) throw SignInException(if (back["error"] == "access_denied") SignInProblem.CANCELLED else SignInProblem.REFUSED)
        val code = back["code"] ?: throw SignInException(SignInProblem.STALE)
        val key = SigningKey.find(pending.key) ?: throw SignInException(SignInProblem.STALE)
        val answer = form(pending.tokens, key, mapOf("grant_type" to "authorization_code", "code" to code, "redirect_uri" to pending.redirect, "client_id" to pending.client, "code_verifier" to pending.secret)).orThrow().json
        val did = answer.text("sub")?.takeIf(AddressBook::isDid) ?: throw SignInException(SignInProblem.REFUSED)
        if (pending.did != null && did != pending.did) throw SignInException(SignInProblem.REFUSED)
        // Any server could claim to speak for anyone, so the account's own server has to name this one.
        book.forget(did)
        val server = book.server(did)
        val named = ask("$server/.well-known/oauth-protected-resource").orThrow().json["authorization_servers"].let { (it as? JsonArray)?.firstOrNull() }.let { (it as? JsonPrimitive)?.contentOrNull }
        if (hosts.origin(named) != pending.issuer) throw SignInException(SignInProblem.REFUSED)
        session(answer, did, server, pending.issuer, pending.tokens, pending.revoke, pending.client, pending.key) ?: throw SignInException(SignInProblem.REFUSED)
    }

    /** New tokens for old. Null when the server wants the person to sign in again. */
    suspend fun renew(old: Session): Session? {
        val key = SigningKey.find(old.key) ?: return null
        val answer = form(old.tokens, key, mapOf("grant_type" to "refresh_token", "refresh_token" to old.refresh, "client_id" to old.client))
        if (answer.status in 400..401 && answer.json.text("error") in setOf("invalid_grant", "invalid_client", "unauthorized_client", "access_denied")) return null
        val json = answer.orThrow().json
        if (json.text("sub") != old.did) return null
        return session(json, old.did, old.server, old.issuer, old.tokens, old.revoke, old.client, old.key)
    }

    /** Tells the server that the sign-in is over. If it cannot be reached, the tokens end by themselves. */
    suspend fun end(session: Session) {
        val key = SigningKey.find(session.key)
        if (key != null && session.revoke != null) try { form(session.revoke, key, mapOf("token" to session.refresh, "client_id" to session.client)) } catch (e: IOException) { }
        SigningKey.drop(session.key)
    }

    private fun session(json: JsonObject, did: String, server: String, issuer: String, tokens: String, revoke: String?, client: String, key: String): Session? {
        val access = json.text("access_token") ?: return null
        val refresh = json.text("refresh_token") ?: return null
        val scope = json.text("scope").orEmpty()
        if ("atproto" !in scope.split(" ") || !json.text("token_type").equals("DPoP", ignoreCase = true)) return null
        return Session(did, server, issuer, tokens, revoke, client, key, access, refresh, now() + (json.number("expires_in") ?: 300) * 1000, scope)
    }

    private suspend fun door(origin: String): Server {
        val json = ask("$origin/.well-known/oauth-authorization-server").orThrow().json
        fun place(key: String) = json.text(key)?.takeIf { hosts.origin(it) != null }
        if (json.text("issuer") != origin) throw SignInException(SignInProblem.REFUSED)
        return Server(
            origin, place("authorization_endpoint") ?: throw SignInException(SignInProblem.REFUSED), place("token_endpoint") ?: throw SignInException(SignInProblem.REFUSED),
            place("pushed_authorization_request_endpoint") ?: throw SignInException(SignInProblem.REFUSED), place("revocation_endpoint"),
            (json["prompt_values_supported"] as? JsonArray).orEmpty().any { (it as? JsonPrimitive)?.contentOrNull == "create" },
        )
    }

    private suspend fun form(url: String, key: SigningKey, fields: Map<String, String>): Answer = proven(url, "POST", key, null, emptyMap(), Body.form(fields))

    /** A request with its proof. The server may first want its own number in it, so it is sent twice at most. */
    internal suspend fun proven(url: String, method: String, key: SigningKey, token: String?, headers: Map<String, String>, body: Body?, most: Int = 3_000_000): Answer {
        val origin = url.split("/").take(3).joinToString("/")
        repeat(2) { turn ->
            val used = nonces[origin]
            val early = skew
            val answer = ask(url, headers + buildMap { put("DPoP", key.proof(method, url, used, token, now() + early)); if (token != null) put("Authorization", "DPoP $token") }, body, most, method)
            answer.header("dpop-nonce")?.let { nonces[origin] = it }
            // A proof carries the time, and a phone's clock may be wrong. The server's own counts.
            answer.header("date")?.let { day -> try { ZonedDateTime.parse(day, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() - now() } catch (e: DateTimeParseException) { null } }?.let { off -> skew = if (abs(off) > 5_000) off else 0 }
            val wants = answer.status in 400..401 && listOf(answer.json.text("error").orEmpty(), answer.header("www-authenticate").orEmpty()).any { "use_dpop_nonce" in it || "invalid_dpop_proof" in it }
            if (!wants || turn == 1 || nonces[origin] == used && skew == early) return answer
        }
        error("unreachable")
    }

    private suspend fun <T> guarded(block: suspend () -> T): T = try { block() } catch (e: AtpException) {
        throw SignInException(if (e.status >= 500) SignInProblem.OFFLINE else SignInProblem.REFUSED, e)
    } catch (e: IOException) { throw SignInException(SignInProblem.OFFLINE, e) }
}

/** The user's own server, asked as the user. Renews the sign-in when it runs out. */
class Account(private val signIn: SignIn, private val load: () -> Session?, private val save: (Session?) -> Unit, private val now: () -> Long = System::currentTimeMillis) {
    private val turn = Mutex()

    /** One renewal at a time: a refresh token works once, and using it twice ends the sign-in. */
    private suspend fun session(stale: String? = null): Session = turn.withLock {
        val held = load() ?: throw AtpException(401, ENDED, "Signed out")
        if (held.access != stale && held.until > now() + 60_000) return held
        // Once the server has given out the next token, it has to be written down, or this sign-in is lost.
        val fresh = withContext(NonCancellable) { signIn.renew(held).also { if (it == null) SigningKey.drop(held.key); save(it) } }
        fresh ?: throw AtpException(401, ENDED, "The sign-in has ended")
    }

    internal suspend fun call(name: String, params: List<Pair<String, String>> = emptyList(), body: Body? = null, headers: Map<String, String> = emptyMap(), post: Boolean = body != null, most: Int = 3_000_000): Answer {
        suspend fun go(s: Session): Answer {
            val key = SigningKey.find(s.key) ?: throw AtpException(401, ENDED, "The key is gone")
            return signIn.proven("${s.server}/xrpc/$name" + if (params.isEmpty()) "" else "?" + query(params), if (post) "POST" else "GET", key, s.access, headers, body, most)
        }
        val first = session()
        val answer = go(first)
        if (answer.status != 401 || answer.json.text("error") !in setOf("invalid_token", "ExpiredToken")) return answer.orThrow()
        return go(session(first.access)).orThrow()
    }

    companion object { const val ENDED = "SignInEnded" }
}
