package app.backlit

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.test.core.app.ActivityScenario
import app.backlit.data.*
import app.backlit.data.Session as Logged
import app.backlit.social.*
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test

/** What came with 4.9: console games without a key, a screenshot shared to the log, screenshots in posts and similar games. */
abstract class Renders49(look: Look) : SocialScreens(look) {
    /** The settings outlive a test. */
    @org.junit.Before @org.junit.After fun noKey() = meanwhile { app.settings.setIgdb("", "") }
    protected val today = LocalDate.now().toEpochDay()
    /** A picture as a phone or a console would hand it over. */
    protected fun jpeg(i: Int = 0): ByteArray = File(app.filesDir, "covers").listFiles().orEmpty().filter { it.length() > 20_000 }.let { all -> if (all.isEmpty()) drawn(i) else all[i % all.size].readBytes() }
    private fun drawn(i: Int) = java.io.ByteArrayOutputStream().also { out ->
        val at = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888); android.graphics.Canvas(at).drawColor(listOf(0xFF2E5E7E, 0xFF7E4A2E, 0xFF3E6E4A)[i % 3].toInt()); at.compress(Bitmap.CompressFormat.JPEG, 85, out)
    }.toByteArray()
    protected fun photo(i: Int) = runBlocking { File(app.cacheDir, "shot$i.jpg").let { it.writeBytes(drawn(i)); app.covers.importPhoto(Uri.fromFile(it))!! } }
    protected fun entry(title: String) = meanwhile { app.library.all() }.first { it.game.title == title }
    protected fun pictured(title: String, vararg i: Int) = meanwhile { app.library.keepPhotos(entry(title).game.id, today, i.map(::photo), "") }
    protected fun sent(vararg i: Int) = Intent(app, PhotoActivity::class.java).apply {
        val all = i.map { n -> Uri.parse("content://pictures/$n").also { uri -> org.robolectric.Shadows.shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { drawn(n).inputStream() } } }
        type = "image/*"
        if (all.size == 1) setAction(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, all[0]) else setAction(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(all))
    }

    @Test fun sheet() = open(start = sent(0, 1)) { waitFor("Which game are these from?"); ui.waitUntil(PATIENCE) { ui.onAllNodesWithContentDescription("Your picture", substring = true).fetchSemanticsNodes().isNotEmpty() }; shoot("photo-sheet") }

    @Test fun choosing() = joined {
        pictured("Celeste", 0, 1, 2); menuOf("Celeste"); waitFor("Add a screenshot"); ui.onNodeWithText("Add a screenshot").performScrollTo(); shoot("share-shots")
        ui.onNodeWithContentDescription("Your picture 1 of 3").press(ui); ui.waitForIdle(); ui.onNodeWithContentDescription("Your picture 1 of 3").assertIsSelected(); ui.onNodeWithText("Hide spoilers").performScrollTo(); shoot("share-shot-picked")
    }

    @Test fun posts() = open(before = {
        net.neighbourhood(); net.joined()
        net.share(net.did("Jonas"), "Celeste", 0, score = 90, text = "The view from the top.", more = JsonObject(mapOf("shot" to shotOf(net.blob("celeste"), 1280 to 720))))
        net.share(net.did("Mira"), "Hades", 0, more = JsonObject(mapOf("shot" to shotOf(net.blob("celeste"), 1280 to 720))), spoilers = true)
    }) { toFeed(); waitFor("The view from the top"); ui.waitUntil(PATIENCE) { ui.waitForIdle(); ui.onAllNodesWithContentDescription("Screenshot from Celeste").fetchSemanticsNodes().isNotEmpty() }; shoot("post-shot"); ui.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Show the screenshot, it has spoilers")); shoot("post-shot-hidden") }

    @Test fun similar() {
        val igdb = FakeRawg(); igdb.routes["/token"] = """{"access_token":"pass","expires_in":5000000}"""
        igdb.routes["/games"] = """[{"id":9,"name":"Celeste","similar_games":[${listOf("Ori and the Will of the Wisps", "Hollow Knight", "Super Meat Boy", "Fez", "The End Is Nigh").mapIndexed { i, t -> """{"id":${i + 20},"name":"$t","first_release_date":1583884800}""" }.joinToString(",")},{"id":40,"name":"Celeste: Farewell","game_type":1}]}]"""
        app.igdbUrl = igdb.url
        open(before = { meanwhile { app.settings.setIgdb("a", "b"); app.library.update(entry("Celeste").game.copy(igdbId = 9)) } }) {
            ui.toLibrary(); ui.cover("Celeste").performClick(); waitFor("Similar games"); ui.onNodeWithText("Similar games").performScrollTo(); ui.onRoot().performTouchInput { swipeUp(centerY * 1.3f, centerY * .7f, 400) }; shoot("similar")
            ui.onAllNodesWithContentDescription("Celeste: Farewell", substring = true).assertCountEquals(0)
            val owned = meanwhile { app.library.all() }.map { plain(it.game.title) }
            listOf("Hollow Knight", "Fez").filter { plain(it) in owned }.forEach { ui.onAllNodes(hasContentDescription("$it, 2020")).assertCountEquals(0) }
            ui.onNode(hasContentDescription("Super Meat Boy, 2020")).press(ui); waitFor("Not in your library"); ui.onNodeWithText("Add to wishlist").press(ui)
            ui.waitUntil(PATIENCE) { meanwhile { app.library.all() }.any { it.game.title == "Super Meat Boy" && it.game.igdbId == 22L } }
        }
        igdb.stop()
    }
}

