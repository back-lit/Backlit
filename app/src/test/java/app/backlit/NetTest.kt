package app.backlit

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.*
import app.backlit.social.*
import java.io.File
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The whole way against Bluesky's own server software, with a real sign-in page. Runs only where BACKLIT_NET names a helper that
 * makes accounts and clicks through the sign-in, so an ordinary build skips it.
 */
@RunWith(AndroidJUnit4::class)
class NetTest {
    private val helper = System.getenv("BACKLIT_NET").orEmpty()
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private var clock = 0L

    private inner class User(val name: String, pds: Int, val client: Client = Client(""), had: Map<String, String>? = null) {
        val who = had ?: Json.parseToJsonElement(URL("$helper/person?name=$name&pds=$pds").readText()).jsonObject.mapValues { it.value.jsonPrimitive.content }
        val did = who.getValue("did"); val handle = who.getValue("handle")
        private val home = object : android.content.ContextWrapper(app) {
            override fun getFilesDir() = File(app.filesDir, name).apply { mkdirs() }
            override fun getCacheDir() = File(app.cacheDir, name).apply { mkdirs() }
        }
        fun open() = Social(home, Hosts(book = helper, plc = "http://localhost:7002", relays = listOf(helper), links = helper, home = who.getValue("pds"), local = true), client, CoroutineScope(Dispatchers.IO)) { System.currentTimeMillis() + clock }
        var social = open()
        val s get() = social.state.value
        suspend fun join(no: Boolean = false) {
            val page = social.join(handle) ?: error("No page: ${s.joinProblem}")
            val back = URL("$helper/approve?password=${who["password"]}&url=${page.percent()}" + if (no) "&no=1" else "").readText()
            repeat(200) { if (s.signedIn && !s.busy && s.known.readAt > 0 || s.joinProblem != null) return; delay(50) }
            error("Never came back: $back $s")
        }
    }

