package app.backlit

import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.*
import app.backlit.social.*
import app.backlit.ui.Faces
import app.backlit.ui.namesOf
import app.backlit.social.Session as SignedIn
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import androidx.compose.ui.semantics.getOrNull
import androidx.test.espresso.Espresso

/** What other people share, how it looks, and that none of it is there for someone who never joined. */
@RunWith(AndroidJUnit4::class)
/** The app next to a few people who use it as well. */
abstract class SocialScreens(look: Look) : Renders(look) {
    protected val net = FakeNet(app)
    @After fun end() = net.stop()
    protected fun tabNamed(name: String) = (hasContentDescription(name) or hasContentDescription("$name, ", substring = true)) and isSelectable()
    protected fun tab(name: String) { val it = tabNamed(name); ui.waitUntil(PATIENCE) { ui.onAllNodes(it).fetchSemanticsNodes().isNotEmpty() }; ui.onNode(it).performClick() }
    protected fun joined(ended: Boolean = false, block: () -> Unit) = open(before = { net.neighbourhood(); net.joined(ended = ended) }) { ui.atHome(); block() }
    protected fun toFeed() { tab("Community"); ui.waitUntil(PATIENCE) { ui.waitForIdle(); app.social.state.value.known.readAt > 0 }; ui.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Everyone")) }
    protected fun following(ended: Boolean = false, block: () -> Unit) = joined(ended) { toFeed(); waitFor("Mira finished"); block() }
    protected fun menuOf(title: String) { tab("Library"); waitFor("Find in your library"); ui.cover(title).performClick(); waitFor("More options"); ui.onNodeWithContentDescription("More options").performClick(); ui.onNodeWithText("Share").performClick() }

    protected fun shares() { net.share(net.me, "Celeste", 5); net.share(net.me, "Outer Wilds", 74); ui.waitUntil(PATIENCE) { ui.waitForIdle(); renew(); app.social.state.value.known.posts[net.me].orEmpty().size == 2 } }
}

/** What the pictures and the walks share. */
abstract class SocialBase(protected val look: Look) : SocialScreens(look) {
    protected fun look() = ui.waitUntil(PATIENCE) { ui.waitForIdle(); renew(); !app.social.state.value.busy }

    protected fun mine(title: String) = app.social.state.value.known.posts[net.me].orEmpty().first { it.title == title }

    protected fun replyOf(who: String, text: String) = "at://$who/${net.client.reply}/" + net.records[who]!!.entries.single { it.key.startsWith(net.client.reply) && text in it.value.toString() }.key.substringAfter("/")

    protected fun clicks(label: String) = SemanticsMatcher("does: $label") { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == label }

    /** A dozen people with an opinion on one game, and a few more things for the feed. */
    protected fun town() {
        net.neighbourhood()
        val mira = net.did("Mira"); val jonas = net.did("Jonas"); val noor = net.did("Noor")
        val names = listOf("Ines", "Lou", "Sami", "Tess", "Kofi", "Elif", "Hugo", "Nela", "Otto", "Priya").map { net.person(it) }; val (ines, lou, sami, tess) = names
        listOf(sami, tess).forEach { net.follow(net.me, it) }
        names.zip(listOf(97, 74, 100, 88, 91, 95, 62, 90, 83, 100)).forEachIndexed { i, (who, score) -> if (who !in listOf(ines, lou, tess)) net.rate(who, "Celeste", score, 60 + i * 20, minutes = 900 + i * 60) }
        net.rate(noor, "Celeste", 98, 70, "Every screen teaches you one thing and then trusts you with it. I have never been so happy to fail.", minutes = 1400).let { net.like(jonas, it); net.like(mira, it) }
        net.rate(lou, "Celeste", 74, 49, "The late chapters ask for more precision than my thumbs have. The story carried me through.", minutes = 960)
        net.rate(ines, "Celeste", 97, 71, "The ending explains the mountain, and then the whole game reads differently.", spoilers = true)
        net.rate(tess, "Celeste", 55, 300, "Beautiful to look at, but I bounced off it twice.", "dropped", 360)
        listOf("Outer Wilds" to "outer-wilds", "Hades" to "hades", "Tunic" to "tunic", "Balatro" to "balatro").forEachIndexed { i, (title, art) -> net.rate(sami, title, listOf(97, 88, 90, 83)[i], 1, cover = art) }
        listOf(ines, lou, noor, mira, jonas).forEachIndexed { i, who -> net.rate(who, "Outer Wilds", 92 + i, 200 + i); net.rate(who, "Hades", 85 + i, 210 + i) }
        net.share(jonas, "Hollow Knight", 3, "started", minutes = 1720, cover = "hollow-knight", more = kotlinx.serialization.json.buildJsonObject { put("progress", kotlinx.serialization.json.JsonPrimitive(62)) }); net.share(kofiOf(), "Hollow Knight", 40, "started")
        net.goal(tess, java.time.LocalDate.now().year, 24, "Outer Wilds", 97, 4)
        net.page(mira, 12, 9, listOf("playing" to listOf("Hollow Knight" to "hollow-knight", "Balatro" to "balatro"), "want" to listOf("Outer Wilds" to "outer-wilds", "Citizen Sleeper" to null, "Tunic" to "tunic"), "finished" to listOf("Celeste" to "celeste", "Hades" to "hades", "Tunic" to "tunic", "Sable" to null)), listOf(Triple("Celeste", "celeste", 92), Triple("Hollow Knight", "hollow-knight", 95), Triple("Tunic", "tunic", 81)))
    }

    protected fun kofiOf() = net.did("Kofi")

    protected fun inTown(block: () -> Unit) = open(before = { town(); net.joined() }) { ui.atHome(); ui.waitUntil(PATIENCE) { ui.waitForIdle(); app.social.state.value.known.readAt > 0 }; block() }

    protected fun gameOf(title: String) { ui.toLibrary(); ui.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText(title) and hasClickAction()); ui.onAllNodes(hasText(title) and hasClickAction()).onLast().press(ui); waitFor("More options") }

    protected fun reviews() { ui.onNode(hasText("Reviews", substring = true) and hasClickAction() and isSelectable()).press(ui); ui.waitForIdle() }
}

abstract class SocialRenders(look: Look) : SocialBase(look) {
    @Test fun join() = open(before = { net.neighbourhood(); app.netUrl = net.url }) {
        ui.atHome(); shoot("social-none")
        tab("Profile"); waitFor("Sign in or sign up"); shoot("profile-none")
        ui.onNodeWithText("Sign in or sign up").press(ui); waitFor("Continue with Bluesky"); waitFor("Share what you play"); shoot("social-join")
        ui.onNodeWithText("Use another server").press(ui); waitFor("Your handle"); shoot("social-join-server"); ui.onNode(hasSetTextAction()).performTextInput("nobody.test"); ui.onNode(hasText("Continue") and hasClickAction()).press(ui)
        waitFor("No Bluesky account has this handle"); shoot("social-join-wrong")
    }

    @Test fun feed() = following { waitFor("Hard, but"); shoot("social-feed"); repeat(2) { ui.onRoot().performTouchInput { swipeUp(centerY * 1.5f, centerY * .5f, 500) } }; shoot("social-feed-list") }

    @Test fun profile() = joined {
        shares(); app.social.state.value.known.posts[net.me]!!.forEachIndexed { i, it -> net.like(net.did("Mira"), it.uri); net.say(net.did("Jonas"), it.uri, "Same", 9 + i) }; ui.waitUntil(PATIENCE) { ui.waitForIdle(); renew(); app.social.state.value.let { all -> all.known.posts[net.me]!!.all { all.replies(it.uri).size == 1 && all.hearts(it.uri) == 1 } } }
        tab("Profile"); waitFor("@robin.bsky.social"); shoot("profile-joined"); ui.onRoot().performTouchInput { swipeUp(centerY * 1.6f, centerY * .2f, 600) }; ui.waitForIdle(); shoot("profile-deep"); ui.onRoot().performTouchInput { swipeDown(centerY * .4f, centerY * 1.9f, 300) }; ui.waitForIdle()
    }

