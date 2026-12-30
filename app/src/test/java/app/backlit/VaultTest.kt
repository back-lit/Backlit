package app.backlit

import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.*
import app.backlit.social.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Asked for by the owner: everything is kept in the account, only for the user, and nothing is lost on the way. */
@RunWith(AndroidJUnit4::class)
class VaultTest {
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private val net = FakeNet(app).also { it.person("Robin") }
    private var clock = 0L
    private val phones = mutableListOf<Phone>()
    @After fun end() { net.stop(); phones.forEach { it.db.close() } }

    /** A phone of Robin's, with a library, pictures and a sign-in of its own. */
    private inner class Phone(val name: String, scope: String = net.client.scope(true)) {
        val home = object : ContextWrapper(app) {
            override fun getFilesDir() = File(app.filesDir, name).apply { mkdirs() }
            override fun getCacheDir() = File(app.cacheDir, name).apply { mkdirs() }
        }
        val db = Room.inMemoryDatabaseBuilder(app, BacklitDatabase::class.java).allowMainThreadQueries().build()
        val library = Library(db); val covers = Covers(home)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        init { net.joined(home = home.filesDir, scope = scope); phones += this }
        val social = Social(home, Hosts(net.url, net.url, listOf(net.url), net.url, net.url, local = true), net.client, this.scope)
        fun open() = Vault(home, social, library, covers, app.settings, this.scope) { System.currentTimeMillis() + clock }
        var vault = open()
        suspend fun sync() = vault.sync(always = true)
        suspend fun game(title: String) = library.all().single { it.game.title == title }
        suspend fun titles() = library.all().map { it.game.title }.sorted()
        /** All of it, without the numbers this phone gave. */
        suspend fun said() = library.all().associate { e -> e.game.title to Kept.digest(Kept.record(e) { id -> "$id".let { _ -> runBlocking { library.entry(id)!!.game.title } } }) }
    }
    private fun picture(phone: Phone, name: String) = name.also { phone.covers.file(it).writeBytes(it.toByteArray()) }
    private suspend fun full(phone: Phone) = with(phone.library) {
        replaceAll(app.sampleLibrary().map { it.copy(game = it.game.copy(coverFile = it.game.coverFile?.let { _ -> picture(phone, "${it.game.id}-cover.jpg") })) })
        val hades = phone.game("Hades").game.id; val tunic = phone.game("Tunic").game
        logSession(hades, 20_000, 45, "One more run", photos = listOf(picture(phone, "run.jpg")))
        setParent(add(Game(title = "Tunic: The Extra", shelf = Shelf.BACKLOG)), tunic.id)
    }

    @Test fun `an empty phone gets everything back, pictures and links too`() = runBlocking {
        val old = Phone("old"); full(old); assertEquals(0, old.sync()); assertTrue(old.vault.state.value.let { it.on && it.safe && !it.waiting })
        assertEquals(old.titles(), net.games().map { it["game"]!!.jsonObject["title"]!!.jsonPrimitive.content }.sorted())
        val new = Phone("new"); assertEquals(old.titles().size, new.sync()); assertEquals(old.said(), new.said())
        with(new.game("Hades")) { val photo = photoFiles.single(); assertEquals("run.jpg", new.covers.file(photo).readText()); assertEquals("Hades".let { new.covers.file(game.coverFile!!).readText() }, game.coverFile) }
        assertEquals(new.game("Tunic").game.id, new.game("Tunic: The Extra").game.parentId)
        // Nothing of it is a post, and once both know everything nothing more is said.
        assertTrue(net.records[net.me].orEmpty().keys.none { "share" in it }); assertTrue(net.sent.none { "createRecord" in it.first || "putRecord" in it.first })
        val writes = net.rooms[net.shelf]; old.sync(); new.sync(); old.sync(); new.vault.sync(look = false); assertEquals(writes, net.rooms[net.shelf])
    }

