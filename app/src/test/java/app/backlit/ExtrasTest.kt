package app.backlit

import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.test.espresso.Espresso
import app.backlit.data.*
import app.backlit.ui.BacklitTheme
import app.backlit.ui.FaintGames
import app.backlit.ui.FaintLines
import app.backlit.ui.FaintPeople
import app.backlit.ui.FaintPosts
import app.backlit.ui.Glow
import app.backlit.ui.ScoreNumeral
import app.backlit.ui.Waiting
import app.backlit.ui.exactly
import app.backlit.ui.rememberWait
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import org.junit.Test

/** What version 2.0 added, rendered with a library that uses all of it. */
abstract class ExtrasTest(private val look: Look) : Renders(look) {
    private val today = LocalDate.now()

    private fun rich() = meanwhile {
        val library = app.library
        val games = library.all().associate { it.game.title to it.game.id }
        val wilds = games.getValue("Outer Wilds"); val hades = games.getValue("Hades"); val balatro = games.getValue("Balatro"); val celeste = games.getValue("Celeste")
        app.settings.setLastPlatform("PC")
        library.setCollection(wilds) { it.copy(toExtras = 1800, progress = 60, paid = 2499, ownership = Ownership.DIGITAL, edition = "Archaeologist Edition") }
        library.setMode(balatro, Mode.ENDLESS); library.setMode(hades, Mode.PAUSED)
        library.addStep(Step(gameId = wilds, kind = StepKind.QUEST, text = "Reach the Quantum Moon"))
        library.addStep(Step(gameId = wilds, kind = StepKind.QUEST, text = "Find the Ash Twin Project", done = true, doneOn = today.toEpochDay() - 1))
        library.addStep(Step(gameId = wilds, kind = StepKind.BOSS, text = "The anglerfish", count = 7, deaths = 7, note = "Drift past with the engines off"))
        library.addStep(Step(gameId = wilds, kind = StepKind.COLLECTIBLE, text = "Nomai writings", count = 14, total = 40))
        library.setCollection(celeste) { it.copy(paid = 1999, storyTenths = 80, playTenths = 95, artTenths = 85, soundTenths = 90, toExtras = 850) }
        library.setFeel(celeste, listOf("Challenging", "Hopeful"), Pace.FAST)
        library.setCollection(hades) { it.copy(paid = 2450) }
        library.setDropReason(games.getValue("Hollow Knight"), DropReason.HARD)
        val add = { title: String, shelf: Shelf, art: String?, change: (Game) -> Game -> meanwhile { library.add(change(Game(title = title, shelf = shelf, coverFile = art?.let(app::cover)))) } }
        add("Elden Ring", Shelf.BACKLOG, null) { it.copy(year = 2022, genres = "RPG, Action", toExtras = 6100, coverUrl = "https://cdn.akamai.steamstatic.com/steam/apps/1245620/library_600x900.jpg", ownership = Ownership.SUBSCRIPTION, service = Service.GAME_PASS, leavesOn = today.plusDays(12).toEpochDay()) }
            .let { main -> library.queue(main, true); add("Shadow of the Erdtree", Shelf.BACKLOG, null) { it.copy(parentId = main, year = 2024, toExtras = 2400) } }
        library.queue(games.getValue("Tunic"), true)
        add("Portal 2", Shelf.BACKLOG, null) { it.copy(year = 2011, genres = "Puzzle", toExtras = 840, coverUrl = "https://cdn.akamai.steamstatic.com/steam/apps/620/library_600x900.jpg") }.let { library.queue(it, true) }
        add("The Witcher 3: Wild Hunt", Shelf.BACKLOG, null) { it.copy(year = 2015, genres = "RPG", toExtras = 6200, coverUrl = "https://cdn.akamai.steamstatic.com/steam/apps/292030/library_600x900.jpg") }
        add("Hollow Knight: Silksong", Shelf.WISHLIST, null) { it.copy(year = 2025, releasedOn = LocalDate.of(2025, 9, 4).toEpochDay(), price = 1599, fullPrice = 1999, currency = "USD") }
        val days = listOf(1 to 95, 2 to 130, 4 to 210, 8 to 60, 9 to 185, 15 to 240, 16 to 80, 22 to 150, 23 to 45, 30 to 120, 37 to 300, 44 to 90, 60 to 160, 95 to 200, 130 to 75, 170 to 220, 260 to 180)
        days.forEachIndexed { i, (ago, minutes) -> library.logSession(listOf(wilds, balatro, hades)[i % 3], today.toEpochDay() - ago, minutes, if (i == 0) "At the Vessel, need the coordinates" else "") }
        library.logSession(balatro, today.toEpochDay() - 380, 500, "")
        Thread.sleep(5)
        library.logSession(wilds, today.toEpochDay(), 35, "At the Vessel, need the coordinates")
        library.setMode(hades, Mode.PAUSED)
        val year = YearReview.years(library.all()).first()
        AwardKind.entries.zip(listOf(wilds, wilds, hades)).forEach { (kind, id) -> library.award(year, kind, id) }
        library.save(Challenge(kind = ChallengeKind.SHORT, target = 5, bound = 15, year = today.year))
        library.save(Challenge(kind = ChallengeKind.HOURS, target = 20, year = today.year))
    }

    private fun full(block: () -> Unit) = open(before = ::rich, block = block)
    private fun desc(text: String) = ui.onNodeWithContentDescription(text)
    private fun back() { ui.onNodeWithContentDescription("Back").press(ui); ui.waitForIdle() }
    private fun shelf(name: String) {
        ui.bar(name)
        ui.onAllNodes(hasText(name, substring = true) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).onFirst().performClick()
    }
    /** Below nothing it goes the other way. */
    private fun up(times: Int = 1): Unit = if (times < 0) repeat(-times) { ui.onRoot().performTouchInput { swipe(Offset(width * .75f, height * .3f), Offset(width * .75f, height * .85f), 600) }; ui.waitForIdle() } else repeat(times) { ui.onRoot().performTouchInput { swipe(Offset(width * .75f, height * .8f), Offset(width * .75f, height * .25f), 600) }; ui.waitForIdle() }

