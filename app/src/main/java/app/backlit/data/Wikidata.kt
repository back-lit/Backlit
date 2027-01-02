package app.backlit.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Finds games that no shop on a computer or phone sells. Needs no key. It answers only so many questions a minute, so each search is two and is asked once. */
class Wikidata(private val baseUrl: String = "https://www.wikidata.org/w/api.php") {
    @Serializable private data class Reply(val query: Hits? = null)
    @Serializable private data class Hits(val search: List<Hit> = emptyList())
    @Serializable private data class Hit(val title: String = "")
    @Serializable private data class Things(val entities: Map<String, Thing> = emptyMap())
    @Serializable private data class Thing(val labels: Map<String, Word> = emptyMap(), val claims: Map<String, List<Claim>> = emptyMap(), val sitelinks: Map<String, Link> = emptyMap())
    @Serializable private data class Word(val value: String = "")
    @Serializable private data class Link(val title: String = "")
    @Serializable private data class Claim(val mainsnak: Snak = Snak(), val rank: String = "")
    @Serializable private data class Snak(val datavalue: Value? = null)
    @Serializable private data class Value(val value: JsonElement? = null)

    private val known = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, List<Match>>() { override fun removeEldestEntry(eldest: Map.Entry<String, List<Match>>) = size > 50 })

    /** Games whose titles begin with the words of [title]. Throws an IOException when nobody answers. */
    suspend fun search(title: String): List<Match> {
        val words = title.replace(Regex("[^\\p{L}\\p{N}' ]+"), " ").trim()
        if (words.isEmpty()) return emptyList()
        known[words.lowercase()]?.let { return it }
        val begun = if (Regex("[\\p{L}\\p{N}]{2}$").containsMatchIn(words)) "*" else ""
        val ids = parse<Reply>(lookup("$baseUrl?action=query&format=json&list=search&srlimit=12&srsearch=${"$words$begun haswbstatement:$KINDS".encoded()}")).query?.search.orEmpty().map { it.title }.filter { Regex("Q\\d+").matches(it) }
        val things = if (ids.isEmpty()) emptyMap() else
            parse<Things>(lookup("$baseUrl?action=wbgetentities&format=json&props=labels%7Cclaims%7Csitelinks&sitefilter=enwiki&languages=en%7Cmul&ids=${ids.joinToString("|").encoded()}")).entities
        return ids.mapNotNull { things[it] }.mapNotNull(::read).also { known[words.lowercase()] = it }
    }

    /** When a game came out, who made it and who put it out, by the number of its entry. */
    suspend fun facts(id: String): Facts {
        val thing = parse<Things>(lookup("$baseUrl?action=wbgetentities&format=json&props=claims&ids=${id.encoded()}")).entities[id] ?: return Facts()
        fun numbers(what: String) = thing.all(what).mapNotNull { ((it as? JsonObject)?.get("id") as? JsonPrimitive)?.contentOrNull }.take(2)
        val studio = numbers("P178"); val publisher = numbers("P123"); val kinds = numbers("P136")
        val names = (studio + publisher + kinds).distinct().let { ids ->
            if (ids.isEmpty()) emptyMap() else parse<Things>(lookup("$baseUrl?action=wbgetentities&format=json&props=labels&languages=en%7Cmul&ids=${ids.joinToString("|").encoded()}")).entities.mapValues { (_, it) -> (it.labels["en"] ?: it.labels["mul"])?.value.orEmpty().trim().take(80) }
        }
        fun named(ids: List<String>) = ids.mapNotNull { names[it]?.ifEmpty { null } }
        return Facts(thing.firstDay, thing.firstYear, named(studio).joinToString(", "), named(publisher).joinToString(", "), named(kinds).map { genre(it.replace(Regex(" (video )?game$"), "").replaceFirstChar(Char::uppercase)) }.distinct().joinToString(", "))
    }

    class Facts(val releasedOn: Long? = null, val year: Int? = null, val developer: String = "", val publisher: String = "", val genres: String = "")

    /** A day is only a day when it says so: 11 is a day, 9 is a year. */
    private val Thing.firstDay: Long? get() = all("P577").mapNotNull { it as? JsonObject }.filter { (it["precision"] as? JsonPrimitive)?.contentOrNull == "11" }.mapNotNull { day -> (day["time"] as? JsonPrimitive)?.contentOrNull?.drop(1)?.take(10)?.let { try { java.time.LocalDate.parse(it) } catch (e: java.time.DateTimeException) { null } } }.filter { it.year in 1951..2100 }.minOrNull()?.toEpochDay()
    private val Thing.firstYear get() = all("P577").mapNotNull { ((it as? JsonObject)?.get("time") as? JsonPrimitive)?.contentOrNull?.drop(1)?.take(4)?.toIntOrNull() }.filter { it in 1951..2100 }.minOrNull()

    private fun read(thing: Thing): Match? {
        val name = (thing.labels["en"] ?: thing.labels["mul"])?.value?.trim()?.take(200)?.ifEmpty { null } ?: return null
        val year = thing.firstYear
        val steam = thing.all("P1733").firstNotNullOfOrNull { (it as? JsonPrimitive)?.contentOrNull?.toLongOrNull() }?.takeIf { it in 1..999_999_999 }
        val on = thing.all("P400").mapNotNull { SYSTEMS[((it as? JsonObject)?.get("id") as? JsonPrimitive)?.contentOrNull] }.toSet()
        return Match(name, year, steam?.let { SteamGame(it).coverUrl }, steamId = steam, platforms = SYSTEMS.values.distinct().filter { it in on }.joinToString("|"), article = thing.sitelinks["enwiki"]?.title, releasedOn = thing.firstDay)
    }

    private fun Thing.all(what: String) = claims[what].orEmpty().filter { it.rank != "deprecated" }.mapNotNull { it.mainsnak.datavalue?.value }

    private companion object {
        /** What Wikidata files games under: a video game, a pair of Pokémon versions, a collection, a remake. */
        const val KINDS = "P31=Q7889|P31=Q116774927|P31=Q16070115|P31=Q4393107"
        /** Its numbers for the systems games come out on, newest first, as that is the order they are shown in. */
        val SYSTEMS = linkedMapOf(
            "Q122761124" to "Nintendo Switch 2", "Q19610114" to "Nintendo Switch", "Q63184502" to "PlayStation 5", "Q5014725" to "PlayStation 4", "Q64513817" to "Xbox Series X", "Q98973368" to "Xbox Series X", "Q13361286" to "Xbox One",
            "Q1406" to "PC", "Q14116" to "macOS", "Q388" to "Linux",
            "Q56942" to "Wii U", "Q203597" to "Nintendo 3DS", "Q188808" to "PlayStation Vita", "Q10683" to "PlayStation 3", "Q48263" to "Xbox 360", "Q8079" to "Wii", "Q170323" to "Nintendo DS", "Q170325" to "PSP",
            "Q10680" to "PlayStation 2", "Q132020" to "Xbox", "Q182172" to "GameCube", "Q188642" to "Game Boy Advance", "Q184198" to "Dreamcast", "Q10677" to "PlayStation", "Q184839" to "Nintendo 64", "Q200912" to "Sega Saturn",
            "Q203992" to "Game Boy Color", "Q183259" to "SNES", "Q10676" to "Genesis", "Q186437" to "Game Boy", "Q172742" to "NES", "Q94" to "Android", "Q48493" to "iOS",
        )
    }
}