    @Test fun `two phones keep what both did, and a deleted game stays deleted`() = runBlocking {
        val one = Phone("one"); full(one); one.sync(); val two = Phone("two"); two.sync()
        one.library.rate(one.game("Hades").game.id, 91); one.library.logSession(one.game("Balatro").game.id, 20_001, 30, "Here")
        two.library.logSession(two.game("Balatro").game.id, 20_002, 50, "There"); two.library.deleteGame(two.game("Hollow Knight").game.id); two.library.add(Game(title = "Fez", shelf = Shelf.BACKLOG))
        one.sync(); two.sync(); one.sync(); two.sync()
        assertEquals(one.said(), two.said()); assertTrue("Fez" in one.titles()); assertFalse("Hollow Knight" in one.titles())
        assertEquals(91, two.game("Hades").game.tenths); assertEquals(setOf("Here", "There"), one.game("Balatro").playthroughs.flatMap { it.sessions }.map { it.note }.filter { it.isNotEmpty() }.toSet())
        // Deleting it on the other phone can be undone here, and then it is back on both.
        one.library.history.undo(one.library.history.changes.first().first().id); assertTrue("Hollow Knight" in one.titles())
        one.sync(); two.sync(); assertTrue("Hollow Knight" in two.titles()); assertEquals(one.said(), two.said())
    }

    @Test fun `what changed on one phone brings back what the other deleted`() = runBlocking {
        val one = Phone("one"); full(one); one.sync(); val two = Phone("two"); two.sync()
        two.library.deleteGame(two.game("Tunic").game.id); one.library.rate(one.game("Tunic").game.id, 88)
        two.sync(); one.sync(); two.sync(); assertEquals(88, two.game("Tunic").game.tenths); assertEquals(88, one.game("Tunic").game.tenths); assertEquals(one.titles(), two.titles())
    }

    @Test fun `two libraries that never met become one, with nothing twice`() = runBlocking {
        val one = Phone("one"); full(one); one.sync()
        val two = Phone("two"); two.library.add(Game(title = "HADES", year = 2020, tenths = 70, shelf = Shelf.FINISHED, review = "Mine")); two.library.add(Game(title = "Sable", shelf = Shelf.BACKLOG))
        two.sync(); one.sync(); two.sync()
        assertEquals(one.titles().map { it.lowercase() }, two.titles().map { it.lowercase() }); assertEquals(1, two.titles().count { it.equals("Hades", true) }); assertTrue("Sable" in one.titles())
        assertEquals("Mine", two.library.all().single { it.game.title.equals("Hades", true) }.game.review); assertEquals(one.said().values.toSet(), two.said().values.toSet())
    }

    @Test fun `a library of someone else waits for a word`() = runBlocking {
        val one = Phone("one"); full(one); File(one.home.filesDir, "vault").apply { mkdirs() }.resolve("owner").writeText("did:plc:someoneelse")
        assertNull(one.sync()); assertTrue(one.vault.state.value.stranger); assertTrue(net.games().isEmpty())
        one.vault.decline().join(); one.sync(); assertTrue(one.vault.state.value.let { it.declined && !it.stranger }); assertTrue(net.games().isEmpty())
        one.vault.add().join(); assertEquals(one.titles().size, net.games().size); assertTrue(one.vault.state.value.safe)
    }

    @Test fun `a lost answer, a busy server and a refused game cost nothing`() = runBlocking {
        val one = Phone("one"); full(one); net.lose = "space.applyWrites"
        assertNull(one.sync()); assertTrue(one.vault.state.value.waiting); net.lose = null
        one.vault = one.open(); one.sync(); assertTrue(one.vault.state.value.safe); assertEquals(one.titles().size, net.games().size); assertEquals(one.titles().size, one.library.all().size)
        // Too much was asked, so it rests.
        one.library.rate(one.game("Hades").game.id, 60); net.refuse = "space.applyWrites" to 429; assertNull(one.sync()); net.refuse = null; val asked = net.asked.size
        assertNull(one.sync()); assertEquals(asked, net.asked.size); clock += 11 * 60_000; one.sync(); assertTrue(one.vault.state.value.safe)
        // One the server will not take holds nothing else up, and is not asked about for ever.
        net.unwanted += "Bad"; one.library.add(Game(title = "Bad", shelf = Shelf.BACKLOG)); one.library.add(Game(title = "Good", shelf = Shelf.BACKLOG)); one.sync()
        assertTrue(net.games().any { "Good" in "$it" }); assertTrue(net.games().none { "\"Bad\"" in "$it" }); assertFalse(one.vault.state.value.safe)
        one.sync(); val sent = net.sent.size; one.sync(); one.vault.sync(look = false); assertEquals(sent, net.sent.size); assertTrue("Bad" in one.titles())
    }