    @Test fun home() = full {
        ui.atHome(); shoot("n-home"); up(2); shoot("n-home-2"); up(-3)
        ui.toPlaying(); waitFor("Left off"); shoot("n-playing")
        up(2); shoot("n-playing-2")
        shelf("Backlog"); waitFor("Up next"); shoot("n-backlog")
        shelf("Wishlist"); waitFor("Tell me about sales"); shoot("n-wishlist")
        desc("Profile").performClick(); waitFor("Search your notes"); up(2); shoot("n-diary")
    }

    @Test fun timer() = open(before = { rich(); meanwhile { app.settings.setTimer(Running(app.library.all().first { it.game.title == "Outer Wilds" }.game.id, 0, 4_360_000)) } }) {
        ui.atHome(); ui.toLibrary(); waitFor("Stop and log"); shoot("n-timer-home"); ui.toPlaying(); waitFor("Stop and log"); shoot("n-timer")
        ui.onNodeWithText("Stop and log").performClick(); waitFor("Throw this time away"); shoot("n-timer-log")
    }

    @Test fun page() = full {
        ui.atHome(); ui.toLibrary()
        ui.onAllNodes(hasText("Outer Wilds") and hasClickAction()).onFirst().performClick(); waitFor("More options"); shoot("n-game")
        ui.onNode(hasText("Checklist")).press(ui); waitFor("Quantum Moon"); shoot("n-checklist")
        ui.onNode(hasText("The anglerfish") and hasClickAction() and !isToggleable()).press(ui); waitFor("The winning try"); shoot("n-boss")
        Espresso.pressBack(); ui.waitForIdle()
        ui.onNode(hasText("Digital")).press(ui); waitFor("Your copy"); shoot("n-copy")
        ui.onNode(hasText("Subscription")).press(ui); waitFor("Leaves on"); shoot("n-copy-pass")
        Espresso.pressBack(); ui.waitForIdle()
        menu("Edit details"); ui.onNodeWithText("Belongs to another game").press(ui); waitFor("Belongs to"); shoot("n-parent")
    }

    @Test fun verdict() = full {
        ui.atHome(); desc("Library").performClick()
        ui.onAllNodes(hasText("Celeste") and hasClickAction()).onFirst().performClick(); waitFor("More options")
        ui.onNode(hasText("Challenging", substring = true)).performScrollTo(); up(); shoot("n-verdict"); up(-1)
        ui.onNode(hasText("Challenging", substring = true) and hasClickAction()).press(ui); waitFor("How it feels"); shoot("n-parts")
    }

    @Test fun ahead() = full {
        ui.toPlaying(); ui.onNode(hasText("Up next") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick); waitFor("hours to go"); shoot("n-queue")
    }

    @Test fun drop() = full {
        ui.atHome(); desc("Library").performClick()
        ui.onAllNodes(hasText("Hades") and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnLongClick); waitFor("How you play it"); shoot("n-quick")
        ui.onAllNodes(hasText("Dropped") and hasClickAction()).onLast().performClick(); waitFor("What made you stop"); shoot("n-drop")
    }

