package app.backlit

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.Renders.Look
import app.backlit.data.*
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import kotlinx.coroutines.flow.first
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Renders every screen for looking at. Run with recordRoborazziDebug; images land in app/build/screens. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
abstract class Renders(private val look: Look) {
    enum class Look(val theme: ThemeChoice, val font: Float, val size: String) {
        DARK(ThemeChoice.DARK, 1f, ""), LIGHT(ThemeChoice.LIGHT, 1f, ""), LARGE_TEXT(ThemeChoice.DARK, 1.3f, "+w360dp-h740dp"),
        TABLET(ThemeChoice.DARK, 1f, "+w1280dp-h800dp-land-hdpi")
    }

    @get:Rule val ui = createEmptyComposeRule()
    protected val app = ApplicationProvider.getApplicationContext<TestApp>()

    /** The file provider remembers the first test's folders for good. On a phone they never change. */
    @org.junit.Before fun forgetFolders() {
        androidx.core.content.FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }.let { (it.get(null) as MutableMap<*, *>).clear() }
    }

    protected fun open(full: Boolean = true, key: String = "", welcomed: Boolean = true, before: () -> Unit = {}, start: Intent = Intent(app, MainActivity::class.java), block: () -> Unit) {
        if (look.size.isNotEmpty()) RuntimeEnvironment.setQualifiers(look.size)
        RuntimeEnvironment.setFontScale(look.font)
        meanwhile {
            app.settings.setTheme(look.theme)
            app.settings.setRawgKey(key)
            app.settings.setLastPlatform("PC")
            app.settings.setWelcomed(welcomed)
            app.settings.setTab("")
            app.settings.setView(LibraryView.SMALL); app.settings.setOrder(""); app.settings.setBanner(null)
            app.settings.setRoom(RoomChoice.LAMPS)
            app.settings.setLight(LightChoice.SLATE)
            app.settings.setSpark(false)
            app.settings.setTimer(null); app.settings.setSales(false); app.settings.setXbox("", ""); app.settings.setRetro("", ""); app.settings.setBackupFile("")
            app.settings.setBackupAsked()
            Extra.entries.forEach { app.settings.setShown(it, true) }
            if (full) app.library.replaceAll(app.sampleLibrary())
        }
        before()
        ActivityScenario.launch<androidx.activity.ComponentActivity>(start).use { block() }
    }

    protected fun waitFor(text: String) {
        try {
            ui.waitUntil(8_000) { ui.onAllNodes(hasText(text, substring = true) or hasContentDescription(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }
        } catch (e: Throwable) {
            captureScreenRoboImage("build/screens/stalled/${look.name}-$text.png")
            throw e
        }
        ui.waitForIdle()
    }

    /** Reads what others did, after a reading that is already on its way. */
    protected fun renew() {
        ui.waitUntil(8_000) { ui.waitForIdle(); !app.social.state.value.busy }
        meanwhile { kotlinx.coroutines.delay(20); app.social.refresh(true) }
    }

    protected fun shoot(name: String) {
        ui.waitForIdle()
        val wrong = ui.flaws()
        org.junit.Assert.assertTrue("$name: ${wrong.joinToString("; ")}", wrong.isEmpty())
        captureScreenRoboImage("build/screens/${look.name.lowercase()}/$name.png")
    }
}

/** What no screen may have: a button that a screen reader cannot name, or two texts of one list or page lying on each other. */
internal fun SemanticsNodeInteractionsProvider.flaws(): List<String> {
    fun SemanticsNode.words() = config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: config.getOrNull(SemanticsProperties.EditableText)?.text
    fun SemanticsNode.named(): Boolean = !words().isNullOrBlank() || config.getOrNull(SemanticsProperties.ContentDescription)?.any(String::isNotBlank) == true || config.getOrNull(SemanticsProperties.StateDescription)?.isNotBlank() == true || children.any { it.named() }
    val any = SemanticsMatcher("anything") { true }
    val nameless = onAllNodes(hasClickAction() and SemanticsMatcher.keyNotDefined(SemanticsProperties.EditableText)).fetchSemanticsNodes().filter { it.boundsInWindow.let { b -> b.width > 0 && b.height > 0 } && !it.named() }.map { "a button without a name at ${it.boundsInWindow}" }
    fun SemanticsNode.up() = generateSequence(parent) { it.parent }
    fun SemanticsNode.list() = up().firstOrNull { SemanticsProperties.VerticalScrollAxisRange in it.config }?.id
    val texts = onAllNodes(any, useUnmergedTree = true).fetchSemanticsNodes().filter { it.children.isEmpty() && !it.words().isNullOrBlank() && it.list() != null && (sequenceOf(it) + it.up()).none { n -> SemanticsProperties.Selected in n.config } }.groupBy { it.list() }
    val over = texts.values.flatMap { all -> all.flatMapIndexed { i, a -> all.drop(i + 1).mapNotNull { b ->
        // A line of large letters is higher than its letters, so only what lies well inside it counts. A number that rolls stands there twice.
        fun SemanticsNode.inner() = boundsInWindow.let { box -> box.deflate(0f).copy(top = box.top + box.height * .25f, bottom = box.bottom - box.height * .25f) }
        val both = a.inner().intersect(b.inner())
        if (a.words() != b.words() && both.width > 6 && both.height > 6) "\"${a.words()!!.take(40)}\" lies on \"${b.words()!!.take(40)}\"" else null
    } } }
    return nameless + over
}

abstract class ScreensTest(private val look: Look) : Renders(look) {
    @Test fun tabs() = open {
        ui.atHome(); shoot("playing")
        ui.onNodeWithContentDescription("Library").performClick(); waitFor("Find in your library"); shoot("library")
        ui.onNodeWithContentDescription("Profile").performClick(); waitFor("Search your notes"); shoot("diary")
    }

    /** What stands under the favorites changes in place, and a list opens in the library. */
    @Test fun sides() = open(before = { meanwhile { app.library.all().filter { it.game.title in setOf("Hades", "Celeste", "Balatro") }.forEach { app.library.update(it.game.copy(lists = "Rainy days")) } } }) {
        ui.atHome(); ui.onNodeWithContentDescription("Profile").performClick(); waitFor("Search your notes")
        ui.onNode(hasText("Statistics") and hasClickAction()).press(ui); waitFor("Recap"); shoot("profile-statistics")
        ui.onNode(hasText("Lists") and hasClickAction()).press(ui); waitFor("Rainy days"); waitFor("3 games"); ui.mainClock.advanceTimeBy(1_000); ui.waitForIdle(); Thread.sleep(500); ui.waitForIdle(); shoot("profile-lists-own")
        ui.onNode(hasText("Rainy days") and hasClickAction()).press(ui); waitFor("Show every game"); ui.onNodeWithContentDescription("Library").assertIsSelected()
        ui.onAllNodes(hasText("Hollow Knight") and hasClickAction()).assertCountEquals(0)
    }

    @Test fun game() = open {
        ui.atHome()
        ui.onNodeWithContentDescription("Library").performClick()
        ui.cover("Celeste").performClick()
        waitFor("More options"); shoot("game")
        ui.onNode(hasText("Your log")).press(ui)
        waitFor("Second playthrough"); shoot("game-log")
        ui.onNode(hasText("Second playthrough") and hasClickAction()).press(ui)
        waitFor("Save changes"); shoot("playthrough")
    }

    @Test fun logging() = open {
        ui.toPlaying(); waitFor("Log session")
        ui.onNodeWithText("Log session").press(ui); waitFor("Where did you leave off?"); shoot("log")
    }

    @Test fun finishing() = open {
        ui.toPlaying(); waitFor("Log session")
        ui.onNode(hasText("Finish") and hasClickAction()).press(ui); waitFor("Move to Finished"); shoot("finish")
    }

    @Test fun adding() {
        val server = FakeRawg(body = """{"results":[{"id":1,"slug":"a","name":"Hollow Knight","released":"2017-02-23","platforms":[{"platform":{"name":"PC"}},{"platform":{"name":"Nintendo Switch"}}],"genres":[{"name":"Action"}]},
            {"id":2,"slug":"b","name":"Hollow Knight: Silksong","released":"2025-09-04","platforms":[{"platform":{"name":"PC"}},{"platform":{"name":"Xbox Series S/X"}},{"platform":{"name":"PlayStation 5"}}],"genres":[{"name":"Action"},{"name":"Indie"}]}]}""")
        app.rawgUrl = server.url
        open(key = "key") {
            ui.atHome()
            ui.onNodeWithContentDescription("Add a game").performClick()
            waitFor("Search any game"); shoot("add-wall")
            ui.onNodeWithText("Import").performClick(); waitFor("From this phone"); shoot("search-import")
            androidx.test.espresso.Espresso.pressBack(); ui.waitForIdle()
            ui.onNode(hasSetTextAction()).performTextInput("hollow")
            waitFor("Silksong"); shoot("search")
            ui.onNode(hasText("Hollow Knight: Silksong") and hasClickAction()).performClick()
            waitFor("Add to Playing"); shoot("place")
        }
        server.stop()
    }

    @Test fun settings() = open {
        ui.atHome()
        ui.onNodeWithContentDescription("Settings").performClick(); waitFor("Add a connection"); shoot("settings")
        fun only(words: String, shows: String, name: String) {
            ui.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement(words); waitFor(shows); shoot(name)
        }
        ui.seek("key"); waitFor("Box art"); shoot("settings-find")
        only("no such thing", "No setting matches", "settings-none")
        only("steamgriddb", "Save", "settings-covers"); only("twitch", "Client secret", "settings-times"); only("privacy", "Visit rawg.io", "settings-about"); only("alerts", "Ask how it was", "settings-alerts")
        ui.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement(""); waitFor("Add a connection")
        ui.onNodeWithContentDescription("Close search").press(ui); waitFor("Lava lamp"); ui.onNodeWithText("Lava lamp").press(ui)
        ui.onNodeWithText("Colors and movement").press(ui); waitFor("Battery Saver"); shoot("settings-look")
        ui.onNodeWithText("Move with the phone").performScrollTo(); shoot("settings-look-lava")
    }

    @Test fun lava() = open {
        meanwhile { app.settings.setRoom(RoomChoice.LAVA) }
        ui.atHome(); ui.waitForIdle(); shoot("lava-playing")
        ui.onNodeWithContentDescription("Profile").performClick(); waitFor("Search your notes"); shoot("lava-diary")
        ui.onNodeWithContentDescription("Library").performClick(); waitFor("Find in your library"); shoot("lava-library")
    }

    private fun show(view: LibraryView) {
        ui.waitUntil(5_000) { ui.waitForIdle(); meanwhile { app.settings.values.first() }.view == view }
        ui.waitForIdle()
    }

    @Test fun views() = open {
        rated()
        ui.atHome(); ui.onNodeWithContentDescription("Library").performClick(); waitFor("Find in your library")
        ui.onNodeWithContentDescription("Sort and filter").performClick(); waitFor("Show as"); shoot("view-menu")
        ui.onNodeWithText("Large covers").performClick(); show(LibraryView.LARGE); shoot("library-large")
        ui.onNodeWithContentDescription("Sort and filter").performClick(); waitFor("Show as")
        ui.onNode(hasText("List") and hasClickAction()).press(ui); show(LibraryView.LIST); shoot("library-list")
        ui.cover("Hollow Knight").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnLongClick)
        waitFor("Shelf"); shoot("quick")
    }

    @Test fun welcome() = open(full = false, welcomed = false) {
        fun pick(vararg titles: String) = titles.forEach {
            ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription(it))
            ui.onNode(hasContentDescription(it) and hasClickAction()).performClick()
        }
        waitFor("Bring your games in"); shoot("tour-1")
        ui.onNodeWithText("Next").performClick(); waitFor("Which have you finished")
        pick("The Witcher 3: Wild Hunt", "Portal 2", "Hades")
        ui.onNode(hasScrollToNodeAction()).performScrollToIndex(0); shoot("tour-2")
        ui.onNodeWithText("Next").performClick(); waitFor("What are you playing now")
        pick("Balatro"); ui.onNode(hasScrollToNodeAction()).performScrollToIndex(0); shoot("tour-3")
        ui.onNode(hasSetTextAction()).performTextInput("chrono"); waitFor("could not be reached"); shoot("tour-3-search")
        ui.onNodeWithText("Next").performClick(); waitFor("1 of 3")
        ui.onNodeWithText("Next game").performClick(); waitFor("2 of 3")
        ui.onNode(hasContentDescription("Your rating") and hasStateDescription("Not rated")).performTouchInput { click(androidx.compose.ui.geometry.Offset(width * .92f, centerY)) }
        shoot("tour-4")
    }

    /** Everything the page can hold. */
    @Test fun fullGame() {
        val server = FakeRawg()
        server.routes["/GetNumberOfCurrentPlayers/"] = """{"response":{"player_count":1092,"result":1}}"""
        server.routes["/GetPlayerAchievements/"] = (listOf("Beginner's luck", "Mica's Wrath", "Hotshot", "Gone in 60 seconds").mapIndexed { i, name ->
            """{"apiname":"A$i","achieved":${if (i < 2) 1 else 0},"unlocktime":${if (i < 2) 1750000000 + i * 9_000_000 else 0},"name":"$name","description":"${listOf("Met the Eye of the universe on the first loop", "Destroy the model rocket ship", "", "Die within a minute of waking up")[i]}"}"""
        }).joinToString(",", """{"playerstats":{"achievements":[""", "]}}")
        server.routes["/GetGlobalAchievementPercentagesForApp/"] = """{"achievementpercentages":{"achievements":[{"name":"A0","percent":"11"},{"name":"A1","percent":"33.3"},{"name":"A2","percent":"37.6"},{"name":"A3","percent":"34.7"}]}}"""
        app.steamUrl = server.url
        open {
            meanwhile {
                app.settings.connectSteam("k", "76561190000000001"); app.settings.setSteamSyncedAt(System.currentTimeMillis())
                val shots = listOf("glare", "tunic", "celeste").joinToString("\n") { "file://" + app.covers.file(app.cover(it)).path }
                val it = app.library.all().first { it.game.title == "Outer Wilds" }
                app.library.update(it.game.copy(
                    about = "Named Game of the Year 2019 by Giant Bomb, Polygon, Eurogamer, and The Guardian, Outer Wilds is a critically-acclaimed and award-winning open world mystery about a solar system trapped in an endless time loop. " +
                        "Welcome to the Space Program. You are the newest recruit of Outer Wilds Ventures, a fledgling space program searching for answers in a strange, constantly evolving solar system.",
                    screenshots = shots, aboutSource = Source.STEAM, aboutLink = "https://store.steampowered.com/app/753640", aboutAskedAt = 1, steamAppId = 753640,
                    developer = "Mobius Digital", publisher = "Annapurna Interactive", players = "Single player", releasedOn = java.time.LocalDate.of(2020, 6, 18).toEpochDay(),
                    metacritic = 85, liked = 95, igdbScore = 86, others = 86, progress = 60, ownership = Ownership.DIGITAL, toStory = 1005, toExtras = 1490, toAll = 2290, tenths = 95, platforms = "PC|PlayStation 5|Xbox One|Nintendo Switch",
                ))
            }
            ui.atHome(); ui.toLibrary()
            ui.cover("Outer Wilds").performClick(); waitFor("More options"); shoot("game-full")
            fun up(times: Int) = repeat(times) { ui.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(centerX, height * .75f), androidx.compose.ui.geometry.Offset(centerX, height * .25f), 600) }; ui.waitForIdle() }
            up(1); shoot("game-full-2"); up(1); shoot("game-full-3"); up(3); shoot("game-full-4")
            ui.onNode(hasText("Achievements")).performClick(); waitFor("Hotshot"); shoot("game-achievements")
            ui.onNode(hasText("About") and hasClickAction()).press(ui); ui.onNode(hasText("60% through", substring = true)).performScrollTo().performClick(); waitFor("How far in"); shoot("progress")
            androidx.test.espresso.Espresso.pressBack(); ui.waitForIdle()
            ui.onNode(hasText("Digital")).performScrollTo().performClick(); waitFor("Your copy"); shoot("copy")
            meanwhile { app.settings.disconnectSteam() }
        }
        server.stop()
    }

    @Test fun rooms() = open {
        ui.atHome()
        listOf(RoomChoice.AURORA, RoomChoice.DUST).forEach { room ->
            meanwhile { app.settings.setRoom(room) }
            ui.waitForIdle()
            val name = room.name.lowercase()
            shoot("$name-playing")
            ui.onNodeWithContentDescription("Profile").performClick(); waitFor("Search your notes"); shoot("$name-diary")
            ui.onNodeWithContentDescription("Home").performClick(); ui.atHome()
        }
    }

    /** A month with enough in it to show which weeks were busy. */
    @Test fun busyMonth() = open {
        meanwhile {
            val today = java.time.LocalDate.now()
            val ids = app.library.all().filter { it.current != null }.map { it.game.id }
            listOf(40, 95, 0, 130, 260, 310, 190, 0, 0, 45, 0, 70, 0, 30, 150, 245, 280, 90, 0, 35).forEachIndexed { i, minutes ->
                if (minutes > 0 && i < today.dayOfMonth) app.library.logSession(ids[i / 3 % ids.size], today.toEpochDay() - i, minutes, "", emptyList())
            }
        }
        ui.atHome(); ui.onNodeWithContentDescription("Profile").performClick(); waitFor("Search your notes"); shoot("diary-busy")
    }

    /** A chosen colour lights the pages of every game. */
    @Test fun chosenLight() = open {
        meanwhile { app.settings.setLight(LightChoice.VIOLET) }
        ui.atHome(); shoot("violet-playing")
        ui.onNodeWithContentDescription("Library").performClick(); waitFor("Find in your library"); shoot("violet-library")
        ui.cover("Celeste").performClick(); waitFor("More options"); shoot("violet-game")
    }

    /** The light of each game, which was the only one before Slate. */
    @Test fun gameLight() = open {
        meanwhile { app.settings.setLight(LightChoice.GAME) }
        ui.atHome(); shoot("own-playing")
        ui.onNodeWithContentDescription("Library").performClick(); waitFor("Find in your library"); shoot("own-library")
        ui.cover("Celeste").performClick(); waitFor("More options"); shoot("own-game")
    }

    /** Slate with each game's accent on its ratings. */
    @Test fun spark() = open {
        meanwhile { app.settings.setSpark(true) }
        ui.atHome(); shoot("spark-playing")
        ui.onNodeWithContentDescription("Library").performClick(); waitFor("Find in your library")
        ui.cover("Celeste").performClick(); waitFor("More options")
        ui.rescore(); ui.onNodeWithContentDescription("Your rating").performScrollTo(); shoot("spark-game")
    }

    @Test fun empty() = open(full = false) {
        ui.atHome(); shoot("empty-playing")
        ui.onNodeWithText("Add a game").performClick(); waitFor("Search any game"); shoot("empty-add")
        ui.onNode(hasSetTextAction()).performTextInput("Outer Wilds"); waitFor("Add manually"); shoot("search-failed"); ui.onNodeWithText("Add manually").performClick(); waitFor("Enter a game"); shoot("by-hand")
    }

    /** The hardest art to put text over: a glaring yellow and near-white cover. */
    @Test fun glare() {
        app.cover("glare")
        open {
            meanwhile {
                val entry = app.library.all().first()
                app.library.update(entry.game.copy(title = "Return of the Obra Dinn: The Collected Voyages", coverFile = "glare.png"))
            }
            ui.atHome(); ui.toLibrary(); waitFor("Collected Voyages"); shoot("glare-playing")
            ui.onAllNodes(hasText("Collected Voyages", substring = true) and hasClickAction()).onFirst().performClick()
            waitFor("More options"); shoot("glare-game")
        }
    }

    @Test fun steam() {
        val now = System.currentTimeMillis() / 1000
        val server = FakeRawg(body = """{"response":{"game_count":4,"games":[
            {"appid":1,"name":"Outer Wilds","playtime_forever":1120,"playtime_2weeks":120,"rtime_last_played":${now - 90_000}},
            {"appid":2,"name":"Disco Elysium","playtime_forever":2310,"rtime_last_played":${now - 9_000_000}},
            {"appid":3,"name":"The Stanley Parable: Ultra Deluxe","playtime_forever":245,"rtime_last_played":${now - 40_000_000}},
            {"appid":4,"name":"Tunic","playtime_forever":0}]}}""")
        app.steamUrl = server.url
        meanwhile { app.settings.connectSteam("k", "76561190000000001") }
        open(full = false) {
            ui.atHome()
            ui.onNodeWithContentDescription("Settings").performClick()
            waitFor("Connected"); ui.onNodeWithText("Steam").press(ui); waitFor("Sync now"); shoot("settings-steam")
            ui.onNodeWithText("Add games").press(ui)
            waitFor("Disco"); ui.onNodeWithText("Pick played").performClick()
            shoot("steam")
        }
        server.stop()
        meanwhile { app.settings.disconnectSteam() }
    }

    @Test fun year() = open {
        meanwhile { app.settings.setGoal(12) }
        ui.atHome()
        ui.onNodeWithContentDescription("Profile").performClick(); waitFor("Search your notes")
        ui.onNode(hasText("Statistics") and hasClickAction()).press(ui)
        waitFor("Goals"); shoot("year")
        ui.onNode(hasText("Goals")).performScrollTo(); shoot("year-end")
        ui.onNode(hasText("Finish 12 games", substring = true) and hasClickAction()).press(ui); waitFor("Save goal"); shoot("goal")
        meanwhile { app.settings.setGoal(0) }
    }

    /** Scores, lengths and other players' averages for the pages that reflect on them. */
    private fun rated() = meanwhile {
        val today = java.time.LocalDate.now().toEpochDay()
        val scores = mapOf("Outer Wilds" to 95, "Balatro" to 90, "Hades" to 95, "Celeste" to 85, "Hollow Knight" to 60, "Tunic" to null)
        val others = mapOf("Outer Wilds" to 88, "Balatro" to 87, "Hades" to 88, "Celeste" to 87, "Hollow Knight" to 88)
        val hours = mapOf("Outer Wilds" to 16, "Balatro" to 24, "Hades" to 24, "Celeste" to 9, "Hollow Knight" to 41, "Tunic" to 13)
        app.library.all().forEach { app.library.update(it.game.copy(tenths = scores[it.game.title], others = others[it.game.title], othersVotes = 400, typicalHours = hours[it.game.title])) }
        listOf(Triple("Hollow Knight: Silksong", "hollow-knight", 74L), Triple("The Outer Worlds: Spacer's Choice Edition", "outer-wilds", 1L), Triple("Haunted Chocolatier", "tunic", null), Triple("Hades II", "hades", -40L))
            .forEach { (title, art, days) -> app.library.add(Game(title = title, genres = "Action", coverFile = app.cover(art), shelf = Shelf.WISHLIST, releasedOn = days?.let { today + it }, remind = days == 74L), "") }
        listOf("Celeste Classic" to "celeste", "Into the Breach" to "glare").forEach { (title, art) -> app.library.add(Game(title = title, genres = "Indie, Strategy", coverFile = app.cover(art), shelf = Shelf.BACKLOG), "") }
    }

    private fun reflect(row: String) {
        ui.atHome()
        ui.onNodeWithContentDescription("Profile").performClick(); waitFor("Search your notes")
        ui.onNode(hasText("Statistics") and hasClickAction()).press(ui); waitFor("Recap")
        ui.onNode(hasText("Taste") and hasClickAction()).press(ui); waitFor("average over")
        if (row != "Taste") ui.onNode(hasText(row) and hasClickAction()).press(ui)
    }

    @Test fun taste() = open {
        rated(); reflect("Taste")
        waitFor("average over"); shoot("taste")
        ui.onNodeWithText("By platform").performScrollTo(); shoot("taste-end")
    }

    @Test fun ranking() = open {
        rated(); reflect("Your ranking")
        waitFor("Find in your library"); waitFor("Hollow Knight"); shoot("ranking")
    }

    @Test fun wishlist() = open {
        rated()
        ui.atHome()
        ui.onNodeWithContentDescription("Library").performClick(); waitFor("Find in your library")
        ui.bar("Wishlist 4")
        ui.onNodeWithText("Wishlist 4").performClick(); ui.cover("Hollow Knight: Silksong"); shoot("wishlist")
        ui.onNodeWithContentDescription("Reminder set, change it").press(ui); waitFor("Remind me"); shoot("release")
        androidx.test.espresso.Espresso.pressBack(); ui.waitForIdle()
        ui.onNode(hasText("Hollow Knight: Silksong") and hasClickAction()).performClick(); waitFor("More options"); shoot("wishlist-game")
    }

    @Test fun picking() = open {
        rated()
        ui.atHome(); ui.onNodeWithContentDescription("Library").performClick(); waitFor("Find in your library")
        ui.bar("Backlog 3"); ui.onNodeWithText("Backlog 3").performClick(); waitFor("What to play next"); shoot("library-backlog")
        ui.onNodeWithContentDescription("Sort and filter").performClick(); waitFor("Remove all backlog games"); ui.onNodeWithText("Remove all backlog games").performScrollTo(); shoot("backlog-menu")
        androidx.test.espresso.Espresso.pressBack(); ui.waitForIdle()
        ui.onNode(hasText("What to play next") and hasClickAction()).press(ui); waitFor("Play this"); shoot("pick")
        ui.onNodeWithText("Any length").press(ui); waitFor("10 to 40 hours"); shoot("pick-length"); ui.onNodeWithText("10 to 40 hours").performClick(); waitFor("Play this"); ui.onAllNodesWithText("Another").assertCountEquals(0); shoot("pick-one")
    }

    @Test fun sharing() = open {
        ui.atHome(); ui.onNodeWithContentDescription("Library").performClick(); waitFor("Find in your library")
        ui.cover("Celeste").performClick(); waitFor("More options")
        ui.onNodeWithContentDescription("More options").performClick(); waitFor("Share"); shoot("game-menu-played")
        ui.onNodeWithText("Edit details").performClick(); waitFor("Usual length"); shoot("details")
        androidx.test.espresso.Espresso.pressBack(); ui.waitForIdle()
        ui.onNodeWithContentDescription("More options").performClick(); waitFor("Share")
        ui.onNodeWithText("Share").performClick(); waitFor("Share image"); shoot("share")
    }

    @Test fun moments() = open {
        meanwhile {
            val photos = listOf("glare", "tunic", "hades").joinToString("\n") { app.cover(it) }
            app.library.all().first { it.game.title == "Outer Wilds" }.current!!.sessions.single().let { app.library.updateSession(it.copy(photos = photos)) }
        }
        ui.atHome()
        ui.onNodeWithContentDescription("Profile").performClick(); waitFor("Search your notes"); ui.diary(); waitFor("Your picture 1 of 3"); shoot("diary-moments")
        ui.onNodeWithContentDescription("Your picture 1 of 3").press(ui); waitFor("Close"); shoot("moment")
        ui.onNodeWithContentDescription("Close").performClick(); ui.waitForIdle()
        ui.cover("Outer Wilds").performClick(); waitFor("Edit session"); shoot("session-moments")
        androidx.test.espresso.Espresso.pressBack(); ui.waitForIdle()
        ui.onNodeWithContentDescription("Home").performClick(); ui.atHome(); ui.toLibrary()
        ui.cover("Outer Wilds").performClick(); waitFor("More options")
        ui.onNode(hasText("Your log")).press(ui); waitFor("Story")
        ui.onNodeWithText("Story").press(ui); waitFor("Your picture 1 of 3"); ui.onNodeWithContentDescription("Your picture 1 of 3").performScrollTo(); shoot("game-moments")
    }

    @Test fun lists() = open {
        meanwhile { app.library.all().forEachIndexed { i, e -> app.library.setLists(e.game.id, listOf("Co-op", "Cozy").take(i % 3)) } }
        ui.atHome()
        ui.onNodeWithContentDescription("Library").performClick(); waitFor("Find in your library"); ui.bar("Cozy"); shoot("library-lists")
        ui.cover("Celeste").performClick()
        waitFor("More options")
        ui.shelves(); waitFor("Lists"); shoot("game-lists")
        ui.onNode(hasText("Lists", substring = true)).performClick(); waitFor("New list"); shoot("lists")
    }

    @Test fun sorting() = open(full = false) {
        meanwhile {
            app.library.addFromSteam(listOf(SteamGame(1, "Hollow Knight", 2460, 0, 1_700_000_000), SteamGame(2, "Braid", 300, 0, 1_500_000_000)))
            app.library.all().first().game.let { app.library.update(it.copy(coverFile = app.cover("hollow-knight"))) }
        }
        ui.atHome()
        ui.onNodeWithContentDescription("Library").performClick(); waitFor("to sort"); shoot("library-sort")
        ui.onNodeWithText("2 played games to sort").performClick(); waitFor("Dropped"); shoot("sort")
    }

    @Test fun phone() {
        app.phone.on = true
        val icon = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF2E7D6B.toInt()) }
        app.phone.installed = listOf(
            InstalledApp("a", "Balatro", true, icon, 2490, System.currentTimeMillis()), InstalledApp("b", "Monument Valley 3", true, icon, 140, System.currentTimeMillis() - 9_000_000_000),
            InstalledApp("c", "Threes", true, icon, 0, 0),
        )
        open(full = false) {
            ui.atHome()
            ui.onNodeWithContentDescription("Settings").performClick(); waitFor("Games on this phone")
            ui.onNodeWithText("Games on this phone").press(ui); waitFor("Pick the games to count"); shoot("settings-phone")
            ui.onNodeWithText("Add games").press(ui)
            waitFor("Monument"); ui.onNodeWithText("Pick played").performClick(); shoot("phone")
            ui.onNodeWithText("Add 2 games").performClick()
            waitFor("2 games added")
            ui.onNodeWithContentDescription("Back").press(ui)
            ui.atHome(); shoot("playing-phone")
        }
    }

    @Test fun deleting() = open {
        ui.atHome()
        ui.onNodeWithContentDescription("Settings").performClick(); ui.more(); shoot("settings-more"); waitFor("Delete games")
        ui.onNodeWithText("Delete games").press(ui); waitFor("Delete entire library"); shoot("settings-data")
        ui.onNodeWithText("Delete entire library").press(ui); waitFor("all 6 games"); shoot("delete-all")
    }

    @Test fun review() = open {
        ui.atHome()
        ui.onNodeWithContentDescription("Library").performClick(); waitFor("Celeste")
        ui.cover("Celeste").performClick(); waitFor("More options")
        ui.onNode(hasText("Chapter 7", substring = true) and hasClickAction()).press(ui)
        waitFor("Done"); shoot("review")
    }

    @Test fun reviewEmpty() {
        app.cover("glare")
        open {
            meanwhile { app.library.all().first().let { app.library.update(it.game.copy(coverFile = "glare.png")) } }
            ui.atHome(); ui.toLibrary()
            ui.cover("Outer Wilds").performClick(); waitFor("More options")
            ui.onNode(hasText("Write a review") and hasClickAction()).press(ui)
            waitFor("What stayed"); shoot("review-empty")
        }
    }

    @Test fun automatic() = open {
        meanwhile {
            app.library.all().forEachIndexed { i, e -> app.library.update(e.game.copy(traits = listOf("Co-op", "Cozy|Pixel art", "Difficult|Metroidvania", "", "Roguelike", "Co-op|Story rich")[i], typicalHours = listOf(7, 24, 60, 9, 26, null)[i])) }
        }
        ui.atHome()
        ui.onNodeWithContentDescription("Library").performClick(); waitFor("Find in your library"); shoot("library")
        ui.onNodeWithContentDescription("Sort and filter").performClick(); waitFor("Usual length"); shoot("automatic")
        ui.onAllNodes(hasText("Indie 4")).onLast().press(ui); waitFor("Hades"); shoot("library-genre")
    }

    /** Local pictures stand in for the stores' own. */
    @Test fun about() {
        val server = FakeRawg()
        app.storesUrl = server.url
        val art = listOf("outer-wilds", "celeste", "hollow-knight", "balatro", "hades").map { "file://" + app.covers.file(app.cover(it)).path }
        server.routes["/autocomplete/"] = """{"success":true,"data":[{"id":7,"name":"Tunic"}]}"""
        server.routes["/grids/"] = art.joinToString(",", """{"success":true,"data":[""", "]}") { """{"url":"$it"}""" }
        aboutPages()
        server.stop()
    }

    private fun aboutPages() = open {
        meanwhile {
            val shots = listOf("glare", "hades", "tunic", "celeste").joinToString("\n") { "file://" + app.covers.file(app.cover(it)).path }
            app.library.all().filter { it.game.title in setOf("Tunic", "Celeste") }.forEach {
                app.library.update(it.game.copy(
                    about = "Explore a land filled with lost legends, ancient powers, and ferocious monsters in an isometric action game about a small fox on a big adventure. " +
                        "Stranded in a ruined land, and armed with only your own curiosity, you will confront colossal beasts, collect strange and powerful items, and unravel long-lost secrets.",
                    screenshots = shots, typicalHours = 9, aboutSource = Source.STEAM, aboutLink = "https://store.steampowered.com/app/553420", aboutAskedAt = 1,
                ))
            }
            app.settings.setGridKey("k")
        }
        ui.atHome()
        ui.onNodeWithContentDescription("Library").performClick(); waitFor("Celeste")
        ui.cover("Celeste").performClick()
        waitFor("More options"); shoot("about-played")
        ui.onNodeWithContentDescription("Back").performClick()
        waitFor("Find in your library")
        ui.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Tunic"))
        ui.onAllNodes(hasText("Tunic") and hasClickAction()).onFirst().performClick()
        waitFor("Read more"); shoot("about")
        // Below the words, not over them.
        val words = ui.onNode(hasText(app.library.let { l -> meanwhile { l.all() }.single { it.game.title == "Tunic" }.game.about.take(30) }, substring = true)).fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue(ui.onNodeWithText("Read more").fetchSemanticsNode().boundsInRoot.top >= words.bottom - 1)
        ui.onNodeWithText("Read more").press(ui); waitFor("Show less"); shoot("about-whole")
        ui.onNodeWithContentDescription("Screenshot 2 of 4").press(ui)
        shoot("about-shots")
        waitFor("Close")
        shoot("screenshot")
        ui.onNodeWithContentDescription("Close").performClick()
        ui.onNodeWithContentDescription("More options").performClick(); waitFor("Remove description"); shoot("game-menu")
        ui.onNodeWithText("Edit details").performClick(); waitFor("Usual length"); ui.onNodeWithText("Change cover").performScrollTo(); shoot("details-more")
        ui.onNodeWithText("Change cover").performClick(); waitFor("SteamGridDB"); shoot("cover")
        meanwhile { app.settings.setGridKey("") }
    }

    @Test fun widget() = meanwhile {
        app.library.replaceAll(app.sampleLibrary())
        val lead = app.library.all().first { it.game.title == "Outer Wilds" }
        val art = BitmapFactory.decodeFile(app.covers.file(lead.game.coverFile!!).path)
        listOf("widget" to HomeWidget.views(app, lead, art), "widget-empty" to HomeWidget.views(app, null, null)).forEach { (name, views) ->
            val view = views.apply(app, FrameLayout(app))
            view.measure(View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(280, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, 640, 280)
            val image = Bitmap.createBitmap(640, 280, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(image))
            File("build/screens/${look.name.lowercase()}").mkdirs()
            File("build/screens/${look.name.lowercase()}/$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** Icons and nothing at all: what mobile and hand-entered games look like before they have a cover. */
    @Test fun iconsOnly() = open {
        meanwhile {
            val all = app.library.all()
            fun keep(entry: GameEntry, icon: Bitmap?, change: (Game) -> Game = { it }) = meanwhile {
                app.library.update(change(entry.game).copy(coverFile = null, iconFile = icon?.let(app.covers::saveIcon)))
            }
            keep(all[0], icon("celeste", false))
            keep(all[1], icon("balatro", true))
            keep(all[2], null)
            // Out of focus, a screenshot gives the icon a room of its own.
            keep(all[3], icon("tunic", false)) { it.copy(screenshots = "file://" + app.covers.file(app.cover("outer-wilds")).path, aboutSource = Source.APPLE) }
        }
        ui.atHome(); shoot("icon-playing")
        ui.onNodeWithContentDescription("Library").performClick(); waitFor("Find in your library"); shoot("icon-library")
        ui.cover("Celeste").performClick(); waitFor("More options"); shoot("icon-game")
        ui.onNode(hasText("Chapter 7", substring = true) and hasClickAction()).press(ui); waitFor("Done"); shoot("icon-review")
    }

    private fun icon(name: String, cutOut: Boolean): Bitmap {
        val art = BitmapFactory.decodeFile(app.covers.file(app.cover(name)).path)
        val side = minOf(art.width, art.height)
        val square = Bitmap.createScaledBitmap(Bitmap.createBitmap(art, 0, (art.height - side) / 2, side, side), 288, 288, true)
        if (!cutOut) return square
        return Bitmap.createBitmap(288, 288, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawCircle(144f, 144f, 140f, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) })
        }
    }
}

// One class for each look, so that they can run side by side.
class DarkScreensTest : ScreensTest(Look.DARK)
class LightScreensTest : ScreensTest(Look.LIGHT)
class LargeTextScreensTest : ScreensTest(Look.LARGE_TEXT)
class DarkExtrasTest : ExtrasTest(Look.DARK)
class LightExtrasTest : ExtrasTest(Look.LIGHT)
class LargeTextExtrasTest : ExtrasTest(Look.LARGE_TEXT)
class TabletTest : ExtrasTest(Look.TABLET)
