package app.backlit.data

import android.util.JsonReader
import android.util.JsonToken
import java.io.IOException
import java.io.Reader
import java.io.StringWriter
import java.io.Writer
import app.backlit.social.Choices
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The export file: the whole library and what the user chose about people on Bluesky, never a key and never a sign-in.
 * It is written and read one game at a time, because pictures would not all fit in a phone's memory at once.
 */
class Backup(private val library: Library, private val covers: Covers, private val accounts: suspend () -> List<Choices> = { emptyList() }, private val remember: suspend (List<Choices>) -> Unit = {}, private val goals: suspend () -> Map<Int, Int> = { emptyMap() }, private val setGoals: suspend (Map<Int, Int>) -> Unit = {}, private val apart: suspend (suspend () -> Unit) -> Unit = { it() }) {
    @Serializable
    private data class ExportedGame(
        val game: Game,
        val playthroughs: List<ExportedPlaythrough>,
        val steps: List<Step> = emptyList(),
        val awards: List<Award> = emptyList(),
        val opinions: List<Opinion> = emptyList(),
    )

    @Serializable
    private data class ExportedPlaythrough(val playthrough: Playthrough, val sessions: List<Session>)

    /** The pictures of one game as files on this phone. [photos] are those of its sessions, by the name they had. */
    private class Pictures(var cover: String? = null, var icon: String? = null, val photos: MutableMap<String, String> = mutableMapOf())

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    suspend fun write(): String = StringWriter().also { write(it) }.toString()

    suspend fun write(to: Writer) {
        to.write("{\"format\":3,\"goals\":${json.encodeToString(goals())},\"challenges\":${json.encodeToString(library.allChallenges())},\"volumes\":${json.encodeToString(library.allVolumes())},\"smartLists\":${json.encodeToString(library.allSmartLists())},\"accounts\":${json.encodeToString(accounts())},\"games\":[")
        library.all().forEachIndexed { i, entry ->
            to.write(if (i == 0) "\n" else ",\n")
            to.write(json.encodeToString(ExportedGame(entry.game, entry.playthroughs.map { ExportedPlaythrough(it.playthrough, it.sessions) }, steps = entry.steps, awards = entry.awards, opinions = entry.opinions)).removeSuffix("}"))
            // The pictures follow one by one. Letters, digits, + / and = need no care in JSON.
            fun picture(name: String?) { if (name == null || !covers.has(name)) to.write("null") else { to.write("\""); covers.toBase64(name, to); to.write("\"") } }
            to.write(",\"coverImage\":"); picture(entry.game.coverFile)
            to.write(",\"iconImage\":"); picture(entry.game.iconFile)
            to.write(",\"photos\":{")
            entry.photoFiles.filter(covers::has).distinct().forEachIndexed { n, name -> if (n > 0) to.write(","); to.write(json.encodeToString(name)); to.write(":"); picture(name) }
            to.write("}}")
        }
        to.write("\n]}\n")
        to.flush()
    }

    suspend fun read(text: String): Int? = read(text.reader())

    /** Replaces the library. Returns how many games were read, or null when the file is not ours. */
    suspend fun read(from: Reader): Int? = open(from)?.let { take(it); it.entries.size }

    /** What is in a file, before any of it is taken over. */
    class Found(val entries: List<GameEntry>, val challenges: List<Challenge>, val volumes: List<Volume>, val lists: List<SmartList>, val people: List<Choices>, val goals: Map<Int, Int>) {
        val lastPlayed: Long? = entries.mapNotNull { it.lastPlayedOn }.maxOrNull()
    }

    /** Puts it in the place of the library. The way back brings all of that again, as the pictures stay for a day. */
    suspend fun take(found: Found): suspend () -> Unit {
        val before = Found(library.all(), library.allChallenges(), library.allVolumes(), library.allSmartLists(), emptyList(), goals())
        apart { library.replaceAll(found.entries, found.challenges, found.volumes, found.lists) }
        remember(found.people)
        if (found.goals.isNotEmpty()) setGoals(found.goals)
        return { apart { library.replaceAll(before.entries, before.challenges, before.volumes, before.lists) }; if (found.goals.isNotEmpty()) setGoals(before.goals) }
    }