    @Test fun lookingBack() = full {
        fun row(text: String) = ui.onNode(hasText(text) and hasClickAction()).press(ui)
        ui.atHome(); desc("Profile").performClick(); waitFor("Search your notes")
        row("Statistics"); waitFor("Recap"); row("Habits"); waitFor("is your day"); shoot("n-stats"); up(2); shoot("n-stats-2"); up(-9)
        row("Year"); waitFor("Recap"); shoot("n-year")
        ui.onNodeWithText("Goals").performScrollTo(); up(); waitFor("under 15 hours"); shoot("n-challenges")
        desc("New goal").press(ui); waitFor("Save goal"); shoot("n-challenge-new")
        Espresso.pressBack(); ui.waitForIdle()
        row("Your awards"); waitFor("Best soundtrack"); shoot("n-awards")
        row("Best soundtrack"); waitFor("Games you played in"); shoot("n-award-pick")
        Espresso.pressBack(); ui.waitForIdle(); waitFor("Recap")
        row("Recap"); waitFor("Card 1 of"); shoot("n-recap-1")
        val cards = ui.onAllNodes(hasContentDescription("Card ", substring = true)).fetchSemanticsNodes().first().config[SemanticsProperties.ContentDescription].first().substringAfter("of ").toInt()
        for (i in 2..cards) {
            ui.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("Backlit", substring = true))).performScrollToIndex(i - 1)
            waitFor("Card $i of"); shoot("n-recap-$i")
        }
    }

    @Test fun choosing() = full {
        ui.atHome(); desc("Library").performClick(); waitFor("Find in your library")
        ui.onAllNodes(hasText("Celeste") and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnLongClick); waitFor("Select several games"); shoot("n-held")
        ui.onNode(hasText("Select several games")).press(ui); waitFor("1 game selected")
        listOf("Hades", "Balatro").forEach { ui.onNode(hasText(it) and hasClickAction()).performClick() }; waitFor("3 games selected"); shoot("n-select")
        ui.onNode(hasText("Move") and hasClickAction()).performClick(); waitFor("Move 3 games"); shoot("n-select-move"); Espresso.pressBack(); ui.waitForIdle()
        ui.onNode(hasText("Lists") and hasClickAction()).performClick(); waitFor("New list"); shoot("n-select-lists"); Espresso.pressBack(); ui.waitForIdle()
        meanwhile { app.settings.setView(LibraryView.LIST) }; ui.waitForIdle(); shoot("n-select-list")
        shelf("Wishlist"); waitFor("Tell me about sales"); ui.onNode(hasText("Hollow Knight: Silksong") and isToggleable()).performClick(); shoot("n-select-wishlist")
        ui.onNode(hasText("Delete") and hasClickAction()).performClick(); waitFor("4 games deleted"); shoot("n-select-delete")
        meanwhile { app.settings.setView(LibraryView.SMALL) }
    }

    @Test fun shared() {
        val server = FakeRawg(body = """{"292030":{"success":true,"data":{"name":"The Witcher 3: Wild Hunt","release_date":{"date":"18 May, 2015"},"genres":[{"description":"RPG"}]}}}""")
        app.storesUrl = server.url
        fun from(subject: String, text: String) = Intent(app, WishActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, text)
        val page = from("The Witcher 3: Wild Hunt on Steam", "https://store.steampowered.com/app/292030/")
        open(start = page) { waitFor("2015, RPG"); shoot("n-shared") }
        open(before = ::rich, start = page) { waitFor("under Backlog"); shoot("n-shared-here") }
        server.stop()
        open(start = from("Ooblets - Some site", "https://example.com")) { waitFor("No store confirmed"); shoot("n-shared-unsure") }
    }

    @Test fun boxed() = open(before = { meanwhile {
        app.library.logSession(app.library.add(Game(title = "Trails in the Sky 2nd Chapter", shelf = Shelf.PLAYING, progress = 4, coverUrl = SteamGame(4225980).coverUrl), "PC"), today.toEpochDay(), 78, "")
    } }) { ui.toPlaying(); waitFor("4% through"); shoot("n-boxed") }

    /** Real games with a past: a series, old scores, a quiet game, and something from this day in other years. */
    private fun past() = meanwhile {
        val library = app.library
        val now = today.toEpochDay()
        library.deleteAll()
        suspend fun add(steam: Long, title: String, shelf: Shelf, year: Int, tenths: Int? = null, ago: Long? = null, minutes: Int = 600, note: String = "", change: (Game) -> Game = { it }): Long {
            val id = library.add(change(Game(title = title, year = year, shelf = shelf, coverUrl = SteamGame(steam).coverUrl, steamAppId = steam)), "PC")
            library.entry(id)!!.current?.let { library.updatePlaythrough(it.playthrough.copy(startedOn = now - (ago ?: 0))) }
            if (ago != null) library.logSession(id, now - ago, minutes, note)
            if (shelf == Shelf.FINISHED) library.endCurrent(id, PlayState.FINISHED, ago?.let { now - it })
            library.update(library.entry(id)!!.game.copy(tenths = tenths))
            return id
        }
        val year = now - today.minusYears(1).toEpochDay()
        add(883710, "Resident Evil 2", Shelf.FINISHED, 2019, 90, 420, 1080) { it.copy(series = "Resident Evil", genres = "Horror", igdbPlayers = 89, igdbVotes = 1400) }
        add(2050650, "Resident Evil 4", Shelf.BACKLOG, 2023) { it.copy(series = "Resident Evil", genres = "Horror") }
        val hades = add(1145360, "Hades", Shelf.PLAYING, 2020, 95, 47, 95) { it.copy(genres = "Action, Indie", others = 89, othersVotes = 3000) }
        add(1245620, "Elden Ring", Shelf.FINISHED, 2022, 70, year, 190, "Radahn on the ninth try, with every summon on the field") { it.copy(genres = "RPG", igdbPlayers = 95, igdbVotes = 2100) }
        add(504230, "Celeste", Shelf.FINISHED, 2018, 92, 400, 640) { it.copy(genres = "Platformer", review = "Chapter 7 took me two evenings and I grinned the whole way up.", others = 87, othersVotes = 2000) }
        val sky = add(4225980, "Trails in the Sky 2nd Chapter", Shelf.PLAYING, 2026, null, 1, 125, "In Grancel, before the tournament") { it.copy(genres = "RPG") }
        val witcher = add(292030, "The Witcher 3: Wild Hunt", Shelf.FINISHED, 2015, 95, 500, 5200) { it.copy(genres = "RPG", igdbPlayers = 93, igdbVotes = 4000) }
        library.rate(witcher, 86)
        library.replaceAll(library.all(), volumes = listOf("Resident Evil" to 1996, "Resident Evil 2" to 2019, "Resident Evil 3" to 2020, "Resident Evil 4" to 2023, "Resident Evil Requiem" to 2026).map { (t, y) -> Volume("Resident Evil", t, year = y) })
        listOf(Triple(1030300L, "Hollow Knight: Silksong", 12L), Triple(2379780L, "Balatro 2", 19L), Triple(1687950L, "Persona 6", 74L), Triple(1903340L, "Clair Obscur II", null)).forEach { (steam, title, days) ->
            library.add(Game(title = title, shelf = Shelf.WISHLIST, coverUrl = SteamGame(steam).coverUrl, steamAppId = steam, releasedOn = days?.let { now + it }), "")
        }
        check(hades != sky)
    }

    @Test fun past22() = open(before = ::past) {
        ui.atHome(); ui.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText("Still playing Hades", substring = true)); ui.waitForIdle(); shoot("p-quiet")
        desc("Library").performClick(); waitFor("Find in your library")
        desc("Sort and filter").performClick(); waitFor("New smart list"); ui.onNode(hasText("Series") and hasClickAction()).press(ui); waitFor("1 of 5 finished"); shoot("p-all-series")
        ui.onNode(hasText("Resident Evil") and hasClickAction()).performClick(); waitFor("In order of release"); shoot("p-series")
        ui.onAllNodes(hasText("Resident Evil 2") and hasClickAction()).onFirst().press(ui); waitFor("More options"); ui.onNode(hasText("2nd of 5", substring = true)).performScrollTo(); up(); shoot("p-game-series")
    }

    @Test fun calendar22() = open(before = ::past) {
        ui.atHome(); desc("Library").performClick(); waitFor("Find in your library")
        shelf("Wishlist"); waitFor("3 days set"); shoot("p-wishlist")
        ui.onNode(hasText("Release calendar") and hasClickAction()).performClick(); waitFor("No day yet"); shoot("p-releases")
    }

    @Test fun again22() = open(before = ::past) {
        fun row(text: String) = ui.onNode(hasText(text) and hasClickAction()).press(ui)
        waitFor("On this day"); shoot("p-home"); desc("Profile").performClick(); waitFor("Search your notes"); shoot("p-diary"); up(2); shoot("p-diary-end")
        // On a wide screen the calendar is always there.
        if (ui.onAllNodes(hasContentDescription("Previous month")).fetchSemanticsNodes().isEmpty()) {
            ui.onNode(SemanticsMatcher("chooses a day") { (if (SemanticsActions.OnClick in it.config) it.config[SemanticsActions.OnClick].label else null) == "Choose a day" }).performClick(); waitFor("Previous month"); shoot("p-diary-month")
            Espresso.pressBack(); ui.waitForIdle()
        }
        up(-9)
        row("Statistics"); waitFor("Taste"); row("Taste"); waitFor("average over"); shoot("p-taste"); ui.onNodeWithText("Second thoughts").performScrollTo(); up(); waitFor("still a"); shoot("p-taste-2")
    }

    private fun tidy() {
        past()
        meanwhile {
            val library = app.library
            val now = today.toEpochDay()
            val games = library.all().associate { it.game.title to it.game }
            suspend fun change(title: String, how: (Game) -> Game) = library.update(how(library.entry(games.getValue(title).id)!!.game))
            change("Trails in the Sky 2nd Chapter") { it.copy(links = "https://kiseki.fandom.com/wiki/Trails_in_the_Sky_SC Wiki\nhttps://mapgenie.io/trails Map") }
            change("Hades") { it.copy(ownership = Ownership.SUBSCRIPTION, service = Service.GAME_PASS) }
            change("Resident Evil 4") { it.copy(upNext = 1, toExtras = 960, platforms = "PC|PlayStation 5") }
            change("Celeste") { it.copy(ownership = Ownership.SUBSCRIPTION, service = Service.GAME_PASS) }
            library.add(Game(title = "Hades - Windows Edition", shelf = Shelf.FINISHED, tenths = 90, coverUrl = SteamGame(1145360).coverUrl, year = 2020), "Xbox Series X|S").let { library.logSession(it, now - 300, 640, "Hades down with the bow") ; library.endCurrent(it, PlayState.FINISHED, now - 300) }
            library.add(Game(title = "Tunic", shelf = Shelf.BACKLOG, platforms = "PC|Nintendo Switch", toExtras = 540, coverUrl = SteamGame(553420).coverUrl, year = 2022, genres = "Adventure"), "Nintendo Switch")
            library.save(SmartList(name = "Short on Switch", platforms = Platform.of("Nintendo Switch")!!.name, longest = 10, unplayed = true))
            library.save(Subscription(Service.GAME_PASS, 1199, since = now - 420))
            library.addStep(Step(gameId = games.getValue("Hades").id, kind = StepKind.QUEST, text = "Beat Hades with every weapon"))
        }
    }
    private fun menu(text: String) { desc("More options").performClick(); waitFor(text); ui.onAllNodesWithText(text).onLast().performClick(); ui.waitForIdle() }
    private fun tag(name: String) {
        waitFor("Find in your library"); ui.waitForIdle()
        val chip = ui.onAllNodes(hasText(name, substring = true) and hasClickAction())
        if (chip.fetchSemanticsNodes().isEmpty()) ui.bar(name)
        chip.onFirst().performClick(); ui.waitForIdle()
    }

    /** A series game the user does not have opens like any other. */
    @Test fun visit23() = open(before = ::tidy) {
        ui.atHome(); desc("Library").performClick(); waitFor("Find in your library")
        desc("Sort and filter").performClick(); waitFor("New smart list"); ui.onNode(hasText("Series") and hasClickAction()).press(ui); waitFor("1 of 5 finished")
        ui.onNode(hasText("Resident Evil") and hasClickAction()).performClick(); waitFor("In order of release"); shoot("q-series")
        ui.onNode(hasText("Resident Evil 3") and hasClickAction()).press(ui); waitFor("Not in your library"); shoot("q-visit")
        desc("More options").performClick(); waitFor("Not part of this series"); shoot("q-visit-menu"); Espresso.pressBack(); ui.waitForIdle()
        ui.onNodeWithText("Other shelf").performClick(); waitFor("Playing"); shoot("q-visit-shelf"); Espresso.pressBack(); ui.waitForIdle()
        ui.onNodeWithText("Add to wishlist").performClick(); ui.waitUntil(8_000) { ui.onAllNodesWithText("Not in your library").fetchSemanticsNodes().isEmpty() }
        waitFor("I have it now"); check(meanwhile { app.library.all() }.any { it.game.title == "Resident Evil 3" && it.game.shelf == Shelf.WISHLIST })
        shoot("q-visit-added"); back(); waitFor("In order of release")
    }

    @Test fun links23() = open(before = ::tidy) {
        ui.toPlaying(); waitFor("Wiki"); shoot("q-playing-links")
        ui.onNode(hasText("Trails in the Sky 2nd Chapter") and hasClickAction()).performClick(); waitFor("More options")
        menu("Edit details"); ui.onAllNodesWithText("Edit links").onLast().press(ui); waitFor("Address"); ui.onNodeWithText("Address").performTextInput("not a link"); ui.onNodeWithText("Add link").press(ui); waitFor("Enter a web address"); shoot("q-links")
        ui.onNode(hasText("not", substring = true) and hasSetTextAction()).performTextReplacement("gamefaqs.com/trails"); ui.onNode(hasText("Guide") and hasClickAction()).press(ui); ui.onNodeWithText("Add link").press(ui)
        ui.waitUntil(8_000) { meanwhile { app.library.all() }.any { it.game.linkList.size == 3 } }; ui.waitForIdle()
        ui.onNode(hasText("Edit links") and hasClickAction()).performScrollTo(); shoot("q-game-links")
    }

    @Test fun match23() {
        val stores = FakeRawg(); app.storesUrl = stores.url
        stores.routes["storesearch"] = """{"items":[{"type":"app","id":1145360,"name":"Hades"},{"type":"app","id":1145350,"name":"Hades II"},{"type":"app","id":504230,"name":"Hades' Star"}]}"""
        try { open(before = ::tidy) {
            ui.atHome(); desc("Library").performClick(); waitFor("Find in your library")
            ui.onAllNodes(hasText("Hades") and hasClickAction()).onFirst().press(ui); waitFor("More options"); shoot("q-game")
            menu("Edit details"); ui.onNodeWithText("Wrong game? Match it").press(ui); waitFor("Hades II"); shoot("q-match")
            ui.onNode(hasText("Hades II") and hasClickAction()).press(ui); waitFor("More options")
            ui.waitUntil(8_000) { meanwhile { app.library.all() }.any { it.game.title == "Hades" && it.game.matched && it.game.priceId == 1145350L } }
        } } finally { stores.stop() }
    }

    @Test fun merge23() = open(before = ::tidy) {
        ui.atHome(); desc("Library").performClick(); waitFor("may be here twice"); shoot("q-library")
        ui.onNode(hasText("may be here twice", substring = true) and hasClickAction()).press(ui); waitFor("Two games"); shoot("q-twins")
        ui.onNodeWithText("Combine").press(ui); waitFor("Which title and cover"); shoot("q-merge")
        ui.onAllNodesWithText("Combine").onLast().press(ui); waitFor("Nothing is here twice"); shoot("q-twins-none")
        check(meanwhile { app.library.all() }.count { it.game.title.startsWith("Hades") } == 1)
        back(); waitFor("Find in your library"); ui.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText("Tunic") and hasClickAction()); ui.onAllNodes(hasText("Tunic") and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnClick); waitFor("More options")
        menu("Edit details"); ui.onNodeWithText("Combine with another game").press(ui); waitFor("become one"); shoot("q-combine")
    }

    @Test fun smart23() = open(before = ::tidy) {
        ui.atHome(); desc("Library").performClick(); waitFor("Find in your library")
        tag("Short on Switch"); waitFor("Edit list"); shoot("q-smart")
        ui.onNodeWithText("Edit list").performClick(); waitFor("1 game now"); shoot("q-smart-form")
        ui.onNode(hasText("Up to 5 h") and hasClickAction()).press(ui); waitFor("0 games now")
        ui.onNodeWithText("Save list").performScrollTo(); shoot("q-smart-form-end"); ui.onNodeWithText("Save list").press(ui); ui.waitForIdle(); waitFor("Edit list"); shoot("q-smart-empty")
        tag("Short on Switch"); desc("Sort and filter").performClick(); waitFor("New smart list"); shoot("q-kinds")
        ui.onNode(hasText("New smart list") and hasClickAction()).press(ui); waitFor("Choose at least one rule"); shoot("q-smart-new")
    }

    @Test fun nearby23() = open(before = ::tidy) {
        ui.atHome(); desc("Library").performClick(); waitFor("Find in your library")
        ui.onAllNodes(hasText("Hades") and hasClickAction()).onFirst().press(ui); waitFor("More options"); ui.rescore()
        ui.onNode(hasText("Just below", substring = true)).performScrollTo(); shoot("q-nearby")
        Espresso.pressBack(); ui.waitForIdle(); back(); waitFor("Find in your library"); ui.onAllNodes(hasText("Celeste") and hasClickAction()).onFirst().press(ui); waitFor("More options"); ui.onNode(hasText("Chapter 7", substring = true) and hasClickAction()).press(ui); waitFor("Just below"); shoot("q-review")
    }

    @Test fun notes23() = open(before = ::tidy) {
        ui.atHome(); desc("Profile").performClick(); waitFor("Search your notes"); desc("Search your notes").performClick(); waitFor("Searches your reviews")
        ui.onNode(hasSetTextAction()).performTextInput("ha"); waitFor("Found"); ui.onNode(hasSetTextAction()).performTextReplacement("hades"); waitFor("Found 2 times"); shoot("q-notes")
        ui.onNode(hasText("with the bow", substring = true) and hasClickAction()).press(ui); waitFor("Search your notes"); shoot("q-notes-day")
        ui.onNode(hasText("with the bow", substring = true)).assertExists()
    }

    @Test fun worth23() = open(before = ::tidy) {
        ui.atHome(); desc("Profile").performClick(); waitFor("Search your notes")
        ui.onNode(hasText("Statistics") and hasClickAction()).press(ui); waitFor("Habits"); ui.onNode(hasText("Habits") and hasClickAction()).press(ui); waitFor("Subscriptions"); ui.onNode(hasText("for each hour", substring = true)).performScrollTo(); up(); shoot("q-worth")
        ui.onNodeWithText("Edit").press(ui); waitFor("Paid since"); shoot("q-worth-form")
    }

    /** A game's page in each moment, and one tap that logs. */
    @Test fun moments23() = open(before = { tidy(); meanwhile { app.library.all().map { it.game }.filter { it.steamAppId != null }.forEach { app.library.update(it.copy(steamAppId = null)) } } }) {
        ui.toPlaying(); waitFor("+1\u00A0h"); ui.onNodeWithContentDescription("Log 3\u00A0h for today").assertDoesNotExist()
        val before = meanwhile { app.library.all() }.sumOf { it.minutes }
        ui.onNodeWithText("+2\u00A0h").press(ui); waitFor("logged today"); shoot("r-logged")
        check(meanwhile { app.library.all() }.sumOf { it.minutes } == before + 120)
        ui.onNodeWithText("Undo").performClick(); ui.waitUntil(8_000) { meanwhile { app.library.all() }.sumOf { it.minutes } == before }
        fun page(title: String, name: String) {
            desc("Library").performClick(); waitFor("Profile")
            ui.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText(title) and hasClickAction())
            ui.onAllNodes(hasText(title) and hasClickAction()).onLast().performSemanticsAction(SemanticsActions.OnClick); waitFor("More options"); shoot("r-$name"); up(); shoot("r-$name-2"); back(); waitFor("Profile")
        }
        shelf("All"); waitFor("Last played"); page("Trails in the Sky 2nd Chapter", "playing"); page("Celeste", "finished"); page("Resident Evil 4", "backlog"); page("Hollow Knight: Silksong", "wish")
    }

    /** Evenings that were felt, one that nobody can place, and what a sync did. */
    private fun evenings() {
        tidy()
        meanwhile {
            val library = app.library
            val now = today.toEpochDay()
            val trails = library.all().first { it.game.title.startsWith("Trails") }.game.id
            listOf(Feel.FINE to 70, Feel.GREAT to 130, Feel.GREAT to 95, Feel.SLOG to 40, Feel.GREAT to 150).forEachIndexed { i, (feel, minutes) ->
                library.logSession(trails, now - 12 + i, minutes, listOf("Left Rolent for the capital", "", "The tournament. Joshua is better at this than he says", "Sewers, again", "")[i], source = "From Steam", feel = feel)
            }
            library.history.doing("Trails in the Sky 2nd Chapter", trails, say = { "Steam added ${exactly(it)}" }) { library.logSession(trails, now - 1, 190, "", source = "From Steam") }
            library.all().flatMap { it.playthroughs }.flatMap { it.sessions }.single { it.minutes == 190 && it.source == "From Steam" }.let { library.updateSession(it.copy(since = now - 4)) }
            library.history.doing("Celeste", null, about = trails, say = { "Rated 9.5" }) { library.rate(library.all().single { it.game.title == "Celeste" }.game.id, 95) }
        }
    }

    @Test fun log24() = open(before = ::evenings) {
        ui.atHome(); ui.toLibrary(); ui.onAllNodes(hasText("Trails", substring = true) and hasClickAction()).onFirst().performClick(); waitFor("More options")
        ui.onNodeWithText("Your log").press(ui); waitFor("Exact day unknown"); ui.onNode(hasText("Exact day unknown", substring = true)).performScrollTo(); up(); shoot("u-log")
        ui.onNode(hasText("Exact day unknown", substring = true) and hasClickAction()).press(ui); waitFor("Which day was it?"); shoot("u-open-day")
        ui.onNodeWithText("Some of it was on another day").press(ui); waitFor("On the other day"); ui.onNodeWithText("Other day").performScrollTo(); shoot("u-split")
        Espresso.pressBack(); ui.waitForIdle()
        ui.onNodeWithText("Story").press(ui); waitFor("better at this"); ui.onNode(hasText("Left Rolent", substring = true)).performScrollTo(); up(); shoot("u-story")
    }

    @Test fun changes24() = open(before = ::evenings) {
        ui.atHome(); desc("Settings").performClick(); waitFor("Recent changes")
        ui.onNode(hasText("Recent changes") and hasClickAction()).press(ui); waitFor("Rated 9.5"); ui.onNode(hasText("Backup") and hasClickAction()).performScrollTo(); shoot("u-changes")
        ui.onNode(hasText("Alerts") and hasClickAction()).press(ui); waitFor("Ask how it was"); shoot("u-alerts")
    }

    @Test fun find24() = open(before = ::tidy) {
        ui.atHome(); desc("Library").performClick(); waitFor("Find in your library")
        desc("Find in your library").performClick(); waitFor("Close search"); ui.onNode(hasSetTextAction()).performTextInput("evil"); waitFor("Resident"); shoot("u-find")
        desc("Close search").performClick(); waitFor("Find in your library"); meanwhile { app.settings.setView(LibraryView.LIST) }; ui.waitForIdle()
        ui.onAllNodes(hasText("Hades") and hasClickAction()).onFirst().performTouchInput { down(Offset(40f, centerY)); moveBy(Offset(60f, 0f)); moveBy(Offset(150f, 0f)) }; shoot("u-swipe")
        ui.onRoot().performTouchInput { up() }; ui.waitForIdle(); shoot("u-swiped")
    }

    /** Nobody answers, and the page says so. */
    @Test fun trouble24() = open(before = { meanwhile { app.library.deleteAll(); app.library.add(Game(title = "Hades", shelf = Shelf.PLAYING), "PC") } }) {
        ui.atHome(); ui.toLibrary(); ui.onAllNodesWithText("Hades").onFirst().performClick(); waitFor("could not be reached"); waitFor("Try again"); shoot("u-trouble")
    }

    /** Steam counts, so there is a note to add and nothing to log. */
    @Test fun counted23() = open(before = {
        tidy()
        meanwhile {
            app.settings.connectSteam("k", "76561190000000001"); app.settings.setSteamSyncedAt(System.currentTimeMillis())
            val trails = app.library.all().first { it.game.title.startsWith("Trails") }
            app.library.update(trails.game.copy(steamAppId = 251290, steamMinutes = trails.minutes)); app.library.logSession(trails.game.id, today.toEpochDay(), 95, "", source = "From Steam")
        }
    }) {
        ui.atHome(); ui.toLibrary(); waitFor("Add a note"); ui.onNodeWithContentDescription("Log session").assertDoesNotExist(); ui.onNodeWithContentDescription("Start the timer").assertDoesNotExist(); ui.toPlaying()
        waitFor("Add a note"); ui.onNodeWithText("Log session").assertDoesNotExist(); ui.onNodeWithContentDescription("Start the timer").assertDoesNotExist(); shoot("t-playing")
        ui.onNodeWithText("Add a note").press(ui); waitFor("Save note"); ui.onNode(hasSetTextAction()).performTextInput("Joined Agate at the inn"); shoot("t-note")
        ui.onNode(hasText("Save note")).press(ui); waitFor("Note saved"); waitFor("Joined Agate at the inn")
        ui.onAllNodes(hasText("Trails", substring = true) and hasClickAction()).onFirst().performClick(); waitFor("More options"); waitFor("Your log"); shoot("t-game")
        ui.onNodeWithText("Your log").press(ui); waitFor("Since yesterday"); up(); shoot("t-log")
        val said = meanwhile { app.library.all() }.flatMap { it.playthroughs }.flatMap { it.sessions }.single { it.source == "From Steam" }
        check(said.note == "Joined Agate at the inn" && said.minutes == 95)
        meanwhile { app.settings.disconnectSteam() }
    }

    /** What someone sees who has just begun. */
    @Test fun newcomer23() = open(before = { meanwhile { app.library.deleteAll(); app.library.logSession(app.library.add(Game(title = "Hades", year = 2020, genres = "Action", shelf = Shelf.PLAYING, coverUrl = SteamGame(1145360).coverUrl), "PC"), today.toEpochDay(), 45, "") } }) {
        ui.atHome(); shoot("s-home"); ui.toLibrary(); ui.onAllNodesWithText("Hades").onFirst().performClick(); waitFor("More options"); shoot("s-game"); back(); waitFor("Find in your library"); shoot("s-library"); desc("Profile").performClick(); waitFor("Search your notes"); up(); shoot("s-diary")
        ui.onNodeWithText("Goals").assertDoesNotExist(); ui.onNodeWithText("Ranking").assertDoesNotExist()
    }

    @Test fun widgets23() {
        tidy()
        val all = meanwhile { app.library.all() }
        val next = Releases(all, today.toEpochDay()).next!!
        val art = meanwhile { HomeWidget.cover(app, next) }
        listOf(
            "release" to HomeWidget.release(app, next, art, today), "release-empty" to HomeWidget.release(app, null, null, today), "queue" to HomeWidget.upNext(app, all.upNext().first(), art),
            "goal" to HomeWidget.goal(app, 7, 12, today.year), "goal-none" to HomeWidget.goal(app, 1, 0, today.year),
        ).forEach { (name, views) ->
            val view = views.apply(app, android.widget.FrameLayout(app))
            val d = app.resources.displayMetrics.density
            val w = ((if ("goal" in name) 200 else 300) * d).toInt(); val h = (76 * d).toInt()
            view.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(h, android.view.View.MeasureSpec.EXACTLY))
            view.layout(0, 0, w, h)
            val image = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(image))
            val to = java.io.File("build/screens/widgets").apply { mkdirs() }
            java.io.File(to, "$name-${this::class.simpleName}.png").outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    // Version 2.5

    /** What the services left open, for the page that puts it right. */
    private fun untidy() {
        tidy()
        meanwhile {
            val library = app.library
            val now = today.toEpochDay()
            val hades = library.all().first { it.game.title == "Hades" }.game.id
            listOf(3L to 95, 12L to 140).forEach { (ago, minutes) -> library.logSession(hades, now - ago, minutes, "", source = "From Steam") }
            library.entry(hades)!!.playthroughs.flatMap { it.sessions }.filter { it.source == "From Steam" }.forEach { library.updateSession(it.copy(since = it.playedOn - if (it.minutes == 95) 2 else 10)) }
            listOf("Stardew Valley", "Vampire Survivors").forEach { library.add(Game(title = it, shelf = Shelf.BACKLOG)) }
            library.add(Game(title = "Portal 2", year = 2011, shelf = Shelf.PLAYING, coverUrl = SteamGame(620).coverUrl), "PC").let { library.logSession(it, now - 700, 480, ""); library.endCurrent(it, PlayState.FINISHED, null) }
        }
    }

    @Test fun tidyUp25() = open(before = ::untidy) {
        ui.atHome(); desc("Profile").performClick(); waitFor("Settle unknown days"); shoot("v-diary"); up(2); shoot("v-diary-2")
        ui.waitForIdle(); up(-9); ui.onNode(hasText("Settle unknown days") and hasClickAction()).press(ui); waitFor("Unknown days"); shoot("v-tidy"); up(2); shoot("v-tidy-2")
        up(-9); ui.onAllNodes(SemanticsMatcher("settles") { SemanticsActions.OnClick in it.config && it.config[SemanticsActions.OnClick].label?.startsWith("Put Hades on") == true }).onFirst().performClick()
        ui.waitUntil(8_000) { meanwhile { app.library.all() }.sumOf { e -> e.playthroughs.sumOf { p -> p.sessions.count { it.since != null } } } == 1 }
    }

    @Test fun month25() = open(before = ::untidy) {
        ui.atHome(); desc("Profile").performClick(); waitFor("Search your notes"); ui.diary()
        if (ui.onAllNodes(hasContentDescription("Previous month")).fetchSemanticsNodes().isEmpty()) {
            ui.onNode(SemanticsMatcher("chooses a day") { (if (SemanticsActions.OnClick in it.config) it.config[SemanticsActions.OnClick].label else null) == "Choose a day" }).performClick(); waitFor("Previous month"); shoot("v-month")
        }
        val on = today.minusDays(12)
        if (on.month != today.month) desc("Previous month").performClick()
        ui.waitForIdle(); ui.onAllNodes(hasContentDescription(" ${on.dayOfMonth},", substring = true) and hasClickAction()).onFirst().performClick(); ui.waitForIdle()
        shoot("v-month-day")
    }

    @Test fun notices25() {
        open(before = { untidy(); meanwhile { app.settings.connectSteam("k", "7"); app.settings.setSteamTrouble(SteamProblem.KEY_REFUSED) } }) {
            waitFor("Steam stopped"); shoot("v-stopped"); ui.onNodeWithText("Fix it").performClick(); waitFor("Missed play time is added later"); waitFor("Steam key"); shoot("v-stopped-fix")
        }
        meanwhile { app.settings.disconnectSteam() }
    }

    @Test fun shareList25() = open(before = ::tidy) {
        ui.atHome(); desc("Library").performClick(); shelf("Finished"); waitFor("Share this list"); shoot("v-list")
        desc("Share this list").performClick(); waitFor("Share image"); shoot("v-share-list")
    }

    @Test fun several25() = open(before = ::tidy) {
        ui.atHome(); desc("Library").performClick(); waitFor("Find in your library")
        ui.onAllNodes(hasText("Celeste") and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnLongClick); waitFor("Select several games"); ui.onNode(hasText("Select several games")).press(ui); waitFor("1 game selected"); shoot("v-select")
        ui.onNode(hasText("Edit") and hasClickAction()).performClick(); waitFor("Disc or cartridge"); shoot("v-edit-several")
    }

    @Test fun shops25() = open(before = ::tidy) {
        ui.atHome(); desc("Settings").performClick(); waitFor("Add a connection"); ui.onNodeWithText("Add a connection").press(ui); waitFor("Sales in other stores"); ui.onNode(hasText("Sales in other stores") and hasClickAction()).press(ui); waitFor("IsThereAnyDeal"); shoot("v-shops")
        ui.onNode(hasText("Alerts") and hasClickAction()).press(ui); waitFor("Recap of the last month"); shoot("v-alerts")
    }

    @Test fun widget25() {
        tidy()
        val all = meanwhile { app.library.all() }
        val shadow = org.robolectric.Shadows.shadowOf(android.appwidget.AppWidgetManager.getInstance(app))
        val id = shadow.createWidget(HomeWidget::class.java, R.layout.widget)
        val start = Intent(app, WidgetActivity::class.java).putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        open(full = false, before = { meanwhile { app.settings.setWidget(id, all.first { it.game.title == "Celeste" }.game.id) } }, start = start) {
            waitFor("Which game?"); shoot("v-widget")
            ui.onNode(hasText("The game you are playing")).performClick(); ui.waitUntil(8_000) { meanwhile { app.settings.values.first() }.widgets.isEmpty() }
        }
    }

    /** The pill on its way, for looking at: to the next tab, and two tabs along. */
    @OptIn(ExperimentalRoborazziApi::class)
    @Test fun moving() = full {
        ui.atHome()
        fun leave(tab: String, name: String) {
            ui.mainClock.autoAdvance = false
            desc(tab).performClick()
            (1..4).forEach { ui.mainClock.advanceTimeBy(64); captureScreenRoboImage("build/screens/moving/${name}$it-${this::class.simpleName}.png") }
            ui.mainClock.autoAdvance = true; ui.waitForIdle()
            desc(tab).assertIsSelected()
        }
        leave("Library", "a"); leave("Home", "b"); leave("Profile", "c")
    }

    @Test fun links() = open {
        ui.atHome(); desc("Settings").performClick(); waitFor("Add a connection"); shoot("n-settings")
        fun fold(row: String, shows: String, name: String) { ui.onNode(hasText(row) and hasClickAction()).press(ui); waitFor(shows); shoot(name); ui.onNode(hasText(row) and hasClickAction()).press(ui) }
        fold("What to show", "deletes nothing", "n-shown"); ui.onNodeWithText("Add a connection").press(ui); waitFor("RetroAchievements"); fold("Xbox", "OpenXBL key", "n-xbox"); fold("RetroAchievements", "Web API key", "n-retro"); fold("Export and import", "Spreadsheet", "n-data"); fold("Backup", "Google Drive", "n-backup")
        back(); ui.atHome()
        desc("Add a game").performClick(); waitFor("Scan a barcode"); ui.onNodeWithText("Import").performClick(); waitFor("From a spreadsheet"); shoot("n-import")
        Espresso.pressBack(); ui.waitForIdle(); desc("Scan a barcode").performClick(); waitFor("Take a photo"); shoot("n-barcode")
    }

    /** A finished game, from the lift to the shelf, in steps of the clock. The page stands on the shelf it left behind. */
    @Test fun finishing() = open(before = { rich(); meanwhile { app.settings.setRoom(RoomChoice.AURORA) } }) {
        ui.atHome(); ui.toPlaying(); ui.onAllNodes(hasText("Finish") and hasClickAction()).onFirst().press(ui); waitFor("Move to Finished")
        ui.onNode(hasContentDescription("Your rating") and SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).performSemanticsAction(SemanticsActions.SetProgress) { it(9.3f) }
        ui.waitForIdle(); ui.mainClock.autoAdvance = false
        ui.onNode(hasText("Move to Finished")).performSemanticsAction(SemanticsActions.OnClick)
        fun there() = ui.onAllNodes(hasContentDescription("moved to Finished", substring = true)).fetchSemanticsNodes().isNotEmpty()
        for (i in 0..200) { if (there()) break; ui.mainClock.advanceTimeByFrame(); Thread.sleep(10) }
        org.junit.Assert.assertTrue(there())
        var at = 0L
        for (stop in listOf(160L, 640L, 1500L, 2100L, 3000L)) { ui.mainClock.advanceTimeBy(stop - at); at = stop; captureScreenRoboImage("build/screens/${look.name.lowercase()}/finishing-$stop.png") }
        for (i in 0..200) { if (!there()) break; ui.mainClock.advanceTimeByFrame() }
        org.junit.Assert.assertFalse("It goes by itself", there())
        ui.mainClock.autoAdvance = true; waitFor("Library"); shoot("aurora-playing-now")
        shelf("All"); shoot("aurora-library")
        ui.onAllNodes(hasText("Outer Wilds") and hasClickAction()).onFirst().performClick(); waitFor("More options"); shoot("aurora-game")
    }

    /** The faint shapes that hold a place, and a score halfway between two others. */
    @Test fun waiting() {
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            ui.waitForIdle()
            var tenths by androidx.compose.runtime.mutableIntStateOf(87)
            scenario.onActivity { it.setContent { BacklitTheme(if (look != Look.LIGHT) ThemeChoice.DARK else ThemeChoice.LIGHT) { androidx.compose.foundation.layout.Box {
                Glow()
                androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(horizontal = 20.dp, vertical = 48.dp), Arrangement.spacedBy(24.dp)) {
                    ScoreNumeral(tenths, "out of 10", 64)
                    listOf<@androidx.compose.runtime.Composable () -> Unit>({ FaintLines(1f, .94f, .98f, .56f) }, { FaintGames(2) }, { FaintPeople(1) }, { FaintPosts(1) }).forEach { Waiting("Looking", rememberWait(), shapes = it) }
                }
            } } } }
            ui.waitForIdle(); shoot("waiting")
            ui.mainClock.autoAdvance = false; tenths = 100; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            ui.mainClock.advanceTimeByFrame(); ui.mainClock.advanceTimeBy(80); captureScreenRoboImage("build/screens/${look.name.lowercase()}/rolling.png"); ui.mainClock.autoAdvance = true
            ui.waitForIdle(); ui.onNodeWithText("10").assertExists()
        }
    }
}