    @Test fun page() = following {
        ui.onAllNodesWithContentDescription("Celeste", substring = true); ui.onAllNodesWithText("Hard, but", substring = true).onFirst().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); waitFor("Same, and I would"); shoot("social-post")
        ui.onAllNodes(hasText("Mira finished and rated it 9.2")).onFirst().performClick(); waitFor("You and Mira"); shoot("social-person")
        ui.onNodeWithText("You and Mira").performScrollTo(); ui.onRoot().performTouchInput { swipeUp(centerY * 1.4f, centerY * .3f, 600) }; ui.waitForIdle(); shoot("social-person-more")
        ui.onNodeWithText("You and Mira").press(ui); waitFor("apart on average"); shoot("together"); ui.onRoot().performTouchInput { swipeUp(centerY * 1.4f, centerY * .3f, 600) }; ui.waitForIdle(); shoot("together-more")
    }

    /** Asked for by the owner: posts read like Goodreads, on the profile as well as in the feed. */
    @Test fun `a post says who did what, names the studio, and can be liked, commented on and deleted where it stands`() = joined {
        val up = { ui.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)) }
        toFeed(); waitFor("Mira finished"); up().performScrollToNode(hasText("Jonas is playing")); ui.onAllNodes(hasText("by LocalThunk", substring = true)).onFirst().assertExists()
        assertEquals("rated it 8.4", Post("u", "c", "me", 0, Kind.FINISHED, "Celeste", tenths = 84, rating = true).did); assertEquals("reviewed", Post("u", "c", "me", 0, Kind.FINISHED, "Celeste", words = "Good", rating = true).did)
        assertEquals("wants to play", Post("u", "c", "me", 0, Kind.PLANNED, "Celeste").did)
        // One tap puts someone's game in the backlog, and from then on the button leads there.
        val before = meanwhile { app.library.all() }.map { it.game.title }; val new = "Citizen Sleeper"; assertTrue(new !in before)
        net.share(net.did("Mira"), new, 0, "started", platform = "PC", studio = "Jump Over the Age"); renew(); ui.waitForIdle()
        up().performScrollToNode(hasText(new)); waitFor("by Jump Over the Age"); ui.onAllNodesWithContentDescription("Add $new to your backlog").onFirst().press(ui)
        ui.waitUntil(PATIENCE) { ui.waitForIdle(); meanwhile { app.library.all() }.any { it.game.title == new && it.game.shelf == Shelf.BACKLOG } }
        // What the user shares carries the studio along.
        kotlinx.coroutines.runBlocking { app.social.share(SocialModel.draftOf(meanwhile { app.library.all() }.first { it.game.title == "Celeste" }.let { it.copy(game = it.game.copy(publisher = "Maddy Makes Games")) }, true, false, false), Audience.BACKLIT) }
        val sent = net.records[net.me]!!.entries.single { it.key.startsWith(net.client.share) }.value; assertEquals("Maddy Makes Games", sent["game"].obj()!!.text("studio"))
        tab("Profile"); waitFor("Statistics"); up().performScrollToNode(hasText("Robin finished and rated it", substring = true)); waitFor("by Maddy Makes Games"); shoot("profile-post")
        ui.onAllNodes(hasContentDescription("Like")).onFirst().press(ui); ui.waitUntil(PATIENCE) { ui.waitForIdle(); app.social.state.value.known.likes.any { it.by == net.me } }
        ui.onAllNodesWithContentDescription("More options").onLast().press(ui); ui.onNodeWithText("Delete post").performClick(); waitFor("Delete this post?"); ui.onNodeWithText("Delete").performClick()
        ui.waitUntil(PATIENCE) { ui.waitForIdle(); net.records[net.me]!!.keys.none { it.startsWith(net.client.share) } }; assertTrue("The game stays", meanwhile { app.library.all() }.any { it.game.title == "Celeste" })
    }

    /** Asked for by the owner: a new picture or name on Bluesky shows here the next time the app looks. */
    @Test fun `a new picture on Bluesky arrives, and one picked in Backlit stays in front until it is given up`() = joined {
        fun me() = app.social.state.value.me!!
        fun look(force: Boolean = false) = kotlinx.coroutines.runBlocking { app.social.refresh(force) }
        fun later() { Social::class.java.getDeclaredField("live").apply { isAccessible = true }.get(app.social).let { @Suppress("UNCHECKED_CAST") (it as kotlinx.coroutines.flow.MutableStateFlow<SocialState>) }.let { live -> live.value = live.value.copy(known = live.value.known.copy(people = live.value.known.people.mapValues { (_, p) -> p.copy(askedAt = p.askedAt - 120_000) })) } }
        fun change(who: String, picture: String?) { net.people[who] = net.people.getValue(who).copy(avatar = picture?.let { "https://cdn.bsky.app/img/avatar/plain/$it" }) }
        ui.waitUntil(PATIENCE) { ui.waitForIdle(); app.social.state.value.known.readAt > 0 && !app.social.state.value.busy }
        change(net.me, "one"); later(); look(); assertTrue("Without pulling, minutes after the last look", me().avatar!!.endsWith("one"))
        change(net.me, "two"); look(); assertTrue("Not asked twice in a minute", me().avatar!!.endsWith("one")); later(); look(); assertTrue(me().avatar!!.endsWith("two"))
        val mira = net.did("Mira"); change(mira, "hers"); later(); look(); assertNull("Others once a day", app.social.state.value.person(mira).avatar)
        look(true); assertTrue("Or on a pull", app.social.state.value.person(mira).avatar!!.endsWith("hers"))
        kotlinx.coroutines.runBlocking { app.social.present("fox") }; change(net.me, "three"); later(); look()
        assertEquals("fox", me().icon); assertTrue(me().avatar!!.endsWith("three"))
        kotlinx.coroutines.runBlocking { app.social.present("") }; assertNull(me().icon); assertTrue(me().avatar!!.endsWith("three"))
    }

    /** Something new behind the bell, and a conversation under a post. */
    @Test fun activity() = joined {
        shares(); val post = mine("Celeste").uri; val mira = net.did("Mira"); val jonas = net.did("Jonas"); val noor = net.did("Noor")
        net.say(net.me, post, "Which chapter did you like best?", 50); look()
        listOf(mira, jonas, noor).forEach { net.like(it, post) }; net.say(mira, post, "The one with the wind. It made me stop and listen for a while.", 30, replyOf(net.me, "Which chapter")); net.say(jonas, post, "Adding it to my list", 20); net.like(mira, replyOf(net.me, "Which chapter")); net.follow(net.did("Ada"), net.me)
        look(); tab("Community"); waitFor("Activity, "); shoot("bell")
        ui.onNodeWithContentDescription("Activity, ", substring = true).press(ui); waitFor("Reply to"); shoot("activity"); ui.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Mira replied to your comment", substring = true))
        ui.onNodeWithText("Mira replied to your comment").press(ui); waitFor("The one with the wind"); shoot("conversation")
        ui.onAllNodesWithText("Reply").onFirst().press(ui); waitFor("Replying to"); shoot("conversation-replying")
    }

    @Test fun people() = following { ui.toSearch(); ui.onNodeWithText("People").performScrollTo().performClick(); waitFor("Followed by Mira"); shoot("social-people") }

    @Test fun share() = joined {
        menuOf("Celeste"); waitFor("Everyone on Backlit"); shoot("social-share")
        ui.onNodeWithText("Everyone on Backlit").performClick(); waitFor("Also a public post"); shoot("social-share-who")
        ui.onNodeWithText("Backlit and Bluesky").performClick(); waitFor("On Bluesky"); shoot("social-share-bluesky")
    }

    @Test fun account() = joined {
        ui.onAllNodesWithContentDescription("Settings").onFirst().performClick(); waitFor("@robin.bsky.social"); ui.part("@robin.bsky.social"); waitFor("Delete what I shared"); shoot("social-settings")
    }

    @Test fun ended() = joined(ended = true) { toFeed(); waitFor("Your Bluesky sign-in has ended"); shoot("social-ended") }

    @Test fun `ratings on a game`() = inTown {
        gameOf("Celeste"); waitFor("you follow played it"); ui.onNode(hasContentDescription("Ratings by score", substring = true)).performScrollTo(); ui.waitForIdle(); shoot("r-game")
        ui.onNode(hasText("you follow played it", substring = true)).press(ui); ui.waitForIdle(); shoot("r-game-friends"); reviews(); shoot("r-game-reviews")
        ui.onNode(hasText("All 4 reviews")).press(ui); waitFor("9 and up"); ui.waitForIdle(); shoot("r-reviews")
    }

    @Test fun `writing a review that others can see`() = inTown {
        gameOf("Celeste"); ui.onNode(clicks("Edit your review")).press(ui); waitFor("Save"); shoot("r-review"); ui.onNodeWithText("Spoilers").performScrollTo(); ui.onNodeWithText("Save").assertIsDisplayed(); ui.waitForIdle(); shoot("r-review-foot")
        ui.onNodeWithText("Everyone").performClick(); waitFor("Just this phone"); shoot("r-review-who")
    }

    @Test fun `ratings in the feed`() = inTown {
        ui.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("rated 4 games", substring = true)); ui.onRoot().performTouchInput { swipeUp(centerY * 1.3f, centerY * .8f, 500) }; ui.waitForIdle(); shoot("r-feed")
        repeat(1) { ui.onRoot().performTouchInput { swipeUp(centerY * 1.6f, centerY * .5f, 600) } }; ui.waitForIdle(); shoot("r-feed-more")
    }

    @Test fun `the dock bends what lies behind it`() = inTown {
        ui.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Mira ", substring = true)); ui.onRoot().performTouchInput { swipe(center, center.copy(y = center.y + 150f), 900) }; ui.waitForIdle(); shoot("dock")
        ui.onRoot().performTouchInput { swipe(center, center.copy(y = center.y - 330f), 900) }; ui.waitForIdle(); shoot("dock-2")
    }

    // The lens once lost the page behind it after a change of tab, and the bar turned grey.
    @Test fun `the dock keeps showing the page on every tab`() = inTown {
        fun bar(name: String): Int {
            shoot(name)
            val picture = android.graphics.BitmapFactory.decodeFile("build/screens/${look.name.lowercase()}/$name.png") ?: return -1
            val add = ui.onNode(hasContentDescription("Search") and isSelectable()).fetchSemanticsNode().boundsInRoot
            return picture.getPixel((add.center.x).toInt(), (add.bottom - add.height * .2f).toInt())
        }
        if (look != Look.LIGHT) return@inTown
        listOf("Library", "Profile", "Library", "Home").forEachIndexed { i, tab ->
            ui.onNode(hasContentDescription(tab) and isSelectable()).performClick(); ui.waitForIdle()
            val seen = bar("dock-tab-$i"); // Posts are dark in every theme, so only the other tabs have light behind the glass.
            if (tab != "Home") assertTrue("On $tab the glass was ${Integer.toHexString(seen)}", seen == -1 || android.graphics.Color.green(seen) > 190)
        }
    }

    @Test fun `a page with shelves`() = inTown {
        ui.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Mira ", substring = true)); ui.onAllNodes(hasText("Mira ", substring = true) and hasClickAction()).onFirst().press(ui); waitFor("Playing goal"); shoot("r-person")
        ui.onNodeWithText("Playing goal", substring = true).performScrollTo(); ui.onRoot().performTouchInput { swipeUp(centerY * 1.5f, centerY * .5f, 600) }; ui.waitForIdle(); shoot("r-person-more")
        ui.onNode(hasText("Want to play") and hasClickAction()).performScrollTo().press(ui); waitFor("Citizen Sleeper"); shoot("r-shelf")
    }

    @Test fun `finding a game`() = inTown {
        ui.toSearch(); waitFor("Best rated"); ui.waitForIdle(); shoot("r-find")
        listOf("Best rated", "Lists", "Well known").forEach { ui.onNodeWithText(it).performScrollTo().performClick(); ui.waitForIdle(); waitFor("Back"); shoot("r-find-${it.lowercase().replace(' ', '-')}"); ui.onNodeWithContentDescription("Back").performClick(); waitFor("Genres") }
    }

    @Test fun `the library starts with what is being played`() = open { ui.atHome(); shoot("home-quiet"); ui.toLibrary(); ui.onNode(hasText("Log") and hasClickAction()).assertIsDisplayed(); shoot("library-now") }
}