    /** Null when the file is not ours. */
    fun open(from: Reader): Found? {
        var goals = emptyMap<Int, Int>()
        val entries = mutableListOf<GameEntry>()
        var challenges = emptyList<Challenge>()
        var volumes = emptyList<Volume>()
        var lists = emptyList<SmartList>()
        var people = emptyList<Choices>()
        var ours = false
        try {
            val file = JsonReader(from)
            file.beginObject()
            while (file.hasNext()) when (file.nextName()) {
                "format" -> if (file.nextInt() !in 1..3) return null
                "games" -> {
                    ours = true
                    file.beginArray()
                    while (file.hasNext()) entries += entry(file)
                    file.endArray()
                }
                "challenges" -> challenges = json.decodeFromJsonElement(element(file))
                "volumes" -> volumes = json.decodeFromJsonElement(element(file))
                "smartLists" -> lists = json.decodeFromJsonElement(element(file))
                "goals" -> goals = try { json.decodeFromJsonElement(element(file)) } catch (e: SerializationException) { emptyMap() }
                "accounts" -> people = try { json.decodeFromJsonElement(element(file)) } catch (e: SerializationException) { emptyList() }
                else -> file.skipValue()
            }
            file.endObject()
        } catch (e: IOException) {
            return null
        } catch (e: IllegalStateException) {
            return null // Something other than what belongs there.
        } catch (e: SerializationException) {
            return null
        } catch (e: IllegalArgumentException) {
            return null
        }
        if (!ours) return null
        return Found(entries, challenges, volumes, lists, people, goals)
    }

    /** Each picture goes straight into its file, so a game with many of them needs no more memory than one. */
    private fun entry(from: JsonReader): GameEntry {
        val pictures = Pictures()
        fun picture() = if (from.peek() == JsonToken.NULL) { from.nextNull(); null } else covers.fromBase64(from.nextString())
        from.beginObject()
        val rest = buildMap { while (from.hasNext()) when (val name = from.nextName()) {
            "coverImage" -> pictures.cover = picture()
            "iconImage" -> pictures.icon = picture()
            "photos" -> { from.beginObject(); while (from.hasNext()) { val of = from.nextName(); picture()?.let { pictures.photos[of] = it } }; from.endObject() }
            else -> put(name, element(from))
        } }
        from.endObject()
        return entry(json.decodeFromJsonElement<ExportedGame>(inTenths(JsonObject(rest))), pictures)
    }

    private fun entry(item: ExportedGame, pictures: Pictures): GameEntry {
        val photos = pictures.photos
        return GameEntry(
            game = item.game.copy(coverFile = pictures.cover, iconFile = pictures.icon),
            playthroughs = item.playthroughs.map { p ->
                PlaythroughWithSessions(p.playthrough, p.sessions.map { s ->
                    // Files from before 2.3 name who counted the time in the note.
                    val counted = s.source.isEmpty() && s.note in AUTOMATIC
                    s.copy(photos = s.photoFiles.mapNotNull(photos::get).joinToString("\n"), source = if (counted) s.note else s.source, note = if (counted) "" else s.note)
                })
            },
            steps = item.steps, awards = item.awards, opinions = item.opinions,
        )
    }

    /** Files from before 1.5 hold scores in half points. */
    private fun inTenths(item: JsonElement): JsonElement {
        val game = item.jsonObject["game"]?.jsonObject ?: return item
        val half = game["halfPoints"]?.jsonPrimitive?.intOrNull ?: return item
        return JsonObject(item.jsonObject + ("game" to JsonObject(game + ("tenths" to JsonPrimitive(half * 5)))))
    }

    private fun element(from: JsonReader): JsonElement = when (from.peek()) {
        JsonToken.BEGIN_OBJECT -> {
            from.beginObject()
            val fields = buildMap { while (from.hasNext()) put(from.nextName(), element(from)) }
            from.endObject()
            JsonObject(fields)
        }
        JsonToken.BEGIN_ARRAY -> {
            from.beginArray()
            val items = buildList { while (from.hasNext()) add(element(from)) }
            from.endArray()
            JsonArray(items)
        }
        JsonToken.NULL -> { from.nextNull(); JsonNull }
        JsonToken.BOOLEAN -> JsonPrimitive(from.nextBoolean())
        JsonToken.NUMBER -> from.nextString().let { it.toLongOrNull()?.let(::JsonPrimitive) ?: JsonPrimitive(it.toDouble()) }
        else -> JsonPrimitive(from.nextString())
    }
}
