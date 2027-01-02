package app.backlit

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.*
import app.backlit.social.*
import java.io.File
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Hours that must not get lost or appear from nowhere, and undoing that takes nothing else along. */
@RunWith(AndroidJUnit4::class)
class KeptTest {
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private val library = Library(app.database, { 20_000 }, { 5 })
    private val day = 20_300L
    private fun portal(minutes: Int) = SteamGame(400, "Portal", minutes, 0, day * 86_400 + 43_200)
    private fun halo(minutes: Int?) = XboxGame("1", "Halo", null, day * 86_400_000L, minutes)
    private suspend fun only() = library.all().single()

    @Test fun `a game from the wishlist keeps the hours Steam already has`() = runBlocking<Unit> {
        library.add(Game(title = "Portal", shelf = Shelf.WISHLIST))
        library.syncSteam(listOf(portal(600))); assertEquals(400L, only().game.steamAppId); assertEquals(600, only().minutes)
        library.syncSteam(listOf(portal(630))); assertEquals(630, only().minutes)
    }

    @Test fun `phone and Xbox hours are not lost on a game without a playthrough`() = runBlocking<Unit> {
        library.add(Game(title = "Halo", shelf = Shelf.BACKLOG, platforms = "Xbox", ownedOn = "Xbox")); library.addFromXbox(listOf(halo(300))); assertEquals(300, only().minutes)
        library.syncXbox(listOf(halo(360))); assertEquals(360, only().minutes); library.deleteAll()
        library.add(Game(title = "Threes", shelf = Shelf.BACKLOG, platforms = "Android", ownedOn = "Android")); library.addFromPhone(listOf(PhoneGame("c", "Threes", 90, 0, null))); assertEquals(90, only().minutes)
    }

    @Test fun `someone who played more elsewhere still gains new hours`() = runBlocking<Unit> {
        // 900 minutes from another store, and Steam knows of 100.
        library.add(Game(title = "Portal", shelf = Shelf.PLAYING), "PC", 900); library.syncSteam(listOf(portal(100))); assertEquals(900, only().minutes)
        assertEquals(1, library.syncSteam(listOf(portal(145)))); assertEquals(945, only().minutes)
        // An evening typed in by hand still counts once.
        library.logSession(only().game.id, day, 30, ""); assertEquals(0, library.syncSteam(listOf(portal(175)))); assertEquals(975, only().minutes)
        assertEquals(1, library.syncSteam(listOf(portal(185)))); assertEquals(985, only().minutes); library.deleteAll()
        library.add(Game(title = "Halo", shelf = Shelf.PLAYING), "Xbox Series X", 900); library.addFromXbox(listOf(halo(100))); library.syncXbox(listOf(halo(130))); assertEquals(930, only().minutes)
    }

    @Test fun `undoing an added game leaves one that was used since`() = runBlocking<Unit> {
        suspend fun add(title: String, use: suspend (Long) -> Unit): Long { var id = 0L; val change = library.history.doing(title, null, say = { "Added" }) { id = library.add(Game(title = title, shelf = Shelf.PLAYING), "PC") }.id!!; use(id); val stayed = library.history.undo(change)!!.stayed; assertEquals(title, if (library.entry(id) == null) 0 else 1, stayed); return id }
        assertNull("Untouched, so it goes", library.entry(add("A") { }))
        assertNotNull(library.entry(add("B") { library.logSession(it, day, 60, "First evening") })!!.lastSession)
        assertEquals(80, library.entry(add("C") { library.rate(it, 80) })!!.game.tenths)
        assertEquals("Good", library.entry(add("D") { library.review(it, "Good") })!!.game.review)
        assertEquals(1, library.entry(add("E") { library.addStep(Step(gameId = it, kind = StepKind.BOSS, text = "Boss")) })!!.steps.size)
        assertEquals(PlayState.FINISHED, library.entry(add("F") { library.endCurrent(it, PlayState.FINISHED, day) })!!.playthroughs.single().playthrough.state)
        assertNull("Only looked at and sorted", library.entry(add("G") { library.setLists(it, listOf("Cozy")) }))
    }

    @Test fun `two backups at once write one`() = runBlocking<Unit> {
        library.add(Game(title = "Portal", shelf = Shelf.PLAYING)); val file = File(app.filesDir, "copy.json").apply { writeText("") }
        app.settings.setBackupFile("file://$file"); val auto = AutoBackup(app, Backup(library, app.covers), library, app.settings)
        List(4) { async(Dispatchers.Default) { auto.runIfDue() } }.awaitAll()
        assertEquals(1, Backup(library, app.covers).read(file.readText())); assertTrue(app.cacheDir.listFiles().orEmpty().none { it.name.startsWith("backup") }); app.settings.setBackupFile("")
    }

    @Test fun `a library that came back without its pictures forgets them`() = runBlocking<Unit> {
        val there = app.cover("celeste"); val id = library.add(Game(title = "A", shelf = Shelf.PLAYING, coverFile = "gone.jpg", iconFile = "gone.png", coverSettled = true)); val kept = library.add(Game(title = "B", coverFile = there, coverSettled = true))
        library.logSession(id, day, 10, "Look", listOf("gone.jpg", there)); library.dropLost({ app.covers.file(it).exists() })
        with(library.entry(id)!!) { assertEquals(listOf<Any?>(null, null, false), listOf(game.coverFile, game.iconFile, game.coverSettled)); assertEquals(listOf(there), photoFiles) }
        assertEquals(there, library.entry(kept)!!.game.coverFile)
    }

    /** Android's own backup may hold the library. What signs in, and the keys of other services, must never be among it. */
    @Test fun `Android's backup never holds a key or a sign-in`() {
        val rules = File("src/main/res/xml/data_extraction_rules.xml").readText() + File("src/main/res/xml-v28/backup_rules.xml").readText() + File("src/main/res/xml/backup_rules.xml").readText()
        val taken = Regex("<include domain=\"(\\w+)\" path=\"([^\"]+)\"").findAll(rules).map { it.groupValues[1] to it.groupValues[2] }.toSet()
        assertEquals(setOf("database" to ".", "file" to "accounts", "file" to "covers"), taken); assertTrue("disableIfNoEncryptionCapabilities=\"true\"" in rules)
        assertEquals("Each is left out unless Google cannot read it", 2, "clientSideEncryption".toRegex().findAll(rules).count())
    }
}