    private val jpeg get() = java.io.ByteArrayOutputStream().also { android.graphics.Bitmap.createBitmap(40, 60, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()

    @Test fun `two people on two servers share, follow, talk and part`() = runBlocking {
        assumeTrue(helper.isNotEmpty())
        val robin = User("robin", 1); val mira = User("mira", 2); val kit = User("kit", 1)
        assertNull(robin.social.join("nobody.test")); assertEquals(SignInProblem.NO_SUCH_HANDLE, robin.s.joinProblem)
        robin.join(no = true); assertEquals(SignInProblem.CANCELLED, robin.s.joinProblem); assertFalse(robin.s.joined)
        robin.join(); mira.join(); kit.join()
        assertEquals("Robin", robin.s.me!!.name); assertEquals(true, robin.s.known.friendsWork); assertNull(robin.s.trouble)

        val open = mira.social.share(Draft(Kind.FINISHED, "Celeste", 2018, steam = 504230, tenths = 92, minutes = 1260, platform = "Switch", words = "Hard,\nkind", cover = jpeg), Audience.BACKLIT)
        val posted = mira.social.share(Draft(Kind.LIST, "Rainy days", games = listOf(Listed("Hades", 2020, 90) to jpeg, Listed("Tunic") to null), size = 2), Audience.BLUESKY, "A list", jpeg, alt = "Covers")
        assertNotNull(posted.bluesky); assertEquals(Audience.BACKLIT, mira.s.known.audience)
        mira.social.share(Draft(Kind.STARTED, "Secret game"), Audience.FRIENDS)

        // Whoever is followed by nobody is still in Everyone, with the picture they chose, and not in Following
        mira.social.present("fox"); assertEquals("fox", mira.s.me!!.icon); kit.social.refresh(force = true)
        assertEquals(listOf("Rainy days", "Celeste"), kit.s.everyone.filter { it.by == mira.did }.map { it.title }); assertTrue(kit.s.following.isEmpty()); assertEquals("The mark led to both public shares and not to the one for friends", setOf(open.uri, posted.uri), kit.s.known.wall); assertEquals("fox", kit.s.person(mira.did).icon)
        kit.social.setEveryone(false); assertTrue(kit.s.feed.isEmpty()); assertFalse(kit.open().state.value.known.everyone)

        assertEquals(listOf(true), robin.social.search("mira").filter { it.person.did == mira.did }.map { it.here })
        URL("$helper/bskyfollow?a=${robin.did}&b=${mira.did}").readText()
        clock += 60_000 // Robin looked before Mira had joined.
        assertEquals(listOf(mira.did), robin.social.suggestions().fromBluesky.map { it.did })
        robin.social.follow(robin.social.search("mira").first { it.person.did == mira.did }.person)
        assertEquals(listOf("Rainy days", "Celeste"), robin.s.feed.map { it.title })
        val seen = robin.s.feed.last()
        assertEquals(open.copy(at = seen.at), seen); assertEquals("Hard,\nkind", seen.words)
        assertTrue(robin.social.picture(seen.cover!!, mira.did, false)!!.length() > 100)

        robin.social.like(seen, true); robin.social.reply(seen, "Same here")
        mira.social.refresh(force = true)
        assertEquals("Mira does not follow Robin yet, so the index told her", 1, mira.s.hearts(open.uri)); assertEquals(listOf("Same here"), mira.s.replies(open.uri).map { it.text })
        assertEquals("Robin", mira.s.person(robin.did).name); assertTrue(robin.did in mira.s.known.followers); assertTrue(robin.s.known.friends.isEmpty())

        // Friends
        mira.social.follow(mira.s.person(robin.did)); assertEquals(setOf(robin.did), mira.s.known.friends)
        robin.social.refresh(force = true)
        val secret = robin.s.feed.single { it.friends }; assertEquals("Secret game", secret.title)
        robin.social.reply(secret, "Tell me more"); robin.social.like(secret, true)
        mira.social.refresh(force = true)
        assertEquals(listOf("Tell me more"), mira.s.replies(secret.uri).map { it.text }); assertEquals(1, mira.s.hearts(secret.uri))
        kit.social.follow(mira.s.me!!); assertEquals("Kit follows her but is no friend", 2, kit.s.postsBy(mira.did).size)
        val own = robin.social.share(Draft(Kind.FINISHED, "Only us", cover = jpeg), Audience.FRIENDS); assertEquals(Audience.FRIENDS, robin.s.known.audience)
        mira.social.refresh(force = true)
        assertTrue(mira.social.picture(mira.s.feed.single { it.uri == own.uri }.cover!!, robin.did, true)!!.length() > 100)
        assertEquals(listOf(robin.did), kit.social.suggestions().followedBy?.second?.map { it.did })

        // The app is opened again, after the tokens ran out
        robin.social = robin.open(); assertEquals(3, robin.s.postsBy(mira.did).size); assertTrue(robin.s.signedIn)
        clock = 61 * 60_000L
        robin.social.like(seen, false); assertFalse(robin.s.liked(seen.uri)); assertTrue(robin.s.signedIn)

        // Blocking and leaving
        mira.social.block(robin.did); assertTrue(mira.s.feed.none { it.by == robin.did }); assertTrue(mira.s.replies(open.uri).isEmpty())
        clock += 11 * 60_000; robin.social.refresh(force = true)
        assertTrue("Whoever is out no longer sees what is for friends", robin.s.postsBy(mira.did).none { it.friends }); assertTrue(robin.s.known.friends.isEmpty())
        mira.social.remove(mira.s.postsBy(mira.did).single { it.kind == Kind.LIST })
        mira.social.leave(erase = true); assertFalse(mira.s.joined)
        robin.social.refresh(force = true); assertTrue(robin.s.postsBy(mira.did).isEmpty()); assertNull(robin.s.trouble)
        robin.social.unfollow(mira.did); robin.social.leave(erase = false); assertEquals(SocialState(), robin.s)
        assertFalse(File(app.filesDir, "robin/social").exists())
    }

    @Test fun `the library is kept in the account, for its owner alone`() = runBlocking {
        assumeTrue(helper.isNotEmpty())
        val uma = User("uma", 1); uma.join(); assertTrue(uma.s.keeps); val vic = User("vic", 2); vic.join()
        class Phone(val name: String, val social: Social) {
            val home = object : android.content.ContextWrapper(app) { override fun getFilesDir() = File(app.filesDir, "lib-$name").apply { mkdirs() } }
            val db = androidx.room.Room.inMemoryDatabaseBuilder(app, BacklitDatabase::class.java).allowMainThreadQueries().build()
            val library = Library(db); val covers = Covers(home); val vault = Vault(home, social, library, covers, app.settings, CoroutineScope(Dispatchers.IO))
            suspend fun titles() = library.all().map { it.game.title }.sorted()
        }
        val one = Phone("one", uma.social); one.covers.file("own.jpg").writeBytes(jpeg)
        one.library.replaceAll(app.sampleLibrary().map { it.copy(game = it.game.copy(coverFile = if (it.game.title == "Hades") "own.jpg" else null)) } + (1000L..1250L).map { GameEntry(Game(id = it, title = "Game $it", shelf = Shelf.BACKLOG, review = "\u00fc\n\"${"\uD83C\uDFAE"}\" $it"), emptyList()) })
        one.library.save(SmartList(name = "Short")); assertEquals(0, one.vault.sync(always = true)); assertTrue(one.vault.state.value.toString(), one.vault.state.value.safe)
        // Another phone, with a sign-in of its own
        val again = User("uma-again${clock++}", 1, had = uma.who).also { it.join() }
        val two = Phone("two", again.social); assertEquals(one.titles().size, two.vault.sync(always = true)); assertEquals(one.titles(), two.titles()); assertEquals("Short", two.library.rest().lists.single().name)
        val cover = two.library.all().single { it.game.title == "Hades" }.game.coverFile!!; assertTrue(two.covers.file(cover).readBytes().contentEquals(jpeg)); assertEquals(one.library.all().sumOf { it.minutes }, two.library.all().sumOf { it.minutes })
        two.library.rate(two.library.all().first { it.game.title == "Tunic" }.game.id, 77); two.library.deleteGame(two.library.all().first { it.game.title == "Game 1003" }.game.id); two.vault.sync(always = true); one.vault.sync(always = true)
        assertEquals(77, one.library.all().first { it.game.title == "Tunic" }.game.tenths); assertEquals(two.titles(), one.titles()); assertFalse("Game 1003" in one.titles())
        // Nobody else gets at it, whether signed in or not, and nothing of it is public.
        val space = Vault.space(uma.client, uma.did); val who = uma.who.getValue("pds")
        for ((name, more) in listOf("listRecords" to "&collection=${uma.client.game}", "getLatestCommit" to "")) {
            val other = runCatching { vic.social.asMe(vic.did, "com.atproto.space.$name", listOf("space" to space, "repo" to uma.did) + if (more.isEmpty()) emptyList() else listOf("collection" to uma.client.game)) }; assertTrue("$name $other", other.isFailure)
            with(URL("$who/xrpc/com.atproto.space.$name?space=${space.percent()}&repo=${uma.did}$more").openConnection() as java.net.HttpURLConnection) { assertTrue("$name $responseCode", responseCode >= 400) }
        }
        assertFalse(uma.client.root + ".game" in URL("$who/xrpc/com.atproto.repo.describeRepo?repo=${uma.did}").readText())
        one.vault.forget(uma.did) { uma.social.leave(erase = true) }; assertEquals("What is on the phone stays", two.titles(), one.titles())
        val third = Phone("three", User("uma-again${clock++}", 1, had = uma.who).also { it.join() }.social); assertEquals(0, third.vault.sync(always = true)); assertTrue(third.titles().isEmpty())
    }

    @Test fun `replies, liked comments, edited posts and links across two servers`() = runBlocking {
        assumeTrue(helper.isNotEmpty())
        val ola = User("ola", 1); val pia = User("pia", 2); ola.join(); pia.join()
        val post = ola.social.share(Draft(Kind.FINISHED, "Sable", 2021, words = "Quiet", cover = jpeg), Audience.BACKLIT)

        // A link leads to it without anything having been read before
        val way = Way.read(Way.to("https://a.example", post)!!.substringAfter("?"), pia.client.share)!!
        val found = pia.social.find(way.post!!)!!; assertEquals("Sable", found.title); assertEquals(ola.handle, pia.s.person(ola.did).handle)
        assertNull(pia.social.find(way.post!! + "x"))

        // Someone nobody follows comments, is answered and liked
        val first = pia.social.reply(found, "How long is it?"); assertTrue(first.cid.isNotEmpty())
        ola.social.refresh(force = true); clock += 60_000
        val heard = ola.s.replies(post.uri).single(); assertEquals(first.cid, heard.cid); assertEquals(listOf(What.COMMENTED), ola.s.activity.map { it.what })
        val answer = ola.social.reply(post, "Ten hours", heard); ola.social.like(heard, true)
        clock += 60_000; pia.social.refresh(force = true)
        assertEquals("The answer reached whoever asked", setOf(What.ANSWERED), pia.s.activity.filter { it.reply?.uri == answer.uri }.map { it.what }.toSet())
        assertEquals(listOf(ola.did), pia.s.activity.single { it.what == What.LIKED_COMMENT }.by); assertEquals(1, pia.s.hearts(first.uri)); assertEquals(ola.handle, pia.s.person(ola.did).handle)
        assertEquals("What came after the first look is new", 2, pia.s.fresh); clock += 1; pia.social.looked(); assertEquals(0, pia.s.fresh)

        // The words change, and everything that hangs on the post stays
        pia.social.like(found, true)
        val changed = ola.social.edit(post, "Quiet and wide", spoilers = false); assertEquals(post.uri, changed.uri); assertNotEquals(post.cid, changed.cid); assertEquals(post.cover, changed.cover)
        clock += 11 * 60_000; pia.social.open(pia.s.post(post.uri)!!); val now = pia.s.post(post.uri)!!
        assertEquals("Quiet and wide", now.words); assertTrue(now.edited); assertEquals(post.at, now.at); assertTrue(pia.s.liked(now.uri)); assertEquals(1, pia.s.hearts(now.uri))
        assertEquals(listOf("Ten hours"), threads(pia.s.replies(now.uri)).single().second.map { it.text })
        ola.social.leave(erase = true); pia.social.leave(erase = true)
    }

    @Test fun `ratings, reviews and a public page across two servers`() = runBlocking {
        assumeTrue(helper.isNotEmpty())
        val ada = User("ada", 1); val ben = User("ben", 2); val cleo = User("cleo", 2)
        ada.join(); ben.join(); cleo.join()
        fun rated(tenths: Int, words: String = "", kind: Kind = Kind.FINISHED) = Draft(kind, "Tunic", 2022, tenths = tenths, words = words, cover = jpeg, rating = true)
        ada.social.rate(rated(90, "Small and secretive"), Seen.EVERYONE); ben.social.rate(rated(70), Seen.EVERYONE)
        ada.social.share(rated(84, "Still good"), Audience.BACKLIT)
        assertEquals("One person counts once, however often they share", mapOf(84 to 1, 70 to 1), cleo.social.count("Tunic")!!.scores)
        cleo.social.talk("Tunic"); assertEquals(listOf("Still good"), cleo.s.reviews("Tunic").map { it.words })

        // Written later, changed, kept to friends, taken back
        ben.social.rate(rated(72, "The manual is the game"), Seen.EVERYONE); clock += 11 * 60_000
        assertEquals(mapOf(84 to 1, 72 to 1), cleo.social.count("Tunic")!!.scores)
        cleo.social.talk("Tunic"); assertEquals(setOf("Still good", "The manual is the game"), cleo.s.reviews("Tunic").map { it.words }.toSet())
        ada.social.rate(rated(84, "Still good"), Seen.FRIENDS); ben.social.rate(rated(72), Seen.PHONE); clock += 11 * 60_000
        assertEquals("Neither counts any more", 0, cleo.social.count("Tunic")!!.count)

        // A page, with covers that are sent once
        var sent = 0
        val page = PublicPage(Goal(2026, 12, 5), listOf(ShelfPage("playing", 1, listOf(Listed("Tunic", 2022)))), listOf(Listed("Hades", 2020, 90)))
        ada.social.publish(page) { sent++; jpeg }; ada.social.publish(page.copy(goal = Goal(2026, 12, 6))) { sent++; jpeg }
        assertEquals(2, sent)
        cleo.social.visit(ada.did)
        val seen = cleo.s.known.pages.getValue(ada.did); assertEquals(Goal(2026, 12, 6), seen.goal); assertEquals(listOf("Tunic"), seen.shelves.single().games.map { it.title })
        assertTrue(cleo.social.picture(seen.favorites.single().cover!!, ada.did, false)!!.length() > 100)
        ada.social.present("fox"); clock += 11 * 60_000; cleo.social.visit(ada.did); assertEquals("A new picture leaves the page alone", 6, cleo.s.known.pages.getValue(ada.did).goal!!.done)
        ada.social.publish(null); clock += 11 * 60_000; cleo.social.visit(ada.did); assertNull(cleo.s.known.pages[ada.did])
    }
}
