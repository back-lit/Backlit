package app.backlit

import android.app.job.JobScheduler
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.*
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Drives the real activity, view model and database. Only RAWG is a stand-in. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class FlowTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<TestApp>()

    /** The file provider remembers the first test's folders for good. On a phone they never change. */
    @Before fun forgetFolders() {
        androidx.core.content.FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }.let { (it.get(null) as MutableMap<*, *>).clear() }
    }

    @Before fun settings() = meanwhile {
        app.settings.setRawgKey("")
        app.settings.setTheme(ThemeChoice.DARK)
        app.settings.setLastPlatform("")
        app.settings.disconnectSteam()
        app.settings.setBackupFolder("")
        app.settings.setGoal(0)
        app.settings.setPhoneReadTo(0)
        app.settings.setWelcomed(true)
        app.settings.setTab("")
        app.settings.setView(LibraryView.SMALL); app.settings.setOrder(""); app.settings.setBanner(null)
        app.settings.setRoom(RoomChoice.LAMPS)
        app.settings.setTimer(null); app.settings.setSales(false); app.settings.setXbox("", ""); app.settings.setRetro("", ""); app.settings.setBackupFile("")
        Extra.entries.forEach { app.settings.setShown(it, true) }
    }

    private fun waitFor(text: String) = try {
        ui.waitUntil(8_000) { ui.onAllNodes(hasText(text, substring = true) or hasContentDescription(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }
        ui.waitForIdle() // Let the screen that is leaving finish, so it does not take the next tap.
    } catch (e: Throwable) {
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/screens/stalled/flow.png")
        throw e
    }

    private fun tap(text: String) {
        waitFor(text)
        ui.onNode(hasText(text) and hasClickAction()).let { if (it.scrolls()) it.press(ui) else it.performClick() }
    }

    /** A tap ends the moment a finished game gets. */
    private fun over() { ui.onNode(hasContentDescription("moved to Finished", substring = true)).performClick(); ui.waitUntil(8_000) { ui.waitForIdle(); ui.onAllNodes(hasContentDescription("moved to Finished", substring = true)).fetchSemanticsNodes().isEmpty() } }

    private fun type(label: String, text: String) = ui.onNode(hasText(label) and hasSetTextAction()).performTextInput(text)
    private fun only() = meanwhile { app.library.all().single() }

    @Test fun `add by hand, log in two taps, finish, delete and undo`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            ui.atHome()
            tap("Add a game")
            // No store answers here, and that is no reason not to add a game.
            type("Search by title", "Outer Wilds")
            tap("Add manually")
            waitFor("Enter a game")
            tap("Next")
            waitFor("Add to Playing")
            type("Platform", "PC")
            ui.onNode(hasText("Add to Playing")).press(ui)
            // The search stays, for whoever adds several, and the game is one tap away.
            waitFor("Outer Wilds added"); tap("Open")
            waitFor("More options")
            assertEquals("PC", only().current!!.playthrough.platform)
            ui.onAllNodes(hasText("playthrough", substring = true)).assertCountEquals(0)

            ui.onNodeWithContentDescription("Back").performClick(); waitFor("Search by title")
            ui.onNodeWithContentDescription("Back").performClick()
            ui.atHome()

            // Two taps from the Library.
            ui.toLibrary(); ui.onNode(hasText("Log") and hasClickAction()).performClick()
            waitFor("Save session")
            ui.onNode(hasText("Save session")).press(ui)
            waitFor("Session logged")
            assertEquals(60, only().current!!.minutes)

            // A rotation keeps an open sheet and what was typed in it.
            ui.toPlaying(); tap("Finish")
            waitFor("Move to Finished")
            ui.onNode(hasText("Review (optional)") and hasSetTextAction()).performScrollTo().performTextInput("Look up.")
            scenario.recreate()
            waitFor("Look up.")
            ui.onNode(hasContentDescription("Your rating") and SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
                .performSemanticsAction(SemanticsActions.SetProgress) { it(8.5f) }
            ui.onNode(hasText("Move to Finished")).press(ui)
            waitFor("moved to Finished, 8.5 out of 10"); over()
            waitFor("Nothing in Playing yet"); ui.onNodeWithContentDescription("Home").performClick(); ui.atHome()
            with(only()) {
                assertEquals(Shelf.FINISHED, game.shelf)
                assertEquals(85, game.tenths)
                assertEquals("Look up.", game.review)
                assertEquals(PlayState.FINISHED, playthroughs.single().playthrough.state)
                assertNotNull(playthroughs.single().playthrough.endedOn)
            }

            ui.onNodeWithContentDescription("Profile").performClick()
            waitFor("PC")
            ui.onNodeWithContentDescription("Library").performClick(); waitFor("Find in your library")
            ui.onNode(hasText("All", substring = true) and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Selected)).press(ui)
            ui.waitUntil(5_000) { ui.waitForIdle(); ui.onAllNodes(hasStateDescription("Finished, rated 8.5 out of 10")).fetchSemanticsNodes().isNotEmpty() }
            ui.onAllNodes(hasText("Outer Wilds") and hasClickAction()).onFirst().performClick()
            waitFor("Play again")
            ui.onNodeWithContentDescription("More options").performClick()
            tap("Delete game")
            waitFor("Outer Wilds deleted")
            assertEquals(0, meanwhile { app.library.all() }.size)
            tap("Undo")
            ui.waitUntil(5_000) { ui.waitForIdle(); meanwhile { app.library.all() }.size == 1 }
        }
    }

    @Test fun `a review saves on Done and on Back, and can be undone`() {
        meanwhile { app.library.add(Game(title = "Outer Wilds", shelf = Shelf.PLAYING), "PC") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            ui.atHome(); ui.toLibrary()
            ui.onAllNodes(hasText("Outer Wilds") and hasClickAction()).onFirst().performClick()
            waitFor("More options")
            ui.onNode(hasText("Write a review") and hasClickAction()).press(ui)
            waitFor("What stayed with you?")
            ui.onNode(hasSetTextAction()).performTextInput("Look up.")
            scenario.recreate()
            waitFor("Look up.")
            tap("Done")
            waitFor("Review saved")
            assertEquals("Look up.", only().game.review)
            tap("Undo")
            ui.waitUntil(5_000) { ui.waitForIdle(); only().game.review.isEmpty() }
            ui.onNode(hasText("Write a review") and hasClickAction()).press(ui)
            waitFor("What stayed with you?")
            ui.onNode(hasSetTextAction()).performTextInput("Again")
            ui.onNodeWithContentDescription("Back").performClick()
            ui.waitUntil(5_000) { ui.waitForIdle(); only().game.review == "Again" }
        }
    }

    @Test fun `search, add a result, and find it marked as owned`() {
        val server = FakeRawg(body = """{"results":[{"id":5,"slug":"tunic","name":"TUNIC","released":"2022-03-16","platforms":[{"platform":{"name":"PC"}}]}]}""")
        app.storesUrl = FakeRawg(body = """{"items":[{"type":"app","id":553420,"name":"TUNIC"}],"results":[]}""").url
        app.rawgUrl = server.url
        meanwhile { app.settings.setRawgKey("key") }
        ActivityScenario.launch(MainActivity::class.java).use {
            tap("Add a game")
            waitFor("Search by title")
            ui.onNode(hasSetTextAction()).performTextInput("tun")
            waitFor("TUNIC")
            ui.onNodeWithText("Don't see it? Add manually").assertIsDisplayed()
            ui.onAllNodes(hasText("RAWG", substring = true)).assertCountEquals(0)
            tap("TUNIC")
            tap("Backlog")
            tap("Add to Backlog")
            waitFor("TUNIC added"); tap("Open")
            waitFor("More options")
            ui.onAllNodes(hasText("RAWG", substring = true)).assertCountEquals(0)
            assertEquals(Shelf.BACKLOG, only().game.shelf)
            assertEquals(5L, only().game.rawgId)
            ui.onNodeWithContentDescription("Back").performClick(); waitFor("Search by title")
            ui.onNodeWithContentDescription("Back").performClick()
            ui.atHome(); waitFor("From your backlog")
            ui.onNodeWithContentDescription("Add a game").performClick()
            waitFor("Search by title")
            ui.onNode(hasSetTextAction()).performTextInput("tun")
            waitFor("In library")
            // The shops still answer when the key does not.
            server.status = 401
            ui.onNode(hasSetTextAction()).performTextInput("i")
            waitFor("RAWG refused your key"); waitFor("TUNIC")
        }
        server.stop()
    }

    @Test fun `connect Steam, pick a game, sync new time, disconnect`() {
        val server = FakeRawg(body = steamGames(600))
        app.steamUrl = server.url
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.atHome()
            tap("Add a game")
            tap("Import")
            tap("From Steam")
            waitFor("Profile link or Steam ID")
            ui.onNode(hasText("Steam key") and hasSetTextAction()).performScrollTo().performTextInput("k")
            ui.onNode(hasText("Profile link or Steam ID") and hasSetTextAction()).performScrollTo().performTextInput("76561190000000001")
            ui.onNode(hasText("Connect Steam")).press(ui)
            waitFor("Sync now")
            ui.onNode(hasText("Add games")).press(ui)
            waitFor("Portal")
            tap("Portal")
            tap("Add 1 game")
            waitFor("Sync now")
            assertEquals(600, only().current!!.minutes)
            server.body = steamGames(645)
            ui.onNode(hasText("Sync now")).press(ui)
            waitFor("Play time added for 1 game from Steam")
            assertEquals(645, only().current!!.minutes)
            ui.onNode(hasText("Disconnect")).press(ui)
            waitFor("Connect Steam")
            assertEquals(1, meanwhile { app.library.all() }.size)
        }
        server.stop()
    }

    @Test fun `allow usage access, add a phone game, and count what is played after`() {
        app.phone.installed = listOf(
            InstalledApp("com.balatro", "Balatro", true, null, 300, System.currentTimeMillis()),
            InstalledApp("com.mail", "Mail", false, null, 900, 0),
        )
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            ui.atHome()
            tap("Add a game")
            tap("Import")
            tap("From this phone")
            waitFor("Turn on usage access")
            app.phone.on = true
            scenario.moveToState(Lifecycle.State.CREATED).moveToState(Lifecycle.State.RESUMED)
            waitFor("Pick the games to count")
            ui.onNode(hasText("Add games")).press(ui)
            waitFor("Find in 1 game")
            tap("Show all apps")
            waitFor("Mail")
            tap("Balatro")
            tap("Add 1 game")
            waitFor("1 game added")
            assertEquals(300, only().current!!.minutes)
            assertEquals("com.balatro", only().game.phonePackage)

            // Ten minutes that ended just before the app was opened again.
            val now = System.currentTimeMillis()
            meanwhile { app.settings.setPhoneReadTo(now - 3_600_000) }
            app.phone.happened = listOf(
                UseEvent("com.balatro", now - 660_000, UseEvent.Kind.SHOWN), UseEvent("com.balatro", now - 60_000, UseEvent.Kind.HIDDEN),
            )
            scenario.moveToState(Lifecycle.State.CREATED).moveToState(Lifecycle.State.RESUMED)
            waitFor("Play time added for 1 game on this phone")
            assertEquals(310, only().minutes)
        }
    }

    @Test fun `sort played games one by one, and take the last one back`() {
        meanwhile {
            app.library.addFromSteam(listOf(SteamGame(1, "Portal", 600, 0, 1_600_000_000), SteamGame(2, "Braid", 300, 0, 1_500_000_000), SteamGame(3, "Fez", 0, 0, 0)))
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.onNodeWithContentDescription("Library").performClick()
            tap("2 played games to sort")
            waitFor("Portal")
            ui.onNode(hasContentDescription("Your rating") and SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
                .performSemanticsAction(SemanticsActions.SetProgress) { it(9f) }
            tap("Finished")
            waitFor("1 to sort")
            with(meanwhile { app.library.all() }.single { it.game.title == "Portal" }) {
                assertEquals(Shelf.FINISHED, game.shelf)
                assertEquals(90, game.tenths)
                assertEquals(1_600_000_000L / 86_400, playthroughs.single().playthrough.endedOn)
            }
            tap("Backlog")
            waitFor("All sorted")
            tap("Undo last")
            waitFor("Braid")
            tap("Undo last")
            waitFor("2 to sort")
            assertEquals(3, meanwhile { app.library.all() }.count { it.game.shelf == Shelf.BACKLOG && it.game.tenths == null })
        }
    }

    @Test fun `swipe between the tabs, and set a score by tenths`() {
        meanwhile { app.library.replaceAll(app.sampleLibrary()) }
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.atHome()
            ui.onRoot().performTouchInput { swipeLeft() }
            waitFor("Find in your library")
            // Above, a swipe turns to the next game being played.
            ui.onRoot().performTouchInput { swipe(Offset(width * .9f, height * .75f), Offset(width * .1f, height * .75f), 200) }
            waitFor("Search your notes")
            ui.onRoot().performTouchInput { swipeRight() }
            waitFor("Find in your library")
            ui.onAllNodes(hasText("Celeste") and hasClickAction()).onFirst().performClick()
            waitFor("More options")
            fun tenths() = meanwhile { app.library.all() }.single { it.game.title == "Celeste" }.game.tenths
            ui.rescore(); ui.onNodeWithContentDescription("A tenth higher").press(ui); assertEquals("Nothing until it is saved", 85, tenths()); ui.keep()
            ui.waitUntil(5_000) { ui.waitForIdle(); tenths() == 86 }
            // 73 of the row's 100 steps along.
            ui.rescore(); ui.onNodeWithContentDescription("Your rating").performTouchInput { click(Offset(width * .725f, centerY)) }; ui.keep()
            ui.waitUntil(5_000) { ui.waitForIdle(); tenths() == 73 }
            ui.rescore(); ui.onNodeWithContentDescription("Your rating").performTouchInput { swipe(Offset(width * .1f, centerY), Offset(width * .915f, centerY), 400) }; ui.keep()
            ui.waitUntil(5_000) { ui.waitForIdle(); tenths() == 92 }
            ui.rescore(); ui.onNodeWithContentDescription("Clear your rating").performClick(); ui.keep()
            ui.waitUntil(5_000) { ui.waitForIdle(); tenths() == null }
        }
    }

    @Test fun `swipe from game to game, and share one as an image`() {
        meanwhile { app.library.replaceAll(app.sampleLibrary()) }
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.atHome()
            ui.onNodeWithContentDescription("Library").performClick()
            tap("Hades")
            waitFor("3 of 6")
            ui.onRoot().performTouchInput { swipe(Offset(width * .9f, height * .4f), Offset(width * .1f, height * .4f), 300) }
            waitFor("4 of 6")
            ui.onNode(hasText("4 of 6")).assertIsDisplayed()
            ui.onAllNodes(hasContentDescription("More options")).assertCountEquals(1)
            ui.onNodeWithContentDescription("More options").performClick()
            tap("Share")
            waitFor("Share image")
            com.github.takahirom.roborazzi.captureScreenRoboImage("build/screens/before-share-game.png")
            ui.onNode(hasText("Share image")).press(ui)
            var sent: Intent? = null
            ui.waitUntil(8_000) { shadowOf(Looper.getMainLooper()).idle(); sent = shadowOf(app).nextStartedActivity; sent != null }
            val file = File(app.cacheDir, "share").listFiles()!!.single { it.name.startsWith("backlit-game-") }
            assertNotNull(BitmapFactory.decodeFile(file.path))
            file.copyTo(File("build/screens/shared-game.png"), overwrite = true)
        }
    }

    @Test fun `a reminder opens its game`() {
        meanwhile { app.library.replaceAll(app.sampleLibrary()) }
        val tunic = meanwhile { app.library.all() }.single { it.game.title == "Tunic" }.game.id
        ActivityScenario.launch<MainActivity>(Inside.own(app, Intent(app, MainActivity::class.java).putExtra(MainActivity.OPEN, tunic))).use { waitFor("More options"); waitFor("Tunic") }
    }

    @Test fun `make a list, set a goal, then delete the library and undo`() {
        meanwhile { app.library.replaceAll(app.sampleLibrary()) }
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.onNodeWithContentDescription("Library").performClick()
            tap("Tunic")
            ui.onNode(hasText("Other") and hasClickAction()).press(ui)
            tap("Lists")
            waitFor("New list")
            type("New list", "Cozy")
            ui.onNode(hasText("Save lists")).press(ui)
            ui.waitUntil(5_000) { ui.waitForIdle(); meanwhile { app.library.all() }.any { it.game.lists == "Cozy" } }
            ui.onNode(hasText("Other") and hasClickAction()).press(ui)
            waitFor("Lists, 1")
            androidx.test.espresso.Espresso.pressBack()
            ui.onNodeWithContentDescription("Back").performClick()
            waitFor("Find in your library")
            ui.bar("Cozy 1")
            ui.onNode(hasText("Cozy 1") and hasClickAction()).performClick()
            ui.waitUntil(5_000) { ui.waitForIdle(); ui.onAllNodes(hasText("Celeste")).fetchSemanticsNodes().isEmpty() }
            ui.onAllNodes(hasText("Tunic") and hasClickAction()).onFirst().assertIsDisplayed()

            ui.onNodeWithContentDescription("Profile").performClick()
            waitFor("Search your notes")
            ui.onNode(hasText("Statistics") and hasClickAction()).press(ui)
            waitFor("Goals")
            ui.onNode(hasText("New goal") and hasClickAction()).press(ui)
            waitFor("Save goal")
            ui.onNodeWithContentDescription("One more, Games").performClick()
            tap("Save goal")
            waitFor("Finish 13 games in"); waitFor("of 13")
            ui.onNodeWithContentDescription("Back").press(ui)

            waitFor("Profile")
            ui.onNodeWithContentDescription("Settings").performClick()
            ui.onNode(hasText("Delete games") and hasClickAction()).press(ui)
            waitFor("Delete entire library")
            ui.onNode(hasText("Delete entire library")).press(ui)
            waitFor("all 6 games")
            tap("Cancel")
            assertEquals(6, meanwhile { app.library.all() }.size)
            val before = meanwhile { app.library.all() }
            ui.onNode(hasText("Delete entire library")).press(ui)
            tap("Delete everything")
            waitFor("Library deleted")
            assertEquals(0, meanwhile { app.library.all() }.size)
            tap("Undo")
            ui.waitUntil(5_000) { ui.waitForIdle(); meanwhile { app.library.all() }.size == 6 }
            assertEquals(before.toSet(), meanwhile { app.library.all() }.toSet())
        }
    }

    @Test fun `Slate is the light until another is chosen, and can lend ratings each game's colour`() {
        // What a phone that has never opened these settings reads.
        assertEquals(LightChoice.SLATE, Preferences().light)
        val names = LightChoice.entries.map { it.name }
        assertEquals("Slate stands to the right of Graphite", names.indexOf("GRAPHITE") + 1, names.indexOf("SLATE"))
        fun saved() = meanwhile { app.settings.values.first() }
        meanwhile { app.library.replaceAll(app.sampleLibrary()); app.settings.setLight(LightChoice.SLATE); app.settings.setSpark(false) }
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.atHome()
            ui.onNodeWithContentDescription("Settings").performClick()
            tap("Look")
            waitFor("Ratings and progress")
            ui.onNode(hasText("Each game\u2019s color")).press(ui)
            ui.waitUntil(5_000) { ui.waitForIdle(); ui.onAllNodes(hasText("Each game\u2019s color") and isSelected()).fetchSemanticsNodes().isNotEmpty() }
            assertEquals(true, saved().spark)
            ui.onNode(hasText("Graphite")).press(ui)
            ui.waitUntil(5_000) { ui.waitForIdle(); ui.onAllNodes(hasText("Ratings and progress")).fetchSemanticsNodes().isEmpty() }
            ui.onNode(hasText("Slate")).press(ui)
            waitFor("Ratings and progress")
            assertEquals(LightChoice.SLATE, saved().light)
        }
        meanwhile { app.settings.setSpark(false) }
    }

    @Test fun `the year is read month by month, by hours and by games finished`() {
        val today = LocalDate.now()
        meanwhile { app.library.replaceAll(app.sampleLibrary()) }
        val year = YearReview(meanwhile { app.library.all() }, today.year)
        val month = today.month.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, java.util.Locale.getDefault())
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.atHome()
            ui.onNodeWithContentDescription("Profile").performClick()
            waitFor("Search your notes")
            ui.onNode(hasText("Statistics") and hasClickAction()).press(ui)
            waitFor("logged in ${today.year}")
            if (year.minutes > 0 && year.finishes > 0) {
                ui.onNode(hasText("Finished") and hasClickAction()).press(ui)
                waitFor("finished in ")
            }
            ui.onNode(hasContentDescription("$month, ", substring = true)).press(ui)
            waitFor("in $month")
        }
    }

    @Test fun `the backlog can be removed at once, from the library or the settings, and brought back`() {
        meanwhile {
            app.library.replaceAll(app.sampleLibrary())
            // A game with hours and a score goes too, and must come back whole.
            app.library.all().single { it.game.title == "Celeste" }.let { app.library.moveTo(it.game.id, Shelf.BACKLOG) }
        }
        fun all() = meanwhile { app.library.all() }
        val before = all()
        assertEquals(2, before.count { it.game.shelf == Shelf.BACKLOG })
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.atHome()
            ui.onNodeWithContentDescription("Library").performClick()
            waitFor("Find in your library")
            ui.onNodeWithContentDescription("Sort and filter").performClick()
            waitFor("Show as")
            // Only offered on the shelf it empties.
            ui.onAllNodes(hasText("Remove all backlog games")).assertCountEquals(0)
            androidx.test.espresso.Espresso.pressBack()
            ui.waitForIdle()
            ui.bar("Backlog 2"); tap("Backlog 2")
            ui.onNodeWithContentDescription("Sort and filter").performClick()
            waitFor("Show as")
            // It can be undone, so nothing is asked.
            ui.onNode(hasText("Remove all backlog games")).press(ui)
            waitFor("Backlog removed")
            assertEquals(before.filter { it.game.shelf != Shelf.BACKLOG }.toSet(), all().toSet())
            tap("Undo")
            ui.waitUntil(5_000) { ui.waitForIdle(); all().size == 6 }
            assertEquals(before.toSet(), all().toSet())

            ui.onNodeWithContentDescription("Home").performClick()
            ui.atHome()
            ui.onNodeWithContentDescription("Settings").performClick()
            ui.onNode(hasText("Delete games") and hasClickAction()).press(ui)
            waitFor("Remove 2 backlog games")
            ui.onNode(hasText("Remove 2 backlog games")).press(ui)
            ui.waitUntil(5_000) { ui.waitForIdle(); all().none { it.game.shelf == Shelf.BACKLOG } }
            assertEquals(4, all().size)
            // Long after the message is gone, the list of changes still has it.
            ui.onNode(hasText("Recent changes") and hasClickAction()).press(ui)
            waitFor("All its games deleted")
            ui.onAllNodes(hasText("Undo") and hasClickAction()).onFirst().press(ui)
            ui.waitUntil(5_000) { ui.waitForIdle(); all().size == 6 }
            assertEquals(before.toSet(), all().toSet())
        }
    }

    @Test fun `the widget opens straight into logging its game`() {
        meanwhile { app.library.replaceAll(app.sampleLibrary()) }
        val balatro = meanwhile { app.library.all() }.single { it.game.title == "Balatro" }.game.id
        ActivityScenario.launch<MainActivity>(Inside.own(app, Intent(app, MainActivity::class.java).putExtra(MainActivity.LOG, balatro))).use {
            waitFor("Save session")
            ui.onNode(hasText("Save session")).press(ui)
            waitFor("Session logged")
            assertEquals(2, meanwhile { app.library.entry(balatro)!! }.playthroughs.single().sessions.size)
        }
    }

    @Test fun `share the year as an image`() {
        meanwhile { app.library.replaceAll(app.sampleLibrary()) }
        val file = File(app.cacheDir, "share/backlit-${LocalDate.now().year}.png")
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.onNodeWithContentDescription("Profile").performClick()
            waitFor("Search your notes")
            ui.onNode(hasText("Statistics") and hasClickAction()).press(ui)
            waitFor("Share this year")
            com.github.takahirom.roborazzi.captureScreenRoboImage("build/screens/before-share.png") // Tests draw only when asked to.
            ui.onNodeWithContentDescription("Share this year").performClick()
            var sent: Intent? = null
            ui.waitUntil(8_000) { shadowOf(Looper.getMainLooper()).idle(); sent = shadowOf(app).nextStartedActivity; sent != null }
            assertEquals(Intent.ACTION_CHOOSER, sent!!.action)
            val image = BitmapFactory.decodeFile(file.path)
            assertNotNull(image)
            file.copyTo(File("build/screens/shared-year.png"), overwrite = true)
        }
    }

    @Test fun `the daily job reads the phone, and is scheduled only while needed`() {
        val jobs = app.getSystemService(JobScheduler::class.java)
        val now = System.currentTimeMillis()
        app.phone.on = true
        app.phone.happened = listOf(UseEvent("p", now - 1_260_000, UseEvent.Kind.SHOWN), UseEvent("p", now - 60_000, UseEvent.Kind.HIDDEN))
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.atHome()
            assertEquals(0, jobs.allPendingJobs.size)
            meanwhile { app.library.addFromPhone(listOf(PhoneGame("p", "Balatro", 0, now, null))) }
            ui.waitUntil(5_000) { ui.waitForIdle(); jobs.allPendingJobs.size == 1 }
        }
        meanwhile { app.settings.setPhoneReadTo(now - 7_200_000) }
        Robolectric.buildService(DailyJob::class.java).create().get().onStartJob(null)
        ui.waitUntil(5_000) { ui.waitForIdle(); meanwhile { app.library.all() }.single().minutes > 0 }
        assertEquals(20, only().minutes)
    }

    @Test fun `Steam is asked every few hours, so two evenings stay two entries`() {
        val jobs = app.getSystemService(JobScheduler::class.java)
        val evening = 1_790_000_000L
        val server = FakeRawg(); app.steamUrl = server.url
        fun total(minutes: Int, at: Long) { server.routes["/GetOwnedGames/"] = """{"response":{"game_count":1,"games":[{"appid":400,"name":"Portal","playtime_forever":$minutes,"rtime_last_played":$at}]}}""" }
        fun look(minutes: Int) {
            Robolectric.buildService(TimeJob::class.java).create().get().onStartJob(null)
            ui.waitUntil(5_000) { ui.waitForIdle(); only().minutes == minutes }
        }
        total(0, 0)
        meanwhile { app.library.add(Game(title = "Portal", shelf = Shelf.PLAYING, steamAppId = 400), "PC"); app.settings.connectSteam("k", "76561190000000001"); app.settings.setSteamSyncedAt(System.currentTimeMillis()) }
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.atHome(); ui.toLibrary(); waitFor("Add a note")
            ui.waitUntil(5_000) { ui.waitForIdle(); jobs.allPendingJobs.any { it.id == 2 } }
            assertEquals(3_600_000L, jobs.getPendingJob(2)!!.intervalMillis)
            total(50, evening); look(50)
            total(140, evening + 86_400); look(140)
            assertEquals(listOf(50, 90), only().playthroughs.single().sessions.sortedBy { it.playedOn }.map { it.minutes })
            meanwhile { app.settings.disconnectSteam() }
            ui.waitUntil(5_000) { ui.waitForIdle(); jobs.getPendingJob(2) == null }
        }
        server.stop()
    }

    private fun steamGames(minutes: Int) =
        """{"response":{"game_count":1,"games":[{"appid":400,"name":"Portal","playtime_forever":$minutes,"playtime_2weeks":45,"rtime_last_played":1790000000}]}}"""

    @Test fun `the log on a game page is where a session can be corrected`() {
        meanwhile { app.library.replaceAll(app.sampleLibrary()) }
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.onNodeWithContentDescription("Library").performClick()
            tap("Celeste")
            waitFor("More options")
            ui.onNode(hasText("Your log")).press(ui)
            waitFor("Before logging")
            ui.onNode(hasText("Core, done") and hasClickAction()).press(ui)
            waitFor("Delete session")
        }
    }

    private fun cover(title: String) = ui.onNode(hasContentDescription(title) and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.ToggleableState))

    @Test fun `the tour fills a new library, once`() {
        val server = FakeRawg().also { it.routes["/storesearch/"] = """{"total":1,"items":[{"type":"app","name":"TUNIC","id":553420}]}""" }
        app.storesUrl = server.url
        meanwhile { app.settings.setWelcomed(false) }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitFor("Bring your games in")
            // Nowhere to go back to from here.
            ui.onAllNodes(hasContentDescription("Back")).assertCountEquals(0)
            tap("Next")
            waitFor("Which have you finished")
            cover("Portal 2").performClick()
            cover("Hades").performClick()
            waitFor("games finished")
            type("Search", "tunic")
            waitFor("Not here?")
            cover("Tunic").performScrollTo().performClick()
            ui.onNodeWithContentDescription("Clear").performClick()
            // Picks survive a rotation.
            scenario.recreate()
            waitFor("games finished")
            ui.onNode(hasText("3", substring = true) and hasText("games finished", substring = true)).assertIsDisplayed()
            tap("Next")
            waitFor("What are you playing now")
            ui.onAllNodes(hasContentDescription("Hades")).assertCountEquals(0)
            type("Search", "Zelda on my old console")
            waitFor("Nothing found under this title")
            ui.onNode(hasText("Add Zelda on my old console")).performClick()
            waitFor("game in progress")
            tap("Next")
            waitFor("1 of 3")
            ui.onNode(hasContentDescription("Your rating") and SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
                .performSemanticsAction(SemanticsActions.SetProgress) { it(9f) }
            ui.waitForIdle()
            ui.onNodeWithContentDescription("A tenth higher").performClick()
            ui.waitForIdle()
            ui.onNode(hasText("Next game")).performClick()
            waitFor("2 of 3")
            tap("Skip")
            ui.atHome()
        }
        val all = meanwhile { app.library.all() }.associateBy { it.game.title }
        assertEquals(setOf("Portal 2", "Hades", "Tunic", "Zelda on my old console"), all.keys)
        assertEquals(91, all["Portal 2"]!!.game.tenths)
        assertEquals(Shelf.FINISHED, all["Hades"]!!.game.shelf)
        assertEquals(100, all["Hades"]!!.game.progress)
        assertEquals(Shelf.PLAYING, all["Zelda on my old console"]!!.game.shelf)
        // Someone who deletes everything later is not new.
        meanwhile { app.library.replaceAll(emptyList()) }
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.atHome()
            ui.onAllNodes(hasText("Bring your games in")).assertCountEquals(0)
        }
        server.stop()
    }

    @Test fun `the tour takes Steam games along, and can be opened again`() {
        val now = System.currentTimeMillis() / 1000
        val server = FakeRawg(body = """{"response":{"game_count":3,"games":[{"appid":400,"name":"Portal","playtime_forever":300,"rtime_last_played":${now - 9_000_000}},
            {"appid":4,"name":"Tunic","playtime_forever":90,"playtime_2weeks":90,"rtime_last_played":${now - 9000}},{"appid":5,"name":"Stray","playtime_forever":0}]}}""")
        app.steamUrl = server.url
        meanwhile { app.settings.connectSteam("k", "76561190000000001"); app.settings.setWelcomed(true) }
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.atHome()
            ui.onNodeWithContentDescription("Settings").performClick()
            waitFor("Take the tour again")
            ui.onNode(hasText("Take the tour again")).press(ui)
            waitFor("3 games found")
            ui.onNode(hasText("Put the rest of them in your backlog")).assertIsDisplayed()
            tap("Next")
            waitFor("Which have you finished")
            cover("Portal").performClick()
            tap("Next")
            // Played these two weeks, so it is taken to be on the go until the user says otherwise.
            waitFor("game in progress")
            cover("Tunic").performClick()
            waitFor("games in progress")
            tap("Next")
            waitFor("1 of 1")
            tap("Open your library")
            ui.waitUntil(5_000) { ui.waitForIdle(); meanwhile { app.library.all() }.size == 3 }
            ui.waitForIdle()
        }
        val all = meanwhile { app.library.all() }.associateBy { it.game.title }
        assertEquals(Shelf.FINISHED, all["Portal"]!!.game.shelf)
        assertEquals(300, all["Portal"]!!.minutes)
        assertEquals(Shelf.BACKLOG, all["Tunic"]!!.game.shelf)
        assertEquals(Shelf.BACKLOG, all["Stray"]!!.game.shelf)
        assertEquals(400L, all["Portal"]!!.game.steamAppId)
        server.stop()
    }

    @Test fun `shelf, progress and copy are one tap from the game page`() {
        meanwhile { app.library.replaceAll(app.sampleLibrary()) }
        fun game(title: String) = meanwhile { app.library.all() }.single { it.game.title == title }
        val wilds = game("Outer Wilds").game.id
        ActivityScenario.launch<MainActivity>(Inside.own(app, Intent(app, MainActivity::class.java).putExtra(MainActivity.OPEN, wilds))).use {
            waitFor("Set progress")
            ui.onNode(hasText("Playing") and hasClickAction() and SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Selected, true)).assertIsDisplayed()
            tap("Set progress")
            waitFor("How far in are you")
            // A drag from the top to the right is a quarter, and one back over the top stops at nothing.
            val ring = ui.onNode(hasContentDescription("Progress") and SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
            ring.performTouchInput { swipe(Offset(centerX + 10, 20f), Offset(right - 20, centerY), 300) }
            ui.waitForIdle()
            ui.onNode(hasStateDescription("25%")).assertIsDisplayed()
            ring.performTouchInput { swipe(Offset(right - 20, centerY), Offset(centerX - 60, 20f), 300) }
            ui.waitForIdle()
            ui.onNode(hasStateDescription("0%")).assertIsDisplayed()
            ring.performSemanticsAction(SemanticsActions.SetProgress) { it(60f) }
            ui.onNode(hasText("Save")).press(ui)
            waitFor("60% through")
            assertEquals(60, game("Outer Wilds").game.progress)

            ui.onNode(hasText("PC") and hasClickAction()).press(ui)
            waitFor("Owned as")
            ui.onNode(hasText("Switch")).press(ui)
            ui.onNode(hasText("Borrowed")).press(ui)
            ui.onNode(hasText("Save")).press(ui)
            waitFor("Borrowed")
            ui.waitUntil(5_000) { ui.waitForIdle(); game("Outer Wilds").game.ownership == Ownership.BORROWED }
            // The more exact name the game already had wins over the plain one.
            assertEquals("Nintendo Switch", game("Outer Wilds").platform)
            assertEquals("Nintendo Switch", game("Outer Wilds").current!!.playthrough.platform)

            ui.onNode(hasText("Backlog") and hasClickAction()).press(ui)
            ui.waitUntil(5_000) { ui.waitForIdle(); game("Outer Wilds").game.shelf == Shelf.BACKLOG }
            ui.onNode(hasText("Finished") and hasClickAction()).press(ui)
            waitFor("Move to Finished")
            ui.onNode(hasText("Move to Finished")).press(ui)
            waitFor("moved to Finished"); over()
            ui.waitForIdle(); assertEquals(100, game("Outer Wilds").game.progress)
            ui.onNode(hasText("Other") and hasClickAction()).press(ui)
            tap("Dropped")
            waitFor("What made you stop?")
            ui.onNode(hasText("Drop without a reason")).press(ui)
            ui.waitUntil(5_000) { ui.waitForIdle(); game("Outer Wilds").game.shelf == Shelf.DROPPED }
            waitFor("Dropped")
        }
    }

    @Test fun `a Steam game shows its achievements and who is playing`() {
        val server = FakeRawg()
        server.routes["/GetNumberOfCurrentPlayers/"] = """{"response":{"player_count":1092,"result":1}}"""
        server.routes["/GetPlayerAchievements/"] = """{"playerstats":{"achievements":[{"apiname":"A","achieved":1,"unlocktime":1700000000,"name":"Mica's Wrath","description":"Destroy the model rocket ship"},{"apiname":"B","achieved":0,"unlocktime":0,"name":"Hotshot","description":""}]}}"""
        server.routes["/GetGlobalAchievementPercentagesForApp/"] = """{"achievementpercentages":{"achievements":[{"name":"A","percent":"34.2"},{"name":"B","percent":0.4}]}}"""
        app.steamUrl = server.url
        val id = meanwhile {
            app.settings.connectSteam("k", "76561190000000001"); app.settings.setSteamSyncedAt(System.currentTimeMillis())
            app.library.add(Game(title = "Outer Wilds", shelf = Shelf.PLAYING, steamAppId = 753640), "PC")
        }
        ActivityScenario.launch<MainActivity>(Inside.own(app, Intent(app, MainActivity::class.java).putExtra(MainActivity.OPEN, id))).use {
            waitFor("playing on Steam right now")
            waitFor("1,092")
            ui.onNode(hasText("Achievements")).press(ui)
            waitFor("Mica's Wrath")
            waitFor("34% of players have it")
            waitFor("Not yet, under 1% of players have it")
        }
        server.stop()
    }

    @Test fun `someone with a library never sees the setup`() {
        meanwhile { app.settings.setWelcomed(false); app.library.replaceAll(app.sampleLibrary()) }
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.atHome()
            ui.waitUntil(5_000) { ui.waitForIdle(); meanwhile { app.settings.values.first() }.welcomed }
        }
    }

    @Test fun `hold a game to rate, move and log it, in every view`() {
        meanwhile { app.library.replaceAll(app.sampleLibrary()) }
        fun celeste() = meanwhile { app.library.all() }.single { it.game.title == "Celeste" }
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.atHome()
            ui.onNodeWithContentDescription("Library").performClick()
            waitFor("Celeste")
            LibraryView.entries.forEach { view ->
                ui.onNodeWithContentDescription("Sort and filter").performClick()
                waitFor("Show as")
                ui.onNode(hasText(view.label) and hasClickAction()).press(ui)
                ui.waitUntil(5_000) { ui.waitForIdle(); meanwhile { app.settings.values.first() }.view == view }
                ui.waitForIdle()
                ui.onAllNodes(hasText("Celeste") and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnLongClick)
                waitFor("Shelf")
                val score = 40 + view.ordinal * 10
                ui.onNode((hasText("Your rating") or hasText("Change your rating")) and hasClickAction()).press(ui); waitFor("Review (optional)")
                ui.score(score / 10f); ui.keep()
                ui.waitUntil(5_000) { ui.waitForIdle(); celeste().game.tenths == score }
                ui.waitForIdle()
            }
            ui.onAllNodes(hasText("Celeste") and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnLongClick)
            waitFor("Shelf")
            ui.onNode(hasText("Backlog") and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Selected)).press(ui)
            ui.waitUntil(5_000) { ui.waitForIdle(); celeste().game.shelf == Shelf.BACKLOG }
        }
    }

    @Test fun `the wishlist page counts down and switches its reminder`() {
        val today = LocalDate.now().toEpochDay()
        val id = meanwhile { app.library.add(Game(title = "Silksong", shelf = Shelf.WISHLIST, releasedOn = today + 74), "") }
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        fun game() = meanwhile { app.library.entry(id)!! }.game
        ActivityScenario.launch<MainActivity>(Inside.own(app, Intent(app, MainActivity::class.java).putExtra(MainActivity.OPEN, id))).use {
            waitFor("74")
            ui.onNode(hasText("Remind me that morning")).press(ui)
            ui.waitUntil(5_000) { ui.waitForIdle(); game().remind }
            // Only the reminder changed, so a date from RAWG may still move.
            assertEquals(false, game().releaseSet)
            ui.onNode(hasText("Remind me that morning")).press(ui)
            ui.waitUntil(5_000) { ui.waitForIdle(); !game().remind }
        }
    }

    @Test fun `a length typed in by hand stays, and is one tap from HowLongToBeat`() {
        val id = meanwhile { app.library.add(Game(title = "Baldur's Gate 3", shelf = Shelf.BACKLOG, typicalHours = 40, rawgId = 1), "") }
        ActivityScenario.launch<MainActivity>(Inside.own(app, Intent(app, MainActivity::class.java).putExtra(MainActivity.OPEN, id))).use {
            waitFor("Usually")
            waitFor("40")
            ui.onNodeWithContentDescription("More options").performClick()
            tap("Edit details")
            waitFor("Usual length")
            ui.onNode(hasText("Look it up on HowLongToBeat")).press(ui)
            assertEquals("https://howlongtobeat.com/?q=Baldur's%20Gate%203", shadowOf(app).nextStartedActivity.dataString)
            ui.onNode(hasText("Usual length in hours (optional)") and hasSetTextAction()).performScrollTo().performTextReplacement("68")
            ui.onNode(hasText("Save") and hasClickAction()).press(ui)
            waitFor("Your estimate")
            waitFor("68")
        }
        meanwhile {
            app.library.fillDetails(id, listOf(RawgGame(id = 1, name = "Baldur's Gate 3", playtime = 40)))
            assertEquals(68, app.library.entry(id)!!.game.typicalHours)
        }
    }

    private fun back() = ui.onNodeWithContentDescription("Back").press(ui)
    private fun until(ready: () -> Boolean) = ui.waitUntil(5_000) { ui.waitForIdle(); ready() }
    private fun game(title: String) = meanwhile { app.library.all() }.single { it.game.title == title }
    private fun timer() = meanwhile { app.settings.values.first() }.timer

    @Test fun `start the timer, stop it, and log its time with where you left off`() {
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        meanwhile { app.library.add(Game(title = "Outer Wilds", shelf = Shelf.PLAYING, typicalHours = 20), "PC") }
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.atHome(); ui.toLibrary(); waitFor("Start the timer")
            ui.onNodeWithContentDescription("Start the timer").performClick()
            waitFor("Stop and log")
            ui.onNodeWithContentDescription("Pause").performClick(); waitFor("Resume")
            meanwhile { app.settings.setTimer(timer()!!.copy(spent = 50 * 60_000L)) }
            waitFor("50:00")
            ui.onNodeWithText("Stop and log").performClick(); waitFor("Throw this time away")
            type("Where you left off (optional)", "At the Vessel")
            ui.onNode(hasText("Save session")).press(ui)
            waitFor("Session logged")
            assertEquals(50, only().minutes)
            assertNull(timer())
            ui.toPlaying(); waitFor("At the Vessel")
            waitFor("about 19")
        }
    }

    @Test fun `line up games, move them, and take one out`() {
        val ids = meanwhile { listOf("Tunic", "Fez", "Braid").map { app.library.add(Game(title = it)) } }
        meanwhile { app.library.add(Game(title = "Hades", shelf = Shelf.PLAYING), "PC") }
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("From your backlog"); ui.toPlaying(); tap("Up next"); waitFor("In your backlog")
            ids.zip(listOf("Tunic", "Fez", "Braid")).forEach { (_, name) -> ui.onNodeWithContentDescription("Add $name to Up next").press(ui); waitFor("Take $name out") }
            fun order() = meanwhile { app.library.all() }.upNext().map { it.game.title }
            until { order() == listOf("Tunic", "Fez", "Braid") }
            val moves = ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)).fetchSemanticsNodes().map { it.config[SemanticsActions.CustomActions] }.first { a -> a.any { it.label == "Move up" } }
            ui.runOnUiThread { moves.single { it.label == "Move up" }.action() }
            until { order() == listOf("Fez", "Tunic", "Braid") }
            // The handle, dragged down by one row.
            val row = ui.onNodeWithContentDescription("Take Fez out").fetchSemanticsNode().boundsInRoot
            ui.onRoot().performTouchInput { val x = row.right + 24.dp.toPx(); swipe(Offset(x, row.center.y), Offset(x, row.center.y + 100.dp.toPx()), 500) }
            until { order() == listOf("Tunic", "Fez", "Braid") }
            ui.onNodeWithContentDescription("Take Tunic out").performClick()
            until { order() == listOf("Fez", "Braid") }
        }
    }

    @Test fun `keep a checklist with a boss and a set`() {
        meanwhile { app.library.add(Game(title = "Hollow Knight", shelf = Shelf.PLAYING), "PC") }
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.atHome(); ui.toLibrary(); ui.onAllNodes(hasText("Hollow Knight") and hasClickAction()).onFirst().performClick(); waitFor("More options")
            ui.onNode(hasText("Checklist")).press(ui)
            tap("Boss"); type("Who to beat", "Hornet"); ui.onNodeWithContentDescription("Add to the checklist").performClick()
            waitFor("Not tried yet")
            tap("Died"); waitFor("1 try, 1 death"); tap("Died"); waitFor("2 tries, 2 deaths")
            ui.onNode(isToggleable() and hasContentDescription("Hornet")).press(ui)
            waitFor("Beaten on try 3")
            assertTrue(only().steps.single().let { it.done && it.doneOn != null })
            ui.onNode(hasText("Hornet") and hasClickAction()).press(ui); waitFor("The winning try")
            type("The winning try (optional)", "Stayed in the air"); ui.onNode(hasText("Save")).press(ui)
            waitFor("Stayed in the air")
        }
    }

    @Test fun `drop with a reason, and choose how a game is played`() {
        meanwhile { app.library.add(Game(title = "Anthem", shelf = Shelf.PLAYING), "PC") }
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.atHome(); ui.toLibrary(); ui.onAllNodes(hasText("Anthem") and hasClickAction()).onFirst().performClick(); waitFor("More options")
            ui.onNode(hasText("Playing") and hasClickAction()).press(ui); tap("Endless")
            until { only().game.status == Mode.ENDLESS }
            waitFor("Endless")
            tap("Other"); tap("Dropped"); waitFor("What made you stop?"); tap("Pushes spending")
            until { only().game.run { shelf == Shelf.DROPPED && dropReason == DropReason.SPENDING } }
        }
    }

    @Test fun `score parts and mood, and say what a copy cost`() {
        meanwhile { app.library.add(Game(title = "Celeste", shelf = Shelf.FINISHED, tenths = 80), "PC", 600) }
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("Home"); ui.onNodeWithContentDescription("Library").performClick(); tap("Celeste"); waitFor("More options")
            ui.onNode(hasText("Score its parts and mood")).press(ui); waitFor("How it feels")
            ui.onAllNodes(hasText("Score it")).onFirst().performClick(); ui.onNodeWithContentDescription("Story, half a point higher").performClick()
            ui.onNode(hasText("Tense")).press(ui); ui.onNode(hasText("Fast")).press(ui); ui.onNode(hasText("Save")).press(ui)
            until { only().game.run { storyTenths == 85 && moods == "Tense" && pace == Pace.FAST && tenths == 80 } }
            tap("Set copy"); waitFor("Your copy"); ui.onNode(hasText("Disc or cartridge")).press(ui); ui.onNode(hasText("Good")).press(ui)
            ui.onNode(hasText("Lent to (optional)") and hasSetTextAction()).performScrollTo().performTextInput("Sam")
            ui.onNode(hasText("What you paid (optional)") and hasSetTextAction()).performScrollTo().performTextInput("19,99")
            ui.onNode(hasText("Save")).press(ui)
            until { only().game.run { paid == 1999 && lentTo == "Sam" && condition == Condition.GOOD && ownership == Ownership.DISC } }
            ui.onNode(hasText("$1.99 an hour", substring = true)).performScrollTo()
        }
    }

    @Test fun `file an expansion under its main game`() {
        meanwhile { app.library.add(Game(title = "Elden Ring")); app.library.add(Game(title = "Elden Ring Nightreign")) }
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.atHome(); ui.onNodeWithContentDescription("Library").performClick(); tap("Elden Ring Nightreign"); waitFor("More options")
            ui.onNodeWithContentDescription("More options").performClick(); tap("Edit details"); waitFor("Belongs to another game"); ui.onNodeWithText("Belongs to another game").press(ui); waitFor("Belongs to")
            ui.onAllNodes(hasText("Elden Ring") and hasClickAction()).onLast().performClick()
            until { game("Elden Ring Nightreign").game.parentId == game("Elden Ring").game.id }
            back(); waitFor("Find in your library")
            until { ui.onAllNodes(hasText("Elden Ring Nightreign")).fetchSemanticsNodes().isEmpty() }
            tap("Elden Ring"); waitFor("Goes with it")
        }
    }

    @Test fun `set a challenge and give an award`() {
        meanwhile { listOf("Braid", "Limbo").forEach { app.library.add(Game(title = it, shelf = Shelf.FINISHED)) } }
        meanwhile { app.library.add(Game(title = "Fez", shelf = Shelf.PLAYING), "PC").let { app.library.logSession(it, java.time.LocalDate.now().toEpochDay(), 240, ""); app.library.endCurrent(it, PlayState.FINISHED, java.time.LocalDate.now().toEpochDay()) } }
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("Home"); ui.onNodeWithContentDescription("Profile").performClick(); waitFor("Search your notes")
            ui.onNode(hasText("Statistics") and hasClickAction()).press(ui); waitFor("New goal"); ui.onNode(hasText("New goal") and hasClickAction()).press(ui); waitFor("Save goal"); ui.onNode(hasText("Finish short games") and hasClickAction()).press(ui)
            ui.onNode(hasText("Save goal")).press(ui); waitFor("1 of 5")
            ui.onNode(hasText("Your awards") and hasClickAction()).press(ui); tap("Game of the year"); waitFor("Games you played in")
            ui.onAllNodes(hasText("Fez") and hasClickAction()).onLast().performClick()
            until { game("Fez").awards.singleOrNull()?.kind == AwardKind.GAME }
            waitFor("Best soundtrack")
        }
    }

    @Test fun `connect Xbox and RetroAchievements, and add what they know`() {
        val server = FakeRawg()
        app.linksUrl = server.url
        server.routes["/player/titleHistory"] = """{"xuid":"99","titles":[{"titleId":"1","name":"Halo Infinite","type":"Game","titleHistory":{"lastTimePlayed":"2026-05-01T20:00:00Z"}}]}"""
        server.routes["/player/stats"] = """{"statlistscollection":[{"stats":[{"name":"MinutesPlayed","titleid":"1","value":"754"}]}]}"""
        ActivityScenario.launch(MainActivity::class.java).use {
            tap("Add a game"); tap("Import"); tap("From Xbox"); waitFor("OpenXBL key")
            type("OpenXBL key", "key"); ui.onNode(hasText("Connect Xbox")).press(ui); waitFor("Sync now")
            tap("Add games"); tap("Halo Infinite"); tap("Add 1 game")
            until { meanwhile { app.library.all() }.singleOrNull()?.minutes == 754 }
            waitFor("Sync now"); tap("Disconnect"); waitFor("Connect Xbox"); back()
            server.body = """[{"GameID":319,"ConsoleID":3,"ConsoleName":"SNES","Title":"Chrono Trigger","ImageIcon":"/Images/1.png","ImageBoxArt":"/Images/2.png","LastPlayed":"2023-10-27 00:30:04","NumPossibleAchievements":77,"NumAchieved":23}]"""
            tap("Import"); tap("From RetroAchievements"); waitFor("Web API key"); type("User name", "me"); type("Web API key", "key"); ui.onNode(hasText("Connect RetroAchievements")).press(ui); waitFor("Sync now")
            tap("Add games"); waitFor("23 of 77"); tap("Chrono Trigger"); tap("Add 1 game")
            until { game("Chrono Trigger").game.retroDone == 23 }
        }
        server.stop()
    }

    private fun shelved() = meanwhile { app.library.all() }.associate { it.game.title to it.game.shelf }

    @Test fun `choose several games, then move, list and delete them together`() {
        meanwhile { listOf("Braid", "Limbo", "Inside", "Fez").forEach { app.library.add(Game(title = it, shelf = Shelf.BACKLOG)) } }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            ui.atHome(); ui.onNodeWithContentDescription("Library").performClick(); waitFor("Find in your library")
            fun hold(title: String) = ui.onNode(hasText(title) and hasClickAction()).performSemanticsAction(SemanticsActions.OnLongClick)
            hold("Braid"); waitFor("Select several games"); ui.onNode(hasText("Select several games")).press(ui)
            waitFor("1 game selected"); tap("Limbo"); waitFor("2 games selected"); tap("Fez"); tap("Fez"); waitFor("2 games selected")
            scenario.recreate(); waitFor("2 games selected")
            tap("Move"); waitFor("Move 2 games"); tap("Finished")
            waitFor("2 games moved to Finished")
            until { shelved() == mapOf("Braid" to Shelf.FINISHED, "Limbo" to Shelf.FINISHED, "Inside" to Shelf.BACKLOG, "Fez" to Shelf.BACKLOG) }
            tap("Undo"); until { shelved().values.all { it == Shelf.BACKLOG } }

            ui.onNodeWithContentDescription("Sort and filter").performClick(); waitFor("Show as"); ui.onNode(hasText("Select several games")).press(ui); waitFor("Tap the games you want")
            ui.onNode(hasText("Move")).assertIsNotEnabled()
            tap("Select all"); waitFor("4 games selected"); tap("Lists"); waitFor("New list"); type("New list", "Puzzles"); ui.onNode(hasText("Save lists")).press(ui)
            until { meanwhile { app.library.all() }.all { it.game.listNames == listOf("Puzzles") } }

            waitFor("Profile"); hold("Inside"); waitFor("Select several games"); ui.onNode(hasText("Select several games")).press(ui); tap("Fez"); waitFor("2 games selected")
            tap("Delete")
            until { shelved().keys == setOf("Braid", "Limbo") }
            tap("Undo"); until { shelved().size == 4 }

            // Back only stops choosing, and a tap opens a game again.
            hold("Inside"); waitFor("Select several games"); ui.onNode(hasText("Select several games")).press(ui); waitFor("1 game selected")
            androidx.test.espresso.Espresso.pressBack(); waitFor("Find in your library"); ui.onAllNodes(hasText("selected", substring = true)).assertCountEquals(0)
            tap("Inside"); waitFor("More options")
        }
    }

    @Test fun `hide what is not used, everywhere, and lose nothing`() {
        val id = meanwhile {
            app.library.add(Game(title = "Fez", shelf = Shelf.PLAYING, storyTenths = 80, moods = "Tense"), "PC").also {
                app.library.logSession(it, LocalDate.now().toEpochDay(), 60, ""); app.library.addStep(Step(gameId = it, kind = StepKind.QUEST, text = "Find the owl")); app.library.award(LocalDate.now().year, AwardKind.GAME, it)
            }
        }
        val before = meanwhile { app.library.entry(id) }!!
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.toPlaying(); waitFor("Find the owl"); ui.onNodeWithContentDescription("Settings").performClick(); waitFor("Everything"); ui.onNode(hasText("What to show") and hasClickAction()).press(ui); waitFor("deletes nothing")
            Extra.entries.forEach { ui.onNode(hasText(it.label) and isToggleable()).press(ui) }
            until { meanwhile { app.settings.values.first() }.hidden.size == Extra.entries.size }
            waitFor("${Extra.entries.size} hidden"); back(); waitFor("Find in your library")
            ui.onAllNodes(hasText("Find the owl")).assertCountEquals(0)
            ui.onNodeWithContentDescription("Profile").performClick(); waitFor("Search your notes"); ui.onNode(hasText("Statistics") and hasClickAction()).press(ui); waitFor("Recap"); waitFor("More appears here")
            ui.onAllNodes(hasText("under 10 hours", substring = true)).assertCountEquals(0)
            ui.onAllNodes(hasText("Your awards")).assertCountEquals(0); back(); waitFor("Search your notes")
            ui.toLibrary(); ui.onAllNodes(hasText("Fez") and hasClickAction()).onFirst().performClick(); waitFor("Your log")
            listOf("Checklist", "Your verdict").forEach { ui.onAllNodes(hasText(it)).assertCountEquals(0) }
            ui.onAllNodes(hasText("Tense", substring = true)).assertCountEquals(0); ui.onAllNodes(hasText("Score its parts and mood")).assertCountEquals(0)
        }
        assertEquals(before, meanwhile { app.library.entry(id) })
    }

    private fun share(subject: String?, text: String) = Intent(app, WishActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, text)

    @Test fun `share a Steam page, and it lands on the wishlist`() {
        val server = FakeRawg(body = """{"1145350":{"success":true,"data":{"name":"Hades II","release_date":{"date":"25 Sep, 2025"},"genres":[{"description":"Action"}]}}}""")
        app.storesUrl = server.url
        ActivityScenario.launch<WishActivity>(share("Hades II on Steam", "https://store.steampowered.com/app/1145350/Hades_II/")).use { scenario ->
            var page: android.app.Activity? = null; scenario.onActivity { page = it }
            waitFor("2025, Action"); ui.onNode(hasText("Add to wishlist")).press(ui)
            until { meanwhile { app.library.all() }.singleOrNull()?.game?.run { title == "Hades II" && shelf == Shelf.WISHLIST && priceId == 1145350L } == true }
            until { org.robolectric.shadows.ShadowToast.getTextOfLatestToast() == "Hades II is on your wishlist" }
            until { page!!.isFinishing }
        }
        ActivityScenario.launch<WishActivity>(share(null, "https://s.team/a/1145350")).use {
            waitFor("Already in your library, under Wishlist"); tap("Open it")
            until { shadowOf(app).peekNextStartedActivity()?.getLongExtra(MainActivity.OPEN, 0) == only().game.id }
        }
        server.stop()
    }

    @Test fun `share a page nobody knows, and put its title right`() {
        ActivityScenario.launch<WishActivity>(share("Ooblets news - Some site", "https://example.com/a")).use {
            waitFor("No store confirmed this title"); ui.onNode(hasText("Title") and hasSetTextAction()).performTextReplacement("Ooblets")
            ui.onNode(hasText("Add to backlog")).press(ui)
            until { meanwhile { app.library.all() }.singleOrNull()?.game?.run { title == "Ooblets" && shelf == Shelf.BACKLOG } == true }
        }
    }

    @Test fun `a shared title can be looked for in the search`() {
        meanwhile { app.settings.setRawgKey("k") }
        ActivityScenario.launch<MainActivity>(Inside.own(app, Intent(app, MainActivity::class.java).putExtra(MainActivity.FIND, "Tunic"))).use { waitFor("Add a game"); waitFor("Tunic") }
    }

    @Test fun `type a barcode and add the game it names`() {
        val server = FakeRawg(body = """{"code":"OK","items":[{"title":"Elden Ring - PlayStation 5 (Brand New)"}]}""")
        app.linksUrl = server.url
        ActivityScenario.launch(MainActivity::class.java).use {
            tap("Add a game"); waitFor("Scan a barcode"); ui.onNodeWithContentDescription("Scan a barcode").performClick(); waitFor("Take a photo of the barcode")
            type("Or type the number under it", "711719541028"); ui.onNode(hasText("Look it up")).press(ui)
            tap("Add manually"); waitFor("Enter a game"); waitFor("Elden Ring")
            tap("Next"); waitFor("Add to Playing"); waitFor("PlayStation")
            ui.onNode(hasText("Add to Playing")).press(ui)
            until { meanwhile { app.library.all() }.singleOrNull()?.game?.run { title == "Elden Ring" && barcode == "711719541028" && ownership == Ownership.DISC } == true }
        }
        server.stop()
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land") fun `a tablet shows two panes, and everything in them works`() {
        meanwhile { app.library.replaceAll(app.sampleLibrary()) }
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.toPlaying(); waitFor("Also playing")
            ui.onNodeWithContentDescription("Profile").performClick(); waitFor("Search your notes")
            ui.onNodeWithContentDescription("Library").performClick(); waitFor("Find in your library"); ui.onNode(hasText("All", substring = true) and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Selected)).performClick(); tap("Celeste"); waitFor("More options")
            ui.onNode(hasText("Your log")).performClick(); waitFor("Second playthrough")
            tap("Play again"); waitFor("Platform")
        }
    }

    @Test fun `a row can be pushed aside to log or move its game`() {
        meanwhile { app.library.replaceAll(app.sampleLibrary()); app.settings.setView(LibraryView.LIST) }
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.atHome(); ui.onNodeWithContentDescription("Library").performClick(); waitFor("Find in your library")
            fun push(title: String, by: Float) = ui.cover(title).performTouchInput { swipe(center, Offset(center.x + by * density, center.y), 300) }
            push("Balatro", 40f); ui.waitForIdle(); ui.onAllNodes(hasText("Save session")).assertCountEquals(0)
            push("Balatro", 110f); waitFor("Save session"); androidx.test.espresso.Espresso.pressBack(); ui.waitForIdle()
            push("Balatro", -110f); waitFor("Shelf"); androidx.test.espresso.Espresso.pressBack(); ui.waitForIdle()
            push("Tunic", 110f); waitFor("Platform"); androidx.test.espresso.Espresso.pressBack(); ui.waitForIdle()
            // The tabs stay where they are.
            waitFor("Find in your library")
        }
    }

    @Test fun `an entry is given its day, and part of another goes to a second day`() {
        val today = LocalDate.now().toEpochDay()
        meanwhile {
            val id = app.library.add(Game(title = "Portal", shelf = Shelf.PLAYING, steamAppId = 400), "PC")
            app.library.logSession(id, today, 190, "Chamber 9", source = "From Steam")
            app.library.updateSession(only().playthroughs.single().sessions.single().copy(since = today - 3))
        }
        fun sessions() = only().playthroughs.single().sessions.sortedBy { it.playedOn }
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.atHome(); ui.toLibrary(); ui.onAllNodes(hasText("Portal") and hasClickAction()).onFirst().performClick(); waitFor("More options")
            ui.onNode(hasText("Your log")).press(ui); ui.onNode(hasText("Exact day unknown", substring = true) and hasClickAction()).press(ui)
            waitFor("Which day was it?"); ui.onAllNodes(hasText("Yesterday") and hasClickAction()).onFirst().press(ui); ui.onNode(hasText("Great") and hasClickAction()).press(ui)
            ui.onNode(hasText("Save changes")).press(ui)
            until { sessions().single().let { it.since == null && it.playedOn == today - 1 && it.feel == Feel.GREAT && it.minutes == 190 } }
            ui.onNode(hasText("Chamber 9", substring = true) and hasClickAction()).press(ui); waitFor("Some of it was on another day")
            ui.onNode(hasText("Some of it was on another day")).press(ui); waitFor("On the other day"); ui.onNodeWithContentDescription("15 minutes less on the other day").press(ui)
            ui.onNode(hasText("Save changes")).press(ui)
            until { sessions().map { it.playedOn to it.minutes } == listOf(today - 2 to 80, today - 1 to 110) }
            assertEquals("Chamber 9", sessions().last().note)
            tap("Undo"); until { sessions().singleOrNull()?.minutes == 190 }
        }
    }
}
