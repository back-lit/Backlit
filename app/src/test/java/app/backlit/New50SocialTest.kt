package app.backlit

import androidx.compose.ui.test.*
import app.backlit.data.*
import app.backlit.data.Session
import app.backlit.social.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

/** What people share in 5.0: how a game feels, playing along, and a year. */
class New50SocialTest : SocialScreens(Look.DARK) {
    private fun people() = app.social.state.value
    private fun stored(kind: String) = net.records[net.me].orEmpty().filterKeys { it.startsWith("$kind/") }.values.toList()
    private fun read(record: JsonObject, by: String = "did:plc:x") = postOf("at://$by/${net.client.share}/k", "c", by, record, false, System.currentTimeMillis())

    @Test fun `a record of each new kind reads back as it was written, and a broken one does not`() {
        val along = recordOf(Draft(Kind.ALONG, "Hades", 2020, starts = 20_600), "x.share", null, emptyList(), null, 0, true)
        assertEquals(20_600L, read(along)!!.starts); assertTrue("about" in along); assertNull(read(JsonObject(along - "starts"))); assertNull(read(JsonObject(along + ("starts" to JsonPrimitive("soon")))))
        val year = recordOf(Draft(Kind.YEAR, "", 2026, minutes = 9000, size = 24, games = listOf(Listed("Hades", 2020, 93) to null)), "x.share", null, emptyList(), null, 0, true)
        read(year)!!.let { assertEquals(listOf<Any?>(2026, 24, 9000, "2026 in games", "looks back on 2026"), listOf(it.year, it.size, it.minutes, it.title, it.did)); assertEquals("Hades", it.games.single().title) }
        assertFalse("It is about no single game", "about" in year)
        val rated = recordOf(Draft(Kind.FINISHED, "Hades", tenths = 90, rating = true, feels = listOf("Epic", "Fast")), "x.share", null, emptyList(), null, 0, true)
        assertEquals(listOf("Epic", "Fast"), read(rated)!!.feels); assertNull(feelIn("backlit:feel/anything")); assertNull(feelIn("backlit:score/9"))
        assertFalse("Between friends nothing points at the index", "feels" in recordOf(Draft(Kind.FINISHED, "Hades", tenths = 90, rating = true, feels = listOf("Epic")), "x.share", null, emptyList(), null, 0, false))
    }

    @Test fun `what most people felt is told, from five people on and one voice each`() {
        assertEquals(emptyList<String>(), Felt(4, mapOf("Calm" to 4)).most); assertEquals(listOf("Calm", "Slow"), Felt(6, mapOf("Calm" to 5, "Slow" to 2, "Sad" to 1)).most)
    }

    @Test fun `how a game feels to people stands on its page, and games are found by it`() = open(before = {
        net.neighbourhood(); net.joined()
        listOf("Mira", "Jonas", "Noor", "Ada", "Teo").forEachIndexed { i, who -> net.rate(net.did(who), "Celeste", 90, 200 + i, feels = listOf("Tense", "Fast")) }
        net.rate(net.did("Mira"), "Celeste", 91, 300, feels = listOf("Cozy")); net.rate(net.did("Mira"), "A Short Hike", 88, 4, feels = listOf("Cozy", "Slow"))
    }) {
        toFeed(); app.social.state.value.let { assertTrue("${it.moods}", "Cozy" in it.moods) }
        tab("Library"); waitFor("Find in your library"); ui.cover("Celeste").performClick(); waitFor("People find it"); ui.onNodeWithText("People find it tense, fast-paced").performScrollTo(); ui.waitForIdle(); shoot("felt")
        assertEquals(5, people().felt("Celeste")!!.people); ui.onNodeWithContentDescription("Back").performClick(); ui.waitForIdle()
        ui.onNodeWithContentDescription("Add a game").performClick(); waitFor("By mood"); ui.onNodeWithText("By mood").performScrollTo().performClick(); waitFor("Cozy"); ui.onNodeWithText("Cozy").performClick()
        ui.waitUntil(PATIENCE) { ui.waitForIdle(); people().feeling["Cozy"]?.any { it.title == "A Short Hike" } == true }; ui.waitForIdle(); shoot("by-mood")
    }

    @Test fun `a mood chosen with a review goes along with the score`() = joined {
        meanwhile { app.social.setRates(Seen.EVERYONE) }
        val id = meanwhile { app.library.all() }.first { it.game.tenths == null && it.game.shelf == Shelf.PLAYING }
        ui.waitForIdle(); meanwhile { app.library.setFeel(id.game.id, listOf("Epic"), Pace.FAST); app.library.rate(id.game.id, 94) }
        renew(); ui.waitUntil(PATIENCE) { ui.waitForIdle(); stored(net.client.share).any { "backlit:feel/epic" in "$it" && "backlit:feel/fast" in "$it" } }
    }

    @Test fun `playing along, and how far everyone is`() {
        lateinit var post: String
        val starts = java.time.LocalDate.now().toEpochDay() - 2
        open(before = {
            net.neighbourhood(); net.joined()
            post = net.share(net.did("Mira"), "Outer Wilds", 1, "along", more = JsonObject(mapOf("starts" to JsonPrimitive(java.time.LocalDate.ofEpochDay(starts).toString()))))
            listOf("Mira" to 40, "Noor" to null).forEach { (who, part) -> net.like(net.did(who), post, 0); part?.let { net.records[net.did(who)]!!.entries.last { "choice" in "${it.value}" }.let { (k, v) -> net.records[net.did(who)]!![k] = JsonObject(v + mapOf("progress" to JsonPrimitive(it), "minutes" to JsonPrimitive(300)))} } }
        }) {
            toFeed(); waitFor("starts a play along"); waitFor("I\u2019m in"); ui.waitForIdle(); shoot("along-feed")
            ui.onNodeWithText("I\u2019m in").press(ui); waitFor("Leave"); ui.waitUntil(PATIENCE) { stored(net.client.like).any { "choice" in "$it" } }
            ui.onAllNodesWithText("Outer Wilds").onFirst().press(ui); waitFor("Add comment..."); waitFor("about 40%"); waitFor("3 people are in"); ui.waitForIdle(); shoot("along-page")
            val mine = meanwhile { app.library.all() }.find { it.game.title == "Outer Wilds" }
            if (mine != null) {
                meanwhile { app.library.logSession(mine.game.id, java.time.LocalDate.now().toEpochDay(), 95, "") }; renew()
                ui.waitUntil(PATIENCE) { ui.waitForIdle(); stored(net.client.like).any { "choice" in "$it" && "minutes" in "$it" } }
            }
        }
    }

    @Test fun `someone's year`() = open(before = { net.neighbourhood(); net.joined() }) {
        ui.atHome(); tab("Profile"); ui.waitForIdle()
        meanwhile { app.social.share(Draft(Kind.YEAR, "", 2026, minutes = 18_600, size = 24, games = listOf("Celeste", "Hades", "Outer Wilds", "Balatro").map { Listed(it, null, 90) to null }), Audience.BACKLIT) }
        toFeed(); waitFor("2026 in games"); ui.waitForIdle(); shoot("year-feed"); ui.onAllNodesWithText("2026 in games").onFirst().press(ui); waitFor("Add comment..."); ui.waitForIdle(); shoot("year-page")
    }
}