class Light49Test : Renders49(Look.LIGHT)
class Large49Test : Renders49(Look.LARGE_TEXT)
class Tablet49Test : Renders49(Look.TABLET)

class Dark49Test : Renders49(Look.DARK) {
    private val data = FakeRawg().also { app.dataUrl = it.url }
    @org.junit.After fun shut() = data.stop()

    private fun thing(id: String, name: String, year: Int, on: String, article: String? = name) = """"$id":{"labels":{"en":{"value":"$name"}},"claims":{"P577":[{"rank":"normal","mainsnak":{"datavalue":{"value":{"time":"+$year-03-03T00:00:00Z"}}}}],
        "P400":[{"rank":"normal","mainsnak":{"datavalue":{"value":{"id":"$on"}}}},{"rank":"normal","mainsnak":{"snaktype":"somevalue"}}]},"sitelinks":{${article?.let { """"enwiki":{"title":"$it"}""" }.orEmpty()}}}"""

    private fun consoles() {
        data.routes["list=search"] = """{"query":{"search":[{"title":"Q1"},{"title":"Q2"},{"title":"P9"},{"title":"Q3"}]}}"""
        data.routes["wbgetentities"] = """{"entities":{${thing("Q1", "Metroid Dread", 2021, "Q19610114")},${thing("Q2", "Metroid Prime", 2002, "Q182172", null)},"Q3":{"missing":""}}}"""
    }

    @Test fun `a console game is found without a key, with its system, and each title is asked about once`() = runBlocking {
        consoles(); val found = Wikidata(data.url).let { it.search("Metroid"); it.search(" metroid ") }
        assertEquals(listOf("Metroid Dread", "Metroid Prime"), found.map { it.title }); assertEquals(listOf(2021, 2002), found.map { it.year }); assertEquals(listOf("Nintendo Switch", "GameCube"), found.map { it.platforms }); assertEquals(listOf("Metroid Dread", null), found.map { it.article })
        assertEquals(2, data.all.size); assertTrue(data.all[0], "haswbstatement" in data.all[0])
        data.routes.clear(); data.status = 429; assertThrows(java.io.IOException::class.java) { runBlocking { Wikidata(data.url).search("Zelda") } }; Unit
    }

    @Test fun `the search shows console games beside those of the shops, and says when it cannot`() {
        consoles(); val shops = FakeRawg(body = """{"items":[],"results":[]}"""); app.storesUrl = shops.url
        open(full = false) {
            ui.atHome(); ui.onAllNodesWithText("Add a game").onLast().performClick(); ui.waitForIdle(); ui.onNode(hasSetTextAction()).performTextInput("Metroid"); waitFor("Metroid Dread"); waitFor("Nintendo Switch"); shoot("console-search")
            ui.onAllNodesWithText("Console games may be missing", substring = true).assertCountEquals(0)
            data.routes.clear(); data.status = 500; ui.onNode(hasSetTextAction()).performTextReplacement("Kirby"); waitFor("console games may be missing")
        }
        shops.stop()
    }

    @Test fun `a shared screenshot goes on the log of the game being played`() {
        open(start = sent(0)) {
            waitFor("Which game is this from?"); val now = meanwhile { app.library.all() }.filter { it.game.shelf == Shelf.PLAYING }.maxBy { it.game.touchedAt }; ui.onNode(hasText(now.game.title) and isSelectable()).assertIsSelected()
            val before = now.playthroughs.flatMap { it.sessions }.sumOf { it.minutes }; val had = now.playthroughs.flatMap { it.sessions }.flatMap { it.photoFiles }.size
            ui.onNodeWithText("Add to log").press(ui); ui.waitUntil(PATIENCE) { entry(now.game.title).playthroughs.flatMap { it.sessions }.flatMap { it.photoFiles }.size == had + 1 }
            val after = entry(now.game.title); assertEquals("No time was played", before, after.playthroughs.flatMap { it.sessions }.sumOf { it.minutes }); assertTrue(after.playthroughs.flatMap { it.sessions }.flatMap { it.photoFiles }.all(app.covers::has))
            ui.waitUntil(PATIENCE) { ui.waitForIdle(); org.robolectric.shadows.ShadowToast.getTextOfLatestToast() == "Added to your log of ${now.game.title}" }
        }
    }