class DarkSocialTest : SocialRenders(Look.DARK)

class SocialFlowTest : SocialBase(Look.DARK) {
    /** What coming back from the browser leaves behind, without the browser. */
    @Suppress("UNCHECKED_CAST") private fun becomeSignedIn() {
        fun field(name: String) = Social::class.java.getDeclaredField(name).apply { isAccessible = true }
        val session = kotlinx.serialization.json.Json.decodeFromString(SignedIn.serializer(), java.io.File(app.filesDir, "social/session.json").readText())
        field("session").set(app.social, session)
        (field("live").get(app.social) as kotlinx.coroutines.flow.MutableStateFlow<SocialState>).value = SocialState(Known(me = net.me, names = "test.backlit"), true)
        ui.waitForIdle(); renew()
    }

    @Test fun `without joining there is no trace of it, and nobody is asked`() = open(before = { net.neighbourhood(); app.netUrl = net.url }) {
        ui.atHome()
        for (name in listOf("Library", "Profile", "Home")) { tab(name); ui.waitForIdle(); ui.onAllNodesWithText("Bluesky", substring = true).assertCountEquals(0); ui.onAllNodesWithText("Following").assertCountEquals(0) }
        menuOf("Celeste"); waitFor("Share image"); ui.onAllNodesWithText("Bluesky", substring = true).assertCountEquals(0)
        assertTrue("Not one question went out: ${net.asked}", net.asked.isEmpty())
        assertFalse(java.io.File(app.filesDir, "social").exists())
    }

