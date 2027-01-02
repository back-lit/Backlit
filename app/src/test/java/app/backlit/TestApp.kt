package app.backlit

import app.backlit.social.Client
import app.backlit.social.Hosts
import app.backlit.social.Social
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import app.backlit.data.Ownership
import coil3.toUri
import app.backlit.data.Igdb
import coil3.Uri
import coil3.map.Mapper
import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import app.backlit.data.AppStore
import app.backlit.data.BacklitDatabase
import app.backlit.data.Game
import app.backlit.data.GameEntry
import app.backlit.data.GridDb
import app.backlit.data.InstalledApp
import app.backlit.data.Phone
import app.backlit.data.PlayState
import app.backlit.data.Playthrough
import app.backlit.data.PlaythroughWithSessions
import app.backlit.data.Rawg
import app.backlit.data.Session
import app.backlit.data.Shelf
import app.backlit.data.Steam
import app.backlit.data.SteamStore
import app.backlit.data.UseEvent
import app.backlit.data.Wikidata
import app.backlit.data.Wikipedia
import app.backlit.data.Xbox
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.time.LocalDate

class FakePhone(context: Context) : Phone(context) {
    var on = false
    var installed = emptyList<InstalledApp>()
    var happened = emptyList<UseEvent>()
    override fun allowed() = on
    var linked = true
    override fun links() = linked
    override fun apps() = installed
    var icons = emptyMap<String, Bitmap>()
    override fun icon(packageName: String) = icons[packageName]
    override fun events(from: Long, to: Long) = happened.filter { it.at in from until to }
}

class TestApp : BacklitApp() {
    var rawgUrl = "http://localhost:1"
    override val rawg by lazy { Rawg(rawgUrl) }
    var steamUrl = "http://localhost:1"
    var wikiUrl = "http://localhost:1"
    override val wikipedia by lazy { Wikipedia(wikiUrl) }
    var dataUrl = "http://localhost:1"
    override val wikidata by lazy { Wikidata(dataUrl) }
    override val steam by lazy { Steam(steamUrl, 20) }
    var storesUrl = "http://localhost:1"
    override val steamStore by lazy { SteamStore(storesUrl) }
    override val appStore by lazy { AppStore(storesUrl) }
    override val gridDb by lazy { GridDb(storesUrl) }
    var igdbUrl = "http://localhost:1"
    override val igdb by lazy { Igdb(igdbUrl, "$igdbUrl/token") }
    var linksUrl = "http://localhost:1"
    override val xbox by lazy { Xbox(linksUrl) }
    override val phone = FakePhone(this)
    /** Off, as in every build that is not a release. UpdatesTest puts one here that asks a stand-in for GitHub. */
    var updates: () -> Updater = { Updater(this, on = false) }
    override var updated = false
    override val updater by lazy { updates() }
    var netUrl = "http://localhost:1"
    /** The connection of the phone is another matter in most tests. */
    var connected = true
    override val online get() = connected
    var looks: (() -> Boolean)? = { true }
    override fun mayLook() = looks?.invoke() ?: super.mayLook()
    override fun warm() = Unit
    override val social by lazy { Social(this, Hosts(netUrl, netUrl, listOf(netUrl), netUrl, netUrl, local = true), Client(""), CoroutineScope(SupervisorJob() + Dispatchers.Default)) }
    override val database by lazy {
        Room.inMemoryDatabaseBuilder(this, BacklitDatabase::class.java)
            .allowMainThreadQueries().setQueryExecutor(Runnable::run).setTransactionExecutor(Runnable::run).build()
    }

    /** Covers from the internet are read from a folder when one is given, so the screens show what a phone shows. */
    override fun newImageLoader(context: Context) = pictures(context) {
        add(Mapper<String, Uri> { address, _ ->
            Regex("steam/apps/(\\d+)/(?:\\w+/)?library").find(address)?.let { File(System.getenv("BACKLIT_COVERS") ?: return@Mapper null, "${it.groupValues[1]}.jpg").let { box -> File(box.path.replace(".jpg", "-hero.jpg")).takeIf { wide -> "library_hero" in address && wide.exists() } ?: box } }?.takeIf { it.exists() }?.let { "file://$it".toUri() }
        })
    }
        .fetcherCoroutineContext(Dispatchers.Unconfined).decoderCoroutineContext(Dispatchers.Unconfined)
        .interceptorCoroutineContext(Dispatchers.Unconfined).build()

    fun cover(name: String): String {
        val file = File(filesDir, "covers/$name.png").apply { parentFile?.mkdirs() }
        javaClass.classLoader!!.getResourceAsStream("covers/$name.png")!!.use { file.writeBytes(it.readBytes()) }
        return file.name
    }

    /** The library in the mockups. */
    fun sampleLibrary(): List<GameEntry> {
        val today = LocalDate.now().toEpochDay()
        var ids = 0L
        fun game(
            title: String, art: String, year: Int, genres: String, shelf: Shelf, score: Int?, touched: Long,
            vararg plays: Triple<Playthrough, Int, String>, review: String = "",
        ): GameEntry {
            val id = ++ids
            return GameEntry(
                Game(id, title, year, genres, "PC|Nintendo Switch", id * 100, "slug", null, cover(art), shelf, score?.times(5), review, touched),
                plays.map { (p, minutes, note) ->
                    val pid = ++ids
                    PlaythroughWithSessions(
                        p.copy(id = pid, gameId = id),
                        listOf(Session(++ids, pid, (p.endedOn ?: today) - 1, minutes, note)),
                    )
                },
            )
        }
        fun p(platform: String, state: PlayState, from: Long, to: Long? = null, before: Int = 0) =
            Playthrough(0, 0, platform, state, today - from, to?.let { today - it }, before)
        return listOf(
            game("Outer Wilds", "outer-wilds", 2019, "Adventure", Shelf.PLAYING, null, 9, Triple(p("PC", PlayState.IN_PROGRESS, 12, before = 1000), 120, "Finally got into the black hole")),
            game("Balatro", "balatro", 2024, "Card, Indie", Shelf.PLAYING, 18, 8, Triple(p("Android", PlayState.IN_PROGRESS, 40, before = 2490), 30, "")),
            game("Hades", "hades", 2020, "Action, Indie", Shelf.PLAYING, 19, 7, Triple(p("Steam Deck", PlayState.IN_PROGRESS, 30), 95, "")),
            game("Celeste", "celeste", 2018, "Platformer, Indie", Shelf.FINISHED, 17, 6,
                Triple(p("Nintendo Switch", PlayState.FINISHED, 700, 690, 700), 105, ""), Triple(p("Steam Deck", PlayState.FINISHED, 60, 45, 490), 60, "Core, done"),
                review = "Chapter 7 took me two evenings and I grinned the whole way up. Better on the Deck."),
            game("Hollow Knight", "hollow-knight", 2017, "Action, Indie", Shelf.DROPPED, 13, 5, Triple(p("PC", PlayState.DROPPED, 200, 180), 340, "")),
            game("Tunic", "tunic", 2022, "Adventure", Shelf.BACKLOG, null, 4),
        ).map {
            // One finished game with everything known about it.
            if (it.game.title != "Celeste") it else it.copy(game = it.game.copy(
                progress = 100, ownership = Ownership.DIGITAL, ownedOn = "Steam Deck", developer = "Maddy Makes Games", publisher = "Maddy Makes Games", players = "Single player",
                metacritic = 88, liked = 97, igdbScore = 89, igdbId = 26226, toStory = 500, toExtras = 850, toAll = 2300,
            ))
        }
    }
}