    @Test fun `it can go to another game, and never starts a finished one again`() = open(start = sent(0, 1)) {
        waitFor("Find another game"); ui.onNode(hasSetTextAction() and (hasText("Find another game") or hasContentDescription("Find another game"))).performTextInput("celes"); waitFor("Celeste"); ui.onNode(hasText("Celeste") and isSelectable()).press(ui); val before = entry("Celeste")
        ui.onNodeWithText("Add to log").press(ui); ui.waitUntil(PATIENCE) { entry("Celeste").playthroughs.flatMap { it.sessions }.flatMap { it.photoFiles }.size == before.playthroughs.flatMap { it.sessions }.flatMap { it.photoFiles }.size + 2 }
        assertEquals(before.playthroughs.size, entry("Celeste").playthroughs.size); assertEquals(before.game.shelf, entry("Celeste").game.shelf)
    }

    @Test fun `a file that another app names by its path is not opened`() = open(start = Intent(app, PhotoActivity::class.java).setAction(Intent.ACTION_SEND).setType("image/*").putExtra(Intent.EXTRA_STREAM, Uri.fromFile(File(app.filesDir, "social/known.json")))) { waitFor("That picture could not be opened") }

    @Test fun `a screenshot goes along only when it is chosen, and comes back with the post`() = joined {
        pictured("Celeste", 0); fun shared() = net.records[net.me]!!.entries.single { it.key.startsWith(net.client.share) }.value
        menuOf("Celeste"); waitFor("Add a screenshot"); ui.onAllNodesWithText("Share").onLast().performClick(); waitFor("Shared on Backlit"); assertNull("Not chosen, so not sent", shared()["shot"])
        ui.onNodeWithContentDescription("More options").performClick(); ui.onNodeWithText("Share").performClick(); waitFor("Add a screenshot"); ui.onNodeWithContentDescription("Your picture 1 of 1").performScrollTo().press(ui); ui.onNodeWithText("Hide spoilers").performScrollTo().performClick(); waitFor("Your review and screenshot wait behind a tap")
        ui.onAllNodesWithText("Share").onLast().performClick(); ui.waitUntil(PATIENCE) { ui.waitForIdle(); net.records[net.me]!!.entries.any { it.key.startsWith(net.client.share) && "shot" in it.value } }
        val record = net.records[net.me]!!.entries.single { it.key.startsWith(net.client.share) && "shot" in it.value }.value; val shot = record["shot"] as JsonObject
        assertEquals(1600 to 900, shot["width"]!!.jsonPrimitive.int to shot["height"]!!.jsonPrimitive.int); assertEquals("true", record["spoilers"].toString())
        renew(); val post = app.social.state.value.known.posts[net.me]!!.single { it.shot != null }; assertTrue(post.spoilers); assertEquals(1280 / 720f, post.shot!!.shape, .01f)
        // Changing the words, and then the score, leaves the picture where it is.
        runBlocking { app.social.edit(post, "Up and up", false) }; renew(); app.social.state.value.known.posts[net.me]!!.single { it.shot != null }.let { assertEquals("Up and up", it.words); assertFalse(it.spoilers); assertEquals(post.shot, it.shot) }
    }

    @Test fun `on Bluesky the screenshot stands beside the cover, unless it spoils`() = joined {
        val jpeg = jpeg(); fun said() = net.records[net.me]!!.entries.filter { it.key.startsWith(Client.POST) }.map { it.value.toString() }
        runBlocking { app.social.share(Draft(Kind.FINISHED, "Celeste", cover = jpeg, shot = jpeg, shotSize = 1280 to 720), Audience.BLUESKY) }; assertEquals(1, said().size); assertTrue(said()[0], "Screenshot from Celeste" in said()[0])
        runBlocking { app.social.share(Draft(Kind.FINISHED, "Fez", cover = jpeg, shot = jpeg, shotSize = 1280 to 720, spoilers = true), Audience.BLUESKY) }; assertEquals(2, said().size); assertFalse("Screenshot from Fez" in said().joinToString())
    }

    @Test fun `a picture of an impossible shape is kept within bounds`() {
        fun at(w: Int, h: Int) = Shot("a", w, h).shape
        assertEquals(16 / 9f, at(1920, 1080), .01f); assertTrue(at(1, 4000) > .3f); assertTrue(at(4000, 1) < 4f)
    }

    @Test fun `similar games need a key, leave out add-ons, and are asked for once a month`() = runBlocking {
        val igdb = FakeRawg(); app.igdbUrl = igdb.url; igdb.routes["/token"] = """{"access_token":"pass","expires_in":5000000}"""
        igdb.routes["/games"] = """[{"id":9,"name":"Celeste","similar_games":[{"id":2,"name":"Fez","first_release_date":1333584000,"cover":{"id":3,"image_id":"co1"}},{"id":3,"name":"Celeste: Farewell","game_type":1},{"id":4,"name":"Fez: Gold","version_parent":2},{"id":9,"name":"Celeste"}]}]"""
        assertTrue(app.lookups.similar(9).isEmpty()); assertTrue(igdb.all.isEmpty()); app.settings.setIgdb("a", "b")
        repeat(2) { assertEquals(listOf("Fez"), app.lookups.similar(9).map { it.title }) }; assertEquals(1, igdb.all.count { "/games" in it }); assertTrue(app.lookups.similar(null).isEmpty()); igdb.stop()
    }
}
