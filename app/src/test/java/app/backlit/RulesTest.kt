package app.backlit

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.Library.Came
import app.backlit.data.GameEntry
import app.backlit.data.Kept
import app.backlit.data.Library
import app.backlit.data.PlayState
import app.backlit.data.Shelf
import app.backlit.data.SmartList
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The web app changes a game and reads a list's rules as the app does. site/rules.json has both, and site/check.js holds the page to it. */
@RunWith(AndroidJUnit4::class)
class RulesTest {
    private val site = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "site") }.first { File(it, "rules.json").exists() }
    private val rules = Json.parseToJsonElement(File(site, "rules.json").readText()).jsonObject

    @Test fun `a game changes as it does on the web`() = runBlocking<Unit> {
        val library = Library(ApplicationProvider.getApplicationContext<TestApp>().database, { rules["day"]!!.jsonPrimitive.long }, { 5 })
        rules["changes"]!!.jsonArray.map { it.jsonObject }.forEach { case ->
            library.deleteAll(); library.take(listOf(Came("a", Kept.entry(case["before"]!!.jsonObject)!!, null)))
            val id = library.all().single().game.id; val (what, to) = (case["do"] as JsonArray).let { it[0].jsonPrimitive.content to it.drop(1).map { v -> v.jsonPrimitive } }
            when (what) {
                "score" -> library.rate(id, to[0].intOrNull)
                "log" -> library.logSession(id, to[0].long, to[1].int, "")
                // As the app does it: what is over says so with the day, and a game that was over long ago is only put back.
                else -> Shelf.valueOf(to[0].content).let { shelf -> val open = library.all().single().current != null; when (shelf) {
                    Shelf.FINISHED, Shelf.DROPPED -> if (open) library.endCurrent(id, PlayState.valueOf(shelf.name), rules["day"]!!.jsonPrimitive.long) else library.moveAll(setOf(id), shelf)
                    else -> library.moveAll(setOf(id), shelf)
                } }
            }
            assertEquals(case["name"]!!.jsonPrimitive.contentOrNull, facts(Kept.entry(case["after"]!!.jsonObject)!!), facts(library.all().single()))
        }
    }

    @Test fun `a list holds the same games as on the web`() {
        val games = rules["games"]!!.jsonObject.mapValues { Kept.entry(it.value.jsonObject)!! }
        rules["lists"]!!.jsonArray.map { it.jsonObject }.forEach { l ->
            val list = Json.decodeFromJsonElement(SmartList.serializer(), JsonObject(l["rules"]!!.jsonObject + ("name" to Json.parseToJsonElement("\"A list\""))))
            assertEquals(l["rules"].toString(), l["has"]!!.jsonArray.map { it.jsonPrimitive.content }, games.filterValues(list::has).keys.toList())
        }
        assertEquals(rules["hours"]!!.jsonObject.mapValues { it.value.jsonPrimitive.intOrNull }, games.mapValues { it.value.game.lengthHours })
    }

    /** The page's own half, where Node.js is there to run it. */
    @Test fun `the page agrees`() {
        val run = try { ProcessBuilder("node", "check.js").directory(site).redirectErrorStream(true).start() } catch (e: java.io.IOException) { null }
        assumeTrue("No Node.js here", run != null)
        val said = run!!.inputStream.bufferedReader().readText(); assertEquals(said, 0, run.waitFor())
    }

    private fun facts(e: GameEntry) = listOf(
        with(e.game) { listOf(shelf, mode, progress, tenths, ratedOn, place, upNext, dropReason) },
        e.playthroughs.sortedBy { it.playthrough.id }.map { p -> with(p.playthrough) { listOf(platform, state, startedOn, endedOn, rough) } + p.sessions.sortedBy { it.id }.map { it.playedOn to it.minutes } },
        e.opinions.sortedBy { it.id }.map { listOf(it.tenths, it.ratedOn, it.changedOn) },
    ).joinToString("\n")
}