    @Test fun `like, reply, follow, add and share from the screens`() = following {
        waitFor("Hard, but")
        ui.onAllNodesWithContentDescription("Like").onFirst().press(ui)
        ui.waitUntil(PATIENCE) { net.sent.any { net.client.like in it.second } }; waitFor("Take back your like")
        ui.onAllNodesWithText("Hard, but", substring = true).onFirst().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); waitFor("Add comment...")
        ui.onAllNodesWithContentDescription("Send comment").assertCountEquals(0)
        ui.onNode(hasSetTextAction()).performClick(); ui.onNode(hasSetTextAction()).performTextInput("On my list now"); ui.onNode(hasSetTextAction()).assertIsFocused(); ui.waitForIdle(); shoot("social-writing")
        ui.onNodeWithContentDescription("Send comment").performClick(); ui.onNode(hasSetTextAction()).assertIsNotFocused(); ui.onNode(hasSetTextAction()).assert(hasText("On my list now").not())
        ui.waitUntil(PATIENCE) { net.records[net.me]!!.any { it.key.startsWith(net.client.reply) } }; waitFor("On my list now"); ui.waitUntil(PATIENCE) { ui.onAllNodesWithText("Sending", substring = true).fetchSemanticsNodes().isEmpty() }; ui.onAllNodesWithText("On my list now").assertCountEquals(1); shoot("social-commented")
        ui.onNodeWithContentDescription("Delete your comment").performScrollTo().performClick(); waitFor("Delete your comment?"); shoot("social-delete-comment"); ui.onNodeWithText("Cancel").performClick(); ui.waitForIdle(); assertTrue(net.records[net.me]!!.any { it.key.startsWith(net.client.reply) })
        ui.onNodeWithContentDescription("Delete your comment").performScrollTo().performClick(); ui.onNodeWithText("Delete").performClick(); ui.waitUntil(PATIENCE) { net.records[net.me]!!.none { it.key.startsWith(net.client.reply) } }
        ui.onNodeWithContentDescription("Back").performClick(); waitFor("Mira finished"); ui.toSearch()
        ui.onNodeWithText("People").performScrollTo().performClick(); waitFor("Follow Ada")
        ui.onNodeWithContentDescription("Follow Ada").performScrollTo().performClick()
        ui.waitUntil(PATIENCE) { net.records[net.me]!!.containsKey("${net.client.follow}/${net.did("Ada")}") }
        ui.onNodeWithContentDescription("Search by name or handle").performClick(); waitFor("Genres"); ui.onNode(hasSetTextAction()).assertIsFocused(); ui.onNode(hasSetTextAction()).performTextInput("teo"); waitFor("@teo.bsky.social")
    }

    @Test fun `a game goes to Backlit, to Bluesky or to friends`() = joined {
        menuOf("Celeste"); waitFor("Everyone on Backlit"); ui.onAllNodesWithText("Share").onLast().performClick(); waitFor("Shared on Backlit")
        val first = net.records[net.me]!!.entries.single { it.key.startsWith(net.client.share) }.value.toString()
        assertTrue(first, "Celeste" in first && "\"score\":85" in first && "Chapter 7" in first); assertTrue(net.records[net.me]!!.none { it.key.startsWith(Client.POST) })
        assertTrue("The cover went along", net.sent.any { it.first.endsWith("uploadBlob") })
        ui.onNodeWithContentDescription("More options").performClick(); ui.onNodeWithText("Share").performClick(); waitFor("Everyone on Backlit")
        ui.onNodeWithText("Hide spoilers").performScrollTo().performClick(); ui.onNodeWithText("Everyone on Backlit").performClick(); ui.onNodeWithText("Backlit and Bluesky").performClick()
        waitFor("Spoilers in my review, so it stays in Backlit."); ui.onAllNodesWithText("Share").onLast().performClick(); waitFor("Shared on Backlit and Bluesky")
        val post = net.records[net.me]!!.entries.single { it.key.startsWith(Client.POST) }.value.toString()
        assertTrue(post, "8.5 out of 10" in post && "Chapter 7" !in post)
        ui.onNodeWithContentDescription("More options").performClick(); ui.onNodeWithText("Share").performClick(); waitFor("Everyone on Backlit")
        ui.onNodeWithText("Everyone on Backlit").performClick(); waitFor("1 person"); ui.onNodeWithText("Friends only").performClick(); ui.onAllNodesWithText("Share").onLast().performClick(); waitFor("Shared with your friends")
        assertEquals(1, net.records["${net.room(net.me)}/${net.me}"]!!.size); assertEquals(listOf(net.did("Mira")), net.members.toList())
        val left = net.records[net.me]!!.entries.single { it.key.startsWith(net.client.share) }.value.toString(); assertTrue("One public rating, whatever friends were shown", "scored" in left)
    }

    @Test fun `a list is shared with its covers`() = joined {
        tab("Library"); waitFor("Find in your library"); ui.bar("Playing"); ui.onAllNodes(hasText("Playing", substring = true) and hasClickAction() and isNotSelected()).onFirst().performClick()
        waitFor("Share this list"); ui.onNodeWithContentDescription("Share this list").performClick(); waitFor("Send as image"); shoot("social-share-list")
        ui.onNodeWithText("Share").performScrollTo().performClick(); waitFor("Shared on Backlit")
        val list = net.records[net.me]!!.entries.single { it.key.startsWith(net.client.share) }.value.toString(); assertTrue(list, "Outer Wilds" in list && "cover" in list)
    }

    @Test fun `the bell counts what is new, once, and never what was there before or what the user did`() = joined {
        val state = { app.social.state.value }; val mira = net.did("Mira"); val jonas = net.did("Jonas")
        shares(); look(); assertEquals("People who followed before are no news", 0, state().fresh); assertTrue(state().activity.any { it.what == What.FOLLOWED && it.at == 0L })
        val post = mine("Celeste"); tab("Community"); ui.waitForIdle(); ui.onNodeWithContentDescription("Activity").assertExists(); ui.onNodeWithContentDescription("Community").assertExists()
        runBlocking { app.social.like(post, true); app.social.reply(post, "Mine") }; look(); assertEquals(0, state().fresh)
        net.like(mira, post.uri); net.like(net.did("Teo"), post.uri); look()
        val likes = state().activity.first { it.what == What.LIKED_POST }; assertEquals("Two likes, one line", setOf(mira, net.did("Teo")), likes.by.toSet()); assertEquals(1, state().fresh)
        assertEquals("Likes counted once", 3, state().hearts(post.uri))
        waitFor("Activity, 1 new"); ui.onNodeWithContentDescription("Community, 1 new").assertExists(); ui.onNodeWithContentDescription("Activity, 1 new").press(ui); waitFor("liked your post about Celeste"); ui.waitUntil(PATIENCE) { ui.waitForIdle(); state().fresh == 0 }
        ui.onAllNodes(hasStateDescription("New")).assertCountEquals(1)
        ui.onNodeWithText("liked your post about Celeste", substring = true).performClick(); waitFor("Add comment..."); ui.onNodeWithContentDescription("Back").performClick(); waitFor("follows you"); ui.onNodeWithContentDescription("Back").performClick(); waitFor("Everyone")
        look(); assertEquals("Reading again makes nothing new", 0, state().fresh); ui.onNodeWithContentDescription("Activity").assertExists()
        // A like taken back and given again does not ring twice, and nobody blocked is in it.
        net.records[mira]!!.keys.filter { it.startsWith(net.client.like) && post.uri in net.records[mira]!![it].toString() }.forEach { net.records[mira]!!.remove(it) }; look(); assertEquals(1, state().activity.first { it.what == What.LIKED_POST }.by.size)
        net.say(jonas, post.uri, "Hello", 1); look(); assertEquals(1, state().fresh); assertEquals(What.COMMENTED, state().activity.single { it.found > state().known.lookedAt }.what)
        runBlocking { app.social.block(jonas) }; assertEquals(0, state().fresh); assertTrue(state().activity.none { jonas in it.by })
        // It is all still there when the app is opened again.
        assertEquals("Mira and Teo", namesOf(listOf("Mira", "Teo"))); assertEquals("Mira and 3 others", namesOf(listOf("Mira", "A", "B", "C")))
    }

    @Test fun `while the index is away nothing old turns into news`() {
        net.neighbourhood(); net.refuse = "getBacklinks" to 503
        open(before = { net.joined() }) {
            ui.atHome(); look(); assertNull(app.social.state.value.known.noticed); assertEquals(0, app.social.state.value.fresh)
            net.refuse = null; look(); assertTrue(app.social.state.value.activity.isNotEmpty()); assertEquals(0, app.social.state.value.fresh)
        }
    }

    @Test fun `a comment can be answered and liked, also between friends`() = following {
        val mira = net.did("Mira"); val post = app.social.state.value.feed.first { it.by == mira && it.title == "Celeste" }
        ui.onAllNodesWithText("Hard, but", substring = true).onFirst().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); waitFor("Same, and I would")
        ui.onAllNodesWithText("Reply").onFirst().press(ui); waitFor("Replying to Jonas"); ui.onNode(hasSetTextAction()).performTextInput("They broke me too"); ui.onNodeWithContentDescription("Send comment").performClick()
        ui.waitUntil(PATIENCE) { ui.waitForIdle(); net.records[net.me]!!.any { it.key.startsWith(net.client.reply) } && ui.onAllNodesWithText("Sending", substring = true).fetchSemanticsNodes().isEmpty() }
        val sent = net.records[net.me]!!.entries.single { it.key.startsWith(net.client.reply) }.value
        assertEquals("Older versions still see it under the post", post.uri, sent["subject"].obj()!!.text("uri")); assertEquals(replyOf(net.did("Jonas"), "strawberries"), sent["parent"].obj()!!.text("uri"))
        val lines = threads(app.social.state.value.replies(post.uri)); assertEquals(listOf(1, 0), lines.map { it.second.size }); assertEquals("They broke me too", lines[0].second.single().text)
        ui.onAllNodesWithText("Replying to", substring = true).assertCountEquals(0)
        ui.onAllNodesWithContentDescription("Like this comment").onFirst().press(ui); waitFor("Take back your like of this comment")
        ui.waitUntil(PATIENCE) { net.records[net.me]!!.any { it.key.startsWith(net.client.like) && "/${net.client.reply}/" in it.value.toString() } }
        look(); runBlocking { app.social.open(post) }; assertEquals("Still one after reading it again", 1, app.social.state.value.hearts(replyOf(net.did("Jonas"), "strawberries")))
        ui.onNodeWithContentDescription("Take back your like of this comment").press(ui); ui.waitUntil(PATIENCE) { net.records[net.me]!!.none { it.key.startsWith(net.client.like) } }
        // What is said between friends stays in their room.
        val secret = app.social.state.value.feed.first { it.friends }
        val first = runBlocking { app.social.reply(secret, "Only us") }; val second = runBlocking { app.social.reply(secret, "Still only us", first).also { app.social.like(first, true) } }
        val room = net.records["${net.room(mira)}/${net.me}"]!!; assertEquals(2, room.keys.count { it.startsWith(net.client.reply) }); assertEquals(1, room.keys.count { it.startsWith(net.client.like) }); assertEquals(first.uri, second.parent)
        assertTrue(net.records[net.me]!!.values.none { "Only us" in it.toString() || net.room(mira) in it.toString() })
        look(); assertTrue("The like of a comment survives reading the room again", app.social.state.value.liked(first.uri)); assertEquals(first.uri, app.social.state.value.replies(secret.uri).single { it.text == "Still only us" }.parent)
    }

    @Test fun `comments that answer each other in a circle, or something that is gone, are still shown`() {
        fun r(uri: String, at: Long, to: String? = null) = Reply(uri, "x", "p", uri, at, parent = to)
        assertEquals(listOf("a" to listOf("b", "c")), threads(listOf(r("c", 3, "b"), r("a", 1), r("b", 2, "a"))).map { it.first.uri to it.second.map { r -> r.uri } })
        assertEquals("Its comment was deleted", listOf("b"), threads(listOf(r("b", 2, "gone"))).map { it.first.uri })
        val round = threads(listOf(r("a", 1, "b"), r("b", 2, "a"))); assertEquals(setOf("a", "b"), round.flatMap { (head, under) -> under.map { it.uri } + head.uri }.toSet())
    }

    @Test fun `deleting a comment takes what answers it along`() = joined {
        shares(); val post = mine("Celeste"); val mira = net.did("Mira"); val noor = net.did("Noor")
        val first = runBlocking { app.social.reply(post, "Which chapter?") }; net.say(mira, post.uri, "The one with the wind", 3, first.uri); val hers = replyOf(mira, "wind")
        look(); val mine = runBlocking { app.social.reply(post, "Mine too", app.social.state.value.replies(post.uri).first { it.uri == hers }) }; net.say(noor, post.uri, "Lovely", 2)
        look(); runBlocking { app.social.open(post) }; val state = { app.social.state.value }
        assertEquals(4, state().replies(post.uri).size); assertEquals(setOf(hers, mine.uri), state().under(first).map { it.uri }.toSet()); assertTrue(state().activity.any { it.reply?.uri == hers })
        tab("Profile"); waitFor("Statistics"); ui.onAllNodesWithText("The one with the wind", substring = true).onFirst().press(ui); waitFor("Which chapter?")
        ui.onAllNodesWithContentDescription("Delete your comment").onFirst().press(ui); waitFor("2 replies to it go too"); shoot("social-delete-thread"); ui.onNodeWithText("Delete").performClick()
        ui.waitUntil(PATIENCE) { ui.waitForIdle(); state().replies(post.uri).size == 1 }
        assertTrue("The user's own answer further down is deleted too", net.records[net.me]!!.none { it.key.startsWith(net.client.reply) })
        assertTrue("Nobody can delete what is on someone else's server", net.records[mira]!!.any { it.key.startsWith(net.client.reply) })
        look(); runBlocking { app.social.open(state().known.posts[net.me]!!.first { it.uri == post.uri }) }
        assertEquals("It stays away after reading everything again", listOf("Lovely"), state().replies(post.uri).map { it.text }); assertTrue(state().activity.none { it.reply?.uri == hers })
    }

    @Test fun `answers to a comment someone else deleted go too, unless nobody can tell`() = following {
        val post = app.social.state.value.feed.first { it.by == net.did("Mira") && it.title == "Celeste" }; val noor = net.did("Noor"); val ada = net.did("Ada"); val jonas = net.did("Jonas")
        net.say(noor, post.uri, "First", 45); val first = replyOf(noor, "First"); net.say(ada, post.uri, "Second", 30, first); val texts = { app.social.state.value.replies(post.uri).map { it.text } }
        runBlocking { app.social.open(post) }; assertTrue("First" in texts() && "Second" in texts())
        net.records[noor]!!.remove(first.substringAfter("$noor/")); look(); runBlocking { app.social.open(post) }
        assertTrue("${texts()}", "First" !in texts() && "Second" !in texts())
        // The comment is there, but its server does not answer.
        net.say(jonas, post.uri, "Third", 20, "at://did:web:away.example/${net.client.reply}/r1"); look(); runBlocking { app.social.open(post) }; assertTrue("${texts()}", "Third" in texts())
    }

    @Test fun `what stands below a comment`() {
        fun r(uri: String, to: String? = null) = Reply(uri, "x", "p", uri, 1, parent = to)
        val all = listOf(r("a"), r("b", "a"), r("c", "b"), r("d"), r("e", "f"), r("f", "e"), r("g", "missing"))
        assertEquals(listOf("b", "c"), below("a", all).map { it.uri }); assertEquals(listOf("f"), below("e", all).map { it.uri })
        assertEquals(listOf("a", "d", "e", "f", "g"), standing(all, setOf("b")).map { it.uri }); assertEquals(listOf("a", "b", "c", "d", "e", "f"), standing(all, setOf("missing")).map { it.uri })
    }

    @Test fun `a post is edited where it stands, and keeps its likes and comments`() = joined {
        shares(); val post = mine("Celeste"); val mira = net.did("Mira"); net.like(mira, post.uri); net.say(mira, post.uri, "Lovely", 3); look()
        tab("Profile"); waitFor("Statistics"); ui.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Lovely", substring = true)); ui.onAllNodesWithText("Lovely", substring = true).onFirst().press(ui); waitFor("Add comment...")
        ui.onAllNodesWithContentDescription("More options").onLast().performClick(); ui.onAllNodesWithText("Send a link").assertCountEquals(if (BuildConfig.SIGN_IN_PAGE.isEmpty()) 0 else 1); ui.onNodeWithText("Edit post").performClick(); waitFor("Save changes"); ui.onNodeWithText("Save changes").assertIsNotEnabled()
        ui.onNode(hasSetTextAction() and hasText("Your words")).performTextInput("Second thoughts"); ui.onNodeWithText("Has spoilers").performClick(); shoot("social-edit"); ui.onNodeWithText("Save changes").performClick()
        ui.waitUntil(PATIENCE) { ui.waitForIdle(); mine("Celeste").words == "Second thoughts" }; waitFor("edited")
        val kept = net.records[net.me]!!.entries.single { post.key in it.key }.value; assertEquals("true", kept["spoilers"].toString()); assertTrue("cover and the rest stay", "game" in kept && "createdAt" in kept)
        look(); val now = mine("Celeste"); assertEquals(post.uri, now.uri); assertEquals(post.at, now.at); assertTrue(now.edited && now.spoilers); assertEquals(1, app.social.state.value.hearts(now.uri)); assertEquals("Lovely", app.social.state.value.replies(now.uri).single().text)
        // Nothing left of the words takes the spoiler mark with it, and an edit that fails leaves the post alone.
        net.refuse = "putRecord" to 503; try { runBlocking { app.social.edit(now, "Lost", false) }; fail() } catch (e: SocialException) { }; net.refuse = null; assertEquals("Second thoughts", mine("Celeste").words)
        runBlocking { app.social.edit(mine("Celeste"), "  ", true) }; assertFalse("spoilers" in net.records[net.me]!!.entries.single { post.key in it.key }.value)
    }

    @Test fun `a link opens the post or the person it names, and nothing else`() {
        val kind = net.client.share; val mira = net.did("Mira"); val home = "https://someone.github.io/backlit"
        val post = Post("at://$mira/$kind/k1", "c", mira, 0, Kind.FINISHED, "Celeste")
        assertEquals("$home/?post=$mira/k1", Way.to(home, post)); assertNull("Between friends stays there", Way.to(home, post.copy(friends = true))); assertNull(Way.to("", post)); assertNull(Way.to("", mira))
        assertEquals(post.uri, Way.read(Way.to(home, post)!!.substringAfter("?"), kind)!!.post); assertEquals(mira, Way.read(Way.to(home, mira)!!.substringAfter("?"), kind)!!.person); assertEquals(mira, Way.read("person=" + mira.replace(":", "%3A"), kind)!!.person)
        for (bad in listOf(null, "", "post=", "post=x/y", "post=$mira", "post=$mira/", "post=$mira/..", "post=$mira/a/b", "post=$mira/a%2Fb", "post=$mira/a?b", "person=robin", "person=did:plc:x", "person=$mira/../x", "state=1&code=2", "post=%zz", "person=" + "%2F".repeat(9))) assertNull("$bad", Way.read(bad, kind))
    }

    private fun link(query: String) = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("app.backlit:/open?$query"), app, MainActivity::class.java)

    @Test fun `a link to a post that was never read fetches it`() {
        net.neighbourhood(); val far = net.person("Far"); val uri = net.share(far, "Citizen Sleeper", 3000, text = "Dice and kindness", marked = false).let { "at://$far/${net.client.share}/" + net.records[far]!!.keys.single { it.startsWith(net.client.share) }.substringAfter("/") }
        open(before = { net.joined() }, start = link("post=" + uri.removePrefix("at://").replace("/${net.client.share}/", "/"))) { waitFor("Dice and kindness"); waitFor("Far"); ui.onNodeWithContentDescription("Back").performClick(); ui.atHome() }
    }
    @Test fun `a link works without an account too, and a dead one goes home again`() {
        net.neighbourhood(); val mira = net.did("Mira"); val key = net.records[mira]!!.entries.first { it.key.startsWith(net.client.share) && "Celeste" in it.value.toString() }.key.substringAfter("/")
        open(before = { app.netUrl = net.url }, start = link("post=$mira/$key")) { waitFor("Hard, but"); assertFalse(app.social.state.value.joined); ui.onAllNodesWithText("Reply").assertCountEquals(0) }
        open(before = { app.netUrl = net.url }, start = link("post=$mira/gone")) { waitFor("This post is not there any more"); ui.atHome() }
    }
    @Test fun `a link to a person opens their page`() { net.neighbourhood(); open(before = { net.joined() }, start = link("person=" + net.did("Mira"))) { waitFor("Mostly platformers") } }

    @Test fun `a post is only deleted after a second tap`() = joined {
        shares(); tab("Profile"); waitFor("Statistics"); ui.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasContentDescription("Comment")); ui.onAllNodes(hasContentDescription("Comment")).onFirst().press(ui); waitFor("Add comment...")
        fun ask() { ui.onNodeWithContentDescription("More options").performClick(); ui.onNodeWithText("Delete post").performClick(); waitFor("Delete this post?") }
        ask(); shoot("social-delete-post"); ui.onNodeWithText("Cancel").performClick(); ui.waitForIdle(); assertEquals(2, net.records[net.me]!!.count { it.key.startsWith(net.client.share) })
        ask(); ui.onNodeWithText("Delete").performClick(); ui.waitUntil(PATIENCE) { ui.waitForIdle(); net.records[net.me]!!.count { it.key.startsWith(net.client.share) } == 1 }; waitFor("Statistics")
    }

    @Test fun `the comment mark opens the page ready to write, and what could not be sent comes back`() = following {
        waitFor("Hard, but"); ui.onAllNodesWithContentDescription("Comment").onFirst().press(ui); waitFor("Add comment...")
        ui.waitUntil(PATIENCE) { ui.waitForIdle(); ui.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().size == 1 }
        net.refuse = "createRecord" to 503; ui.onNode(hasSetTextAction()).performTextInput("Not today"); ui.onNodeWithContentDescription("Send comment").performClick()
        ui.waitUntil(PATIENCE) { ui.waitForIdle(); ui.onAllNodes(hasSetTextAction() and hasText("Not today")).fetchSemanticsNodes().size == 1 }; ui.onAllNodesWithText("Sending", substring = true).assertCountEquals(0)
    }

    @Test fun `a like fills the heart and lets sparks go`() = following {
        waitFor("Hard, but"); ui.onAllNodesWithText("Hard, but", substring = true).onFirst().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); waitFor("Add comment...")
        ui.mainClock.autoAdvance = false; ui.onNodeWithContentDescription("Like").performClick(); listOf(80, 100, 90, 90, 140, 200).forEachIndexed { i, ms -> ui.mainClock.advanceTimeBy(ms.toLong()); shoot("like-$i") }; ui.mainClock.autoAdvance = true; waitFor("Take back your like")
        ui.onNodeWithContentDescription("Take back your like").performClick(); waitFor("Like"); ui.waitUntil(PATIENCE) { net.records[net.me]!!.none { it.key.startsWith(net.client.like) } }
    }

    /** Ids on Bluesky have no 0, 1, 8 or 9. */
    private fun named(i: Int) = "Player" + "$i".map { 'b' + (it - '0') }.joinToString("")
    private val page get() = ui.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange))
    private fun people(n: Int, marked: Boolean) = (1..n).map { i -> net.person(named(i)).also { net.share(it, "Game $i", i, marked = marked) } }
    private fun titles() = app.social.state.value.everyone.map { it.title }

    @Test fun `every public share is found through its mark, page by page, and friends-only is not marked`() = open(before = { net.neighbourhood(); people(90, true); net.joined() }) {
        ui.atHome(); toFeed(); val state = { app.social.state.value }
        assertNotNull(state().known.next); val first = titles(); assertEquals("Newest first", first, state().everyone.sortedByDescending { it.at }.map { it.title }); assertTrue("$first", "Game 5" in first && "Game 90" !in first)
        kotlinx.coroutines.runBlocking { app.social.more() }; val second = titles(); assertEquals("Nothing slips in above what was read", first, second.take(first.size)); assertTrue(second.size > first.size)
        renew(); assertEquals("Looking for news keeps the place", second, titles())
        kotlinx.coroutines.runBlocking { repeat(4) { app.social.more() } }; assertNull(state().known.next); assertEquals((1..90).map { "Game $it" }.toSet(), titles().filter { it.startsWith("Game ") }.toSet())
        assertTrue("Someone Bluesky flagged stays out", "Not for strangers" !in titles()); assertTrue("Friends-only is not in the index", state().known.wall.none { it.startsWith("at:space") })
        net.records[net.did(named(3))]!!.clear(); renew(); assertTrue("What was deleted goes", "Game 3" !in titles()); assertTrue("Someone at the very end stays there", "Game 90" in titles()); ui.waitForIdle()
        page.performScrollToNode(hasText("Game 60", substring = true))
    }

    @Test fun `one account cannot fill Everyone, and all of it stays on its profile`() = open(before = { net.neighbourhood(); val loud = net.person("Loud"); repeat(60) { net.share(loud, "Loud $it", it / 6) }; people(5, true); net.joined() }) {
        ui.atHome(); toFeed(); kotlinx.coroutines.runBlocking { repeat(3) { app.social.more() } }; ui.waitUntil(PATIENCE) { kotlinx.coroutines.runBlocking { app.social.more() }; ui.waitForIdle(); "Game 5" in titles() }; assertEquals(3, titles().count { it.startsWith("Loud ") })
        kotlinx.coroutines.runBlocking { app.social.follow(Person(net.did("Loud"))) }; ui.waitUntil(PATIENCE) { ui.waitForIdle(); titles().count { it.startsWith("Loud ") } > 10 }
    }

    @Test fun `the feed loads more by itself on the way down`() = open(before = { net.neighbourhood(); people(90, true); net.joined() }) {
        ui.atHome(); toFeed(); assertTrue("Game 60" !in titles())
        page.performScrollToNode(hasContentDescription("Loading older posts")); ui.waitUntil(PATIENCE) { ui.waitForIdle(); "Game 60" in titles() }
        net.refuse = "getBacklinks" to 503; page.performScrollToNode(hasContentDescription("Loading older posts") or hasText("Older posts did not load", substring = true)); waitFor("Older posts did not load. Try again"); shoot("social-feed-stuck")
        net.refuse = null; ui.onNodeWithText("Older posts did not load. Try again").press(ui); ui.waitUntil(PATIENCE) { ui.waitForIdle(); "Game 90" in titles() }
    }

    @Test fun `a page asked for while the one before is still being finished comes too`() = open(before = { net.neighbourhood(); people(90, true); net.joined() }) {
        ui.atHome(); toFeed(); net.meanwhile = "getProfiles" to { Thread.sleep(500) }
        kotlinx.coroutines.runBlocking {
            val before = app.social.state.value.known.next!!; val one = launch(Dispatchers.IO) { app.social.more() }
            val then = app.social.state.first { it.known.next != before }.known.next!!; assertTrue(one.isActive); app.social.more(); one.join()
            assertNotEquals(then, app.social.state.value.known.next)
        }
    }

    @Test fun `while the index is away, or for shares from before the mark, people are asked one by one`() {
        open(before = { net.neighbourhood(); people(90, false); net.joined(); net.refuse = "getBacklinks" to 503 }) {
            ui.atHome(); toFeed(); assertNull(app.social.state.value.known.next); assertEquals((1..90).toSet(), titles().filter { it.startsWith("Game ") }.map { it.drop(5).toInt() }.toSet())
        }
    }

    @Test fun `the mark is in what is shared with everyone and not in what is for friends`() = joined {
        menuOf("Celeste"); waitFor("Everyone on Backlit"); ui.onAllNodesWithText("Share").onLast().performClick(); waitFor("Shared on Backlit")
        val record = net.records[net.me]!!.entries.single { it.key.startsWith(net.client.share) }.value.toString(); assertTrue(record, "\"app\":\"$MARK\"" in record && markOf("Celeste") in record)
        val draft = Draft(Kind.FINISHED, "Hades"); fun of(marked: Boolean) = recordOf(draft, "x", null, emptyList(), null, 0, marked).toString()
        assertTrue(MARK in of(true)); assertTrue("backlit:" !in of(false)); assertEquals("backlit:app", MARK); assertEquals(markOf("Hades"), markOf("HADES"))
    }

    @Test fun `someone blocked is gone, and can come back`() = following {
        ui.onAllNodes(hasText("Mira finished")).onFirst().performClick(); waitFor("You and Mira"); ui.onAllNodesWithContentDescription("More options").onFirst().performClick(); ui.onNodeWithText("Report").performClick()
        waitFor("Report Mira"); ui.onNodeWithText("Spam").performClick(); shoot("social-report"); ui.onNodeWithText("Send report").performClick(); ui.waitUntil(PATIENCE) { net.sent.any { "reasonSpam" in it.second } }
        ui.waitUntil(PATIENCE) { ui.onAllNodesWithText("Report Mira").fetchSemanticsNodes().isEmpty() }
        ui.onAllNodesWithContentDescription("More options").onFirst().performClick(); ui.onNodeWithText("Block Mira").performClick(); waitFor("Mira is blocked")
        ui.waitUntil(PATIENCE) { net.members.isEmpty() }; ui.onAllNodesWithText("Mira finished").assertCountEquals(0)
        assertEquals(setOf(net.did("Mira")), app.social.state.value.known.blocked)
    }

    @Test fun `everything shared can be taken back, and the tab goes with it`() = joined {
        net.share(net.me, "Old one", 5); ui.onAllNodesWithContentDescription("Settings").onFirst().performClick(); waitFor("@robin.bsky.social"); ui.part("@robin.bsky.social"); waitFor("Delete what I shared")
        ui.onNodeWithText("Delete what I shared and sign out").press(ui); ui.onNodeWithText("Delete and sign out").performClick(); ui.waitUntil(PATIENCE) { ui.waitForIdle(); !app.social.state.value.joined }; waitFor("Connections")
        assertTrue("${net.records[net.me]!!.keys}", net.records[net.me]!!.isEmpty()); assertFalse(app.social.state.value.joined)
        ui.onNodeWithContentDescription("Back").performScrollTo().performClick(); ui.atHome(); ui.onAllNodesWithText("Following").assertCountEquals(0)
    }

    @Test fun `without a connection what was read stays`() = following { net.refuse = "xrpc" to 503; ui.onAllNodesWithContentDescription("Like").onFirst().press(ui); waitFor("Bluesky did not answer"); ui.onAllNodesWithContentDescription("Take back your like").assertCountEquals(0); waitFor("Mira finished") }

    @Test fun `what a trial build kept does not follow into one with a name of its own`() = open(before = { net.neighbourhood(); net.joined(names = "io.github.someone.backlit") }) { ui.atHome(); ui.onAllNodesWithText("Following").assertCountEquals(0); assertFalse(app.social.state.value.joined) }

    @Test fun `the page for Bluesky says the same as the app`() {
        val script = generateSequence(java.io.File("").absoluteFile) { it.parentFile }.map { java.io.File(it, "site/make.py") }.first { it.exists() }
        val copy = java.io.File(app.cacheDir, "site/make.py").apply { parentFile!!.mkdirs(); writeText(script.readText()) }
        java.io.File(script.parentFile, "page").copyRecursively(java.io.File(copy.parentFile, "page"), overwrite = true)
        val run = ProcessBuilder("python3", copy.path, "https://someone.github.io/backlit").redirectErrorStream(true).start()
        val said = run.inputStream.bufferedReader().readText(); assertEquals(said, 0, run.waitFor())
        val client = Client("https://someone.github.io/backlit/oauth-client-metadata.json")
        val page = kotlinx.serialization.json.Json.parseToJsonElement(java.io.File(copy.parentFile, "upload/backlit/oauth-client-metadata.json").readText()).toString()
        assertTrue("The page itself", java.io.File(copy.parentFile, "upload/backlit/index.html").exists()); assertTrue("What only counts at the top, and what makes GitHub serve it", java.io.File(copy.parentFile, "upload/.well-known/assetlinks.json").exists() && java.io.File(copy.parentFile, "upload/.nojekyll").exists())
        assertTrue(page, "\"client_id\":\"${client.id(true)}\"" in page && "\"scope\":\"${client.scope(true)}\"" in page && "\"${client.scheme}:${Client.BACK}\"" in page && client.page in said)
        // The app opens links to exactly the page. A sign-in on the web that came back there would end up in the app.
        fun made(name: String) = java.io.File(copy.parentFile, "upload/backlit/$name").readText()
        assertTrue("\"redirect_uris\": [\n    \"https://someone.github.io/backlit/signed-in.html\"" in made("web-client-metadata.json").replace("\r", "")); assertTrue("\"back\": \"https://someone.github.io/backlit/signed-in.html\"" in made("index.html") || "\"back\":\"https://someone.github.io/backlit/signed-in.html\"" in made("index.html"))
        assertEquals("The same page", made("index.html"), made("signed-in.html"))
    }

    @Test fun theWebAppTakesTitlesForTheSameGameAsTheAppDoes() {
        val file = generateSequence(java.io.File("").absoluteFile) { it.parentFile }.map { java.io.File(it, "site/titles.json") }.first { it.exists() }
        val titles = kotlinx.serialization.json.Json.decodeFromString<Map<String, String>>(file.readText())
        assertEquals(titles.toString(), titles.mapValues { core(it.key) }.toString())
    }

    @Test fun `the profile has the diary for everyone and the shares of whoever joined`() = joined {
        shares()
        tab("Profile"); waitFor("@robin.bsky.social"); waitFor("Statistics"); ui.onAllNodesWithText("Sign in or sign up").assertCountEquals(0)
        val mine = app.social.state.value.known.posts[net.me].orEmpty().map { it.title }; assertTrue("$mine", mine.isNotEmpty())
        ui.onNodeWithText("Diary").assertIsSelected(); ui.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasContentDescription("Like")); ui.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("@robin.bsky.social")); ui.onNode(hasText("@robin.bsky.social")).performScrollTo().performClick(); waitFor("Back")
        ui.onNodeWithContentDescription("Back").performScrollTo().performClick(); waitFor("Statistics")
    }

    @Test fun `joining and signing out leave the profile open`() = open(before = { net.neighbourhood(); app.netUrl = net.url }) {
        ui.atHome(); tab("Profile"); waitFor("Sign in or sign up")
        net.joined(); becomeSignedIn(); waitFor("@robin.bsky.social"); ui.onNode(hasContentDescription("Profile") and isSelectable()).assertIsSelected(); waitFor("Statistics"); tab("Community"); waitFor("Following"); tab("Profile"); waitFor("@robin.bsky.social")
        kotlinx.coroutines.runBlocking { app.social.leave(false) }; waitFor("Sign in or sign up"); ui.onNode(hasContentDescription("Profile") and isSelectable()).assertIsSelected(); waitFor("Statistics")
    }

    @Test fun `the profile works with an empty library`() = open(before = { net.neighbourhood(); app.netUrl = net.url; Unit }, full = false) { waitFor("Profile"); tab("Profile"); waitFor("No entries yet"); waitFor("Sign in or sign up"); shoot("profile-empty") }

    @Test fun `Everyone holds strangers too, Following does not, and the choice is kept`() = following {
        val state = { app.social.state.value }
        assertTrue(state().everyone.any { it.by == net.did("Noor") }); assertTrue("Someone Bluesky flagged is not put in front of strangers", state().everyone.none { it.by == net.did("Teo") })
        assertTrue(state().following.none { it.by == net.did("Noor") }); assertEquals(state().everyone, state().feed)
        ui.onNodeWithText("Following").press(ui); ui.waitUntil(PATIENCE) { ui.waitForIdle(); !state().known.everyone }; assertEquals(state().following, state().feed)
        ui.waitUntil(PATIENCE) { ui.waitForIdle(); java.io.File(app.filesDir, "accounts").walk().any { it.isFile && "\"everyone\":false" in it.readText() } }
        kotlinx.coroutines.runBlocking { app.social.block(net.did("Noor")) }; assertTrue(state().everyone.none { it.by == net.did("Noor") })
    }

    @Test fun `a chosen picture is seen by others and stays on the phone without an account`() {
        joined {
            toFeed(); waitFor("Mira finished"); val state = app.social.state.value
            assertEquals("fox", state.person(net.did("Mira")).icon); assertNotNull(Faces.of("fox")); assertNull("One from a later version is a letter here", Faces.of("from-a-later-version"))
            tab("Profile"); ui.onNode((hasText("Edit profile") or hasContentDescription("Edit profile")) and hasClickAction()).performClick(); waitFor("Only in Backlit"); shoot("profile-edit")
            ui.onAllNodes(hasScrollToKeyAction() and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.HorizontalScrollAxisRange) and hasAnyChild(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.RadioButton))).onLast().performScrollToNode(hasContentDescription("Owl")); ui.onNodeWithContentDescription("Owl").press(ui); ui.onNode(hasText("Save")).press(ui); ui.waitUntil(PATIENCE) { ui.waitForIdle(); net.records[net.me]!!["${net.client.profile}/self"].toString().contains("\"icon\":\"owl\"") }
            ui.waitUntil(PATIENCE) { ui.waitForIdle(); app.social.state.value.me?.icon == "owl" }; shoot("profile-owl")
            ui.waitUntil(PATIENCE) { ui.waitForIdle(); kotlinx.coroutines.runBlocking { app.settings.values.first().face } == "owl" }
        }
        java.io.File(app.filesDir, "social").deleteRecursively()
    }

    @Test fun `someone without an account has a picture too`() = open(before = { net.neighbourhood(); app.netUrl = net.url }) {
        ui.atHome(); tab("Profile"); ui.onNode((hasText("Edit profile") or hasContentDescription("Edit profile")) and hasClickAction()).performClick(); waitFor("Only on this phone until you sign in")
        ui.onAllNodes(hasScrollToKeyAction() and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.HorizontalScrollAxisRange) and hasAnyChild(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.RadioButton))).onLast().performScrollToNode(hasContentDescription("Rocket")); ui.onNodeWithContentDescription("Rocket").press(ui); ui.onNode(hasText("Save")).press(ui); ui.waitUntil(PATIENCE) { ui.waitForIdle(); kotlinx.coroutines.runBlocking { app.settings.values.first().face } == "rocket" }; shoot("profile-rocket")
        assertTrue("${net.asked}", net.asked.isEmpty())
    }

    @Test fun `the pictures have names that never clash`() { assertEquals(Faces.all.size, Faces.all.map { it.id }.toSet().size); assertEquals(24, Faces.all.size); assertTrue(Faces.all.all { it.id.matches(Regex("[a-z]{2,20}")) }) }

    @Test fun `five tabs fit on a narrow phone, and nearly all have room for a name`() {
        for (size in listOf("+w390dp-h844dp", "+w360dp-h740dp", "+w320dp-h640dp")) {
            org.robolectric.RuntimeEnvironment.setQualifiers(size)
            joined {
                tab("Community"); ui.waitForIdle(); shoot("social-dock$size".replace("+", "-"))
                val places = listOf("Home", "Search", "Community", "Library", "Profile").map { ui.onNode(tabNamed(it)).assertWidthIsAtLeast(40.dp).assertHeightIsAtLeast(48.dp).getUnclippedBoundsInRoot() }
                places.zipWithNext { a, b -> assertTrue("$a $b", a.right <= b.left + 1.dp) }; assertTrue("$places", places.first().left >= 8.dp && places.last().right <= (size.substring(2, 5).toInt() - 8).dp)
                if (size != "+w320dp-h640dp") assertTrue("The open one has room for its name: $places", places[2].right - places[2].left > 100.dp)
            }
        }
    }

    @Test fun `the dock jumps over what is between`() = joined { ui.atHome(); tab("Profile"); waitFor("Statistics"); tab("Home"); ui.atHome(); tab("Library"); waitFor("Find in your library"); tab("Profile"); waitFor("Statistics") }

    // Ratings

    private fun own() = net.records[net.me].orEmpty().filterKeys { it.startsWith(net.client.share + "/") }
    private fun until(what: String, ok: () -> Boolean) = try { ui.waitUntil(PATIENCE) { ui.waitForIdle(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200)); ok() } } catch (e: Throwable) { throw AssertionError("$what: ${own()} ${app.social.state.value.known.owed}", e) }
    private fun idOf(title: String) = runBlocking { app.library.entries.first().first { it.game.title == title }.game.id }
    private fun JsonObject.said(name: String) = (this[name] as? JsonPrimitive)?.content

    @Test fun `a score changed while the last one is on its way is not lost`() = joined {
        val celeste = idOf("Celeste")
        gameOf("Celeste"); ui.onNode(clicks("Edit your review")).press(ui); waitFor("Save"); ui.onNodeWithText("Save").performClick(); until("rated") { own().size == 1 }
        net.slow = 2_000; val before = net.arriving
        runBlocking { app.library.rate(celeste, 60) }; until("under way") { net.arriving > before }
        runBlocking { app.library.rate(celeste, 65) }; until("the second one") { own().values.single().said("score") == "65" }
        net.slow = 0; until("settled") { app.social.state.value.known.owed.isEmpty() }; assertEquals("65", own().values.single().said("score"))
    }

    @Test fun `a score is public only after the user said so, and there is one of it for each game`() = joined {
        val celeste = idOf("Celeste"); val hades = idOf("Hades")
        runBlocking { app.library.rate(hades, 77) }; repeat(20) { ui.waitForIdle(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200)) }
        assertTrue("Nothing goes out before the user chose", own().isEmpty())

        gameOf("Celeste"); ui.onNode(clicks("Edit your review")).press(ui); waitFor("Save"); ui.onNodeWithText("Spoilers").performScrollTo().performClick(); ui.onNodeWithText("Save").performClick()
        until("rated") { own().size == 1 }
        val (key, first) = own().entries.single()
        assertEquals(listOf("true", markOf("Celeste"), "backlit:score/85", markOf("Celeste"), "true"), listOf("rating", "about", "scored", "said", "spoilers").map { first.said(it) })
        assertEquals(Seen.EVERYONE, app.social.state.value.known.rates); waitFor("Everyone")

        // A change of mind changes the same record, and its day stays
        runBlocking { app.library.rate(celeste, 91) }; until("changed") { own().values.single().said("score") == "91" }
        assertEquals(key, own().keys.single()); assertEquals("backlit:score/91", own().values.single().said("scored")); assertEquals(first.said("createdAt"), own().values.single().said("createdAt")); assertEquals("The choice about spoilers stays", "true", own().values.single().said("spoilers"))

        // The choice holds for the next game too, where it is the first score
        val fresh = runBlocking { app.library.add(Game(title = "Sable", shelf = Shelf.BACKLOG), "PC", 0) }; repeat(20) { Thread.sleep(50); ui.waitForIdle(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200)) }
        runBlocking { app.library.rate(fresh, 70) }; until("next") { own().values.any { it.said("scored") == "backlit:score/70" } }
        runBlocking { app.library.rate(hades, 78) }; repeat(20) { ui.waitForIdle(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200)) }
        assertEquals("A score from before that was never shared stays here", 2, own().size)

        // Brought in from elsewhere is not shared either
        runBlocking { assertEquals(2, app.library.addRows(Csv.read("Title,Status,Score,Review\nInside,Finished,9.5,Quiet and exact\nFez,Finished,8,")!!)) }
        runBlocking { app.library.add(Game(title = "Cocoon", shelf = Shelf.FINISHED, tenths = 88), "PC", 0) }; repeat(20) { ui.waitForIdle(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200)) }; assertEquals(2, own().size)

        // Without a score and without words there is nothing left to show
        runBlocking { app.library.rate(fresh, null) }; until("taken back") { own().size == 1 }
        app.social.state.value.rated("Celeste")!!.let { assertEquals(91, it.tenths) }

        // For friends only it moves to their room and leaves no mark behind
        ui.onNode(clicks("Change who sees it")).press(ui); waitFor("You follow each other"); ui.onNodeWithText("Friends only").performClick()
        until("friends") { own().isEmpty() }; val theirs = net.records["${net.room(net.me)}/${net.me}"]!!.values.single(); assertEquals("true", theirs.said("rating")); assertNull(theirs.said("about")); assertNull(theirs.said("scored"))
        waitFor("Friends only"); ui.onNode(clicks("Change who sees it")).press(ui); waitFor("Nobody else sees it"); ui.onNodeWithText("Just this phone").performClick()
        until("phone") { net.records["${net.room(net.me)}/${net.me}"]!!.isEmpty() }; assertEquals(91, runBlocking { app.library.entry(celeste)!!.game.tenths })
    }

    @Test fun `words that come later make a new post, and likes keep the old one alive`() = joined {
        fun rate(words: String, tenths: Int, to: Seen = Seen.EVERYONE) = runBlocking { app.social.rate(Draft(Kind.FINISHED, "Celeste", 2018, tenths = tenths, words = words, rating = true), to) }
        rate("", 80); val first = own().keys.single(); rate("", 82); assertEquals(first, own().keys.single())
        rate("Now I have words", 82); assertEquals(1, own().size); assertFalse(first in own())
        val written = app.social.state.value.rated("Celeste")!!; rate("Better words", 84); assertEquals(written.uri, app.social.state.value.rated("Celeste")!!.uri)
        // Sharing the game again takes the place of the rating. What somebody liked stays, without counting twice.
        net.like(net.did("Mira"), written.uri)
        runBlocking { app.social.share(Draft(Kind.FINISHED, "Celeste", 2018, tenths = 90, rating = true), Audience.BACKLIT) }
        assertEquals(2, own().size); assertEquals(listOf("backlit:score/90"), own().values.mapNotNull { it.said("scored") }); assertEquals(90, app.social.state.value.rated("celeste")!!.tenths)
        rate("", 90, Seen.PHONE); assertEquals(1, own().size)
        assertNull(app.social.state.value.rated("Celeste"))
    }

    @Test fun `what was sent without an answer is not sent twice`() = joined {
        val said = Draft(Kind.FINISHED, "Celeste", 2018, tenths = 80, words = "Once")
        // It arrives, and the answer gets lost.
        net.lose = "createRecord"; runBlocking { assertThrows(SocialException::class.java) { runBlocking { app.social.share(said, Audience.BACKLIT) } } }; assertEquals(1, own().size)
        net.lose = null; val made = runBlocking { app.social.share(said, Audience.BACKLIT) }; assertEquals(1, own().size); assertEquals(own().keys.single().substringAfter("/"), made.key)
        runBlocking { app.social.share(said, Audience.BACKLIT) }; assertEquals("Meant twice is written twice", 2, own().size)
        val post = app.social.state.value.postsBy(net.me).first()
        net.lose = "createRecord"; runBlocking { assertThrows(SocialException::class.java) { runBlocking { app.social.reply(post, "Hm") } } }
        net.lose = null; runBlocking { app.social.reply(post, "Hm") }; assertEquals(1, net.records[net.me]!!.keys.count { it.startsWith(net.client.reply + "/") })
    }

    @Test fun `a like given while everything is read again stays`() = joined {
        until("quiet") { !app.social.state.value.busy && app.social.state.value.feed.isNotEmpty() }; val post = app.social.state.value.feed.first { it.by != net.me && !it.friends }
        net.behind = net.client.like
        val read = kotlin.concurrent.thread { runBlocking { app.social.refresh(force = true) } }
        until("reading") { net.held > 0 }; runBlocking { app.social.like(post, true) }; net.behind = null; read.join()
        assertTrue(app.social.state.value.liked(post.uri))
    }

    @Test fun `what nothing leads to any more is let go of`() {
        fun post(by: String, n: Int) = Post(uri = "at://$by/x/$n", cid = "", by = by, at = n.toLong(), kind = Kind.STARTED, title = "G$n")
        val k = Known(me = "me", follows = setOf("a"), others = setOf("b"), posts = mapOf("me" to List(900) { post("me", 900 - it) }, "a" to List(600) { post("a", 600 - it) }, "b" to List(90) { post("b", 90 - it) }),
            likes = listOf(Like("1", "me", "at://b/x/1"), Like("2", "c", "at://b/x/1"), Like("3", "c", "at://b/x/90")), hearts = mapOf("at://b/x/1" to 4, "at://b/x/90" to 2), people = mapOf("c" to Person("c", askedAt = 5), "old" to Person("old", askedAt = 5)), icons = mapOf("old" to "fox"), marks = mapOf("some b" to "1", "old" to "2"))
        val t = k.trimmed(now = 9_000_000_000L)
        assertEquals(listOf(900, 500, 60), listOf("me", "a", "b").map { t.posts[it]!!.size }); assertEquals("The newest stay", 90L, t.posts["b"]!!.first().at)
        assertEquals("The user's own likes stay", listOf("1", "3"), t.likes.map { it.uri }); assertEquals(setOf("at://b/x/90"), t.hearts.keys); assertEquals(setOf("c"), t.people.keys); assertTrue(t.icons.isEmpty()); assertEquals(setOf("some b"), t.marks.keys)
    }

    @Test fun `the average counts people, and waits until there are enough`() = joined {
        listOf("Ines", "Lou", "Sami", "Tess").forEachIndexed { i, n -> net.rate(net.person(n), "Celeste", 70 + i * 10, 9) }
        net.rate(net.did("Tess"), "Celeste", 20, 5) // The same person again, as a tampered app would.
        fun fresh() = runBlocking { app.social.state.value.known.let { }; Social::class.java.getDeclaredField("live").apply { isAccessible = true }.get(app.social).let { @Suppress("UNCHECKED_CAST") (it as kotlinx.coroutines.flow.MutableStateFlow<SocialState>).value.let { s -> it.value = s.copy(known = s.known.copy(tallies = emptyMap())) } }; app.social.count("Celeste")!! }
        assertEquals(mapOf(70 to 1, 80 to 1, 90 to 1, 20 to 1), fresh().scores); assertFalse(fresh().enough)
        runBlocking { app.social.rate(Draft(Kind.FINISHED, "Celeste", tenths = 100, rating = true), Seen.EVERYONE) }
        assertEquals("The user's own counts at once", 72, app.social.state.value.tally("Celeste")!!.average); assertTrue(app.social.state.value.tally("Celeste")!!.enough)
        assertEquals(app.social.state.value.tally("Celeste")!!.scores, fresh().scores)
        runBlocking { app.social.remove(app.social.state.value.rated("Celeste")!!) }; assertFalse(app.social.state.value.tally("Celeste")!!.enough)
        // Nobody counts twice among hundreds either
        repeat(110) { net.rate(net.person("Many" + named(it)), "Celeste", 90, 9) }; assertEquals(111, fresh().scores[90]); assertEquals(114, fresh().scores.values.sum())
    }

    @Test fun `reviews can be sorted, narrowed and searched, and spoilers stay shut`() = inTown {
        gameOf("Celeste"); waitFor("you follow played it"); reviews(); ui.onNode(hasText("All 4 reviews")).press(ui); waitFor("9 and up")
        fun shown(text: String) = ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        assertTrue(shown("Every screen teaches")); assertFalse(shown("The ending explains"))
        ui.onNodeWithText("Under 6").performClick(); waitFor("bounced off"); assertFalse(shown("Every screen teaches")); ui.onNodeWithText("Finished").performClick(); waitFor("No review fits"); ui.onNodeWithText("Finished").performClick(); ui.onNodeWithText("Any score").performClick()
        ui.onNodeWithText("Following").performClick(); waitFor("bounced off"); assertFalse(shown("more precision")); ui.onNodeWithText("Newest").performClick()
        ui.onNodeWithContentDescription("Search the reviews").performClick(); ui.onNode(hasSetTextAction()).performTextInput("thumbs"); waitFor("more precision"); assertFalse(shown("bounced off"))
        ui.onNode(hasSetTextAction()).performTextReplacement("explains"); waitFor("No review fits"); ui.onNode(hasSetTextAction()).performTextReplacement("ines"); waitFor("Show the review, it has spoilers"); ui.onNodeWithText("Show the review, it has spoilers").performClick(); waitFor("The ending explains")
    }

    @Test fun `shelves are public only when switched on, and keep up`() = joined {
        meanwhile { app.settings.setGoal(3); app.social.present("fox") }; tab("Profile"); waitFor("@robin.bsky.social"); ui.onNode(clicks("See your page as others do")).performClick(); waitFor("Public shelves"); shoot("r-own-off")
        fun front() = net.records[net.me]!!["${net.client.profile}/self"]!!
        assertNull(front()["page"]); ui.onNodeWithText("Public shelves").performClick(); until("shown") { front()["page"] != null && app.social.state.value.known.pages[net.me] != null }; waitFor("Playing goal"); shoot("r-own")
        val text = front().toString(); assertTrue(text, "\"icon\":\"fox\"" in text && "\"cover\"" in text && "Outer Wilds" in text); assertFalse("A score that was not shared is not on the page", "\"score\"" in text)
        val sent = net.sent.count { it.first.endsWith("uploadBlob") }
        runBlocking { app.social.present("planet") }; assertTrue(front()["page"] != null)
        runBlocking { app.library.add(Game(title = "Sable", shelf = Shelf.BACKLOG), "PC", 0) }; ui.runOnUiThread { }; Espresso.pressBack(); tab("Home"); ui.atHome(); ui.onAllNodes(hasScrollToNodeAction()).onFirst().performTouchInput { swipeDown(centerY * .5f, centerY * 1.9f, 400) }
        until("kept up") { "Sable" in front().toString() }; assertTrue("Covers that are there are not sent again", net.sent.count { it.first.endsWith("uploadBlob") } - sent <= 1)
        tab("Profile"); waitFor("@robin.bsky.social"); ui.onNode(clicks("See your page as others do")).performClick(); waitFor("Public shelves"); ui.onNodeWithText("Public shelves").performClick(); until("gone") { front()["page"] == null }; assertEquals("planet", front().said("icon"))
    }

    @Test fun `ratings given in one go become one card, and the goal is told once`() {
        fun post(by: String, title: String, at: Int, words: String = "", rating: Boolean = true) = Post("at://$by/x/$title", "c", by, at * 3_600_000L, Kind.FINISHED, title, tenths = 80, words = words, rating = rating)
        val feed = listOf(post("a", "1", 40), post("b", "9", 39), post("a", "2", 38), post("a", "3", 37, "Words"), post("a", "4", 36), post("a", "5", 20), post("c", "6", 19), post("c", "7", 18))
        assertEquals(listOf(listOf("1", "2", "4"), listOf("9"), listOf("3"), listOf("5"), listOf("6"), listOf("7")), bundled(feed).map { b -> b.posts.map { it.title } })
        assertEquals(listOf(1, 0, 0, 0, 0, 0, 0, 1, 2, 1), spreadOf(listOf(3, 80, 90, 99, 100)))
        assertEquals(74, Tally(mapOf(70 to 3, 80 to 2)).average); assertEquals(Tally(mapOf(80 to 1)), Tally(mapOf(70 to 1)).with(70, 80))
        val year = java.time.LocalDate.now().year; val said = recordOf(Draft(Kind.GOAL, "", year, size = 24, done = 25), "x.share", null, emptyList(), null, 1_000, true)
        assertEquals("25 of 24 games finished", postOf("at://did/x/goal-$year", "c", "did", said, false, 2_000)!!.title)
    }
}
class LightSocialTest : SocialRenders(Look.LIGHT)
class LargeTextSocialTest : SocialRenders(Look.LARGE_TEXT)
class TabletSocialTest : SocialRenders(Look.TABLET)