    @Test fun `what is missing there is sent again, and never deleted here`() = runBlocking {
        val one = Phone("one"); full(one); one.sync(); val before = one.said()
        net.records["${net.shelf}/${net.me}"]!!.clear(); net.rooms.merge(net.shelf, 1, Int::plus)
        one.sync(); assertEquals(before, one.said()); assertEquals(before.size, net.games().size)
        net.rooms.clear(); net.records.remove("${net.shelf}/${net.me}"); one.sync(); assertEquals(before, one.said()); assertEquals(before.size, net.games().size); assertTrue(one.vault.state.value.safe)
    }

    @Test fun `a backup that is opened becomes what the account holds as well`() = runBlocking {
        val one = Phone("one"); full(one); one.sync(); val all = one.library.all().size
        one.vault.apart { one.library.replaceAll(listOf(GameEntry(Game(id = 1, title = "Hades", year = 2020, tenths = 55, shelf = Shelf.FINISHED), emptyList()))) }
        one.sync(); assertEquals("What only the account knows comes along", all, one.library.all().size); assertEquals(1, one.titles().count { it == "Hades" }); assertEquals(all, net.games().size)
    }

    @Test fun `lists, challenges and the look come along, and no key does`() = runBlocking {
        app.settings.setRawgKey("secret-key"); app.settings.setXbox("secret-xbox", "765"); app.settings.setGoal(30)
        val one = Phone("one"); one.library.save(Challenge(kind = ChallengeKind.entries.first(), target = 10, year = 2026)); one.library.save(SmartList(name = "Short")); one.sync()
        val two = Phone("two"); two.sync()
        assertEquals(10, two.library.rest().challenges.single().target); assertEquals("Short", two.library.rest().lists.single().name)
        assertEquals(30, app.settings.look.first()["goal"]?.jsonPrimitive?.int); assertTrue(net.kept().values.none { "secret" in "$it" }); assertTrue(net.kept().values.any { "\"goal\":30" in "$it" })
    }

    @Test fun `what a newer version wrote is kept, and what cannot be read is left alone`() = runBlocking {
        val one = Phone("one"); full(one); one.sync(); val box = net.records["${net.shelf}/${net.me}"]!!
        val (at, value) = box.entries.first { "\"Hades\"" in "${it.value}" }.toPair()
        box[at] = JsonObject(value + ("later" to JsonPrimitive("new")) + ("game" to JsonObject(value["game"]!!.jsonObject + ("aura" to JsonPrimitive(5))))); box["${net.client.game}/zz"] = buildJsonObject { put("game", 7) }; net.rooms.merge(net.shelf, 1, Int::plus)
        one.sync(); one.library.rate(one.game("Hades").game.id, 33); one.sync()
        with(box.getValue(at)) { assertEquals("new", this["later"]!!.jsonPrimitive.content); assertEquals(5, this["game"]!!.jsonObject["aura"]!!.jsonPrimitive.int); assertEquals(33, this["game"]!!.jsonObject["tenths"]!!.jsonPrimitive.int) }
        assertEquals("7", "${box.getValue("${net.client.game}/zz")["game"]}"); assertTrue(one.vault.state.value.safe)
    }

    @Test fun `without the user's word nothing is asked or sent`() = runBlocking {
        val one = Phone("one", scope = "atproto"); full(one); assertNull(one.sync()); assertFalse(one.social.state.value.keeps); assertTrue(net.asked.none { "atproto.space" in it })
    }

    @Test fun `a large library goes in pieces and comes back whole`() = runBlocking {
        val one = Phone("one"); one.library.replaceAll((1L..430L).map { GameEntry(Game(id = it, title = "Game $it", shelf = Shelf.BACKLOG, review = if (it % 40 == 0L) "w".repeat(9_000) else ""), emptyList()) })
        one.sync(); assertEquals(430, net.games().size); assertTrue(net.sent.filter { "applyWrites" in it.first }.size >= 5)
        val two = Phone("two"); assertEquals(430, two.sync()); assertEquals(one.said(), two.said())
        one.library.deleteAll(); one.sync(); assertTrue(net.games().isEmpty()); two.sync(); assertTrue(two.titles().isEmpty())
    }
}
