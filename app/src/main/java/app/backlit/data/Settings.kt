package app.backlit.data

import app.backlit.mark
import app.backlit.tr
import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.Json

enum class ThemeChoice(val english: String) { DARK(mark("Dark")), LIGHT(mark("Light")), PHONE(mark("Follow phone")); val label get() = tr(english) }

/** What lights the room behind the glass: each game's own colours, or one pair for the whole app. */
enum class LightChoice(val english: String, val hues: Hues?) {
    GAME(mark("Each game"), null),
    TEAL(mark("Teal"), Hues.House),
    VIOLET(mark("Violet"), Hues(0xFF5B3FA8.toInt(), 0xFF1F4E8C.toInt(), 0xFFC4A2FF.toInt())),
    EMBER(mark("Ember"), Hues(0xFFA8401F.toInt(), 0xFF5A1F3A.toInt(), 0xFFFF9A5C.toInt())),
    FOREST(mark("Forest"), Hues(0xFF2F6B45.toInt(), 0xFF5C6320.toInt(), 0xFF9ED38A.toInt())),
    ROSE(mark("Rose"), Hues(0xFF9C2F5E.toInt(), 0xFF43307A.toInt(), 0xFFFF9DBB.toInt())),
    GRAPHITE(mark("Graphite"), Hues.Plain),
    SLATE(mark("Slate"), Hues.Slate),;

    val label get() = tr(english)
}

/** What the light in the room is made of. */
enum class RoomChoice(val english: String) { AURORA(mark("Aurora")), LAMPS(mark("Two lights")), LAVA(mark("Lava lamp")), DUST(mark("Dust")); val label get() = tr(english) }

/** Time being kept on a game. [at] is when it last started, or 0 while it is paused, and [spent] what came before that. [began] is when it started first. All in milliseconds. */
data class Running(val gameId: Long, val at: Long, val spent: Long, val began: Long = 0) {
    val paused get() = at == 0L
    fun millis(now: Long = System.currentTimeMillis()) = spent + if (paused) 0 else (now - at).coerceAtLeast(0)
    /** Whole minutes, rounded, and never more than a day. */
    fun minutes(now: Long = System.currentTimeMillis()) = ((millis(now) + 30_000) / 60_000).coerceAtMost(24 * 60).toInt()
}

/** What can be left out by someone who does not use it. Hiding one deletes nothing. */
enum class Extra(val english: String, val englishAbout: String) {
    CHECKLIST(mark("Checklists"), mark("Quests, bosses and collectibles for a game")),
    PARTS(mark("Parts and mood"), mark("Story, gameplay, art, sound and mood")),
    CHALLENGES(mark("More goals"), mark("Short, long or old games, genres, hours and days")),
    AWARDS(mark("Awards"), mark("Your games of the year")),
    SERIES(mark("Series"), mark("Which games belong together, and what is missing")),
    QUIET(mark("Quiet games"), mark("Asks about a game you have not played for a month")),
    MEMORIES(mark("On this day"), mark("What you played around this day in other years")),
    SECOND(mark("Second thoughts"), mark("Old scores to look at again")),
    NEARBY(mark("Nearby scores"), mark("Your games just above and below a score you give")),;

    val label get() = tr(english)
    val about get() = tr(englishAbout)
}

/** How the library shows its games. */
enum class LibraryView(val english: String) { LARGE(mark("Large covers")), SMALL(mark("Small covers")), LIST(mark("List")); val label get() = tr(english) }

data class Preferences(
    val rawgKey: String = "",
    val theme: ThemeChoice = ThemeChoice.DARK,
    val lastPlatform: String = "",
    val steamKey: String = "",
    val steamId: String = "",
    /** Epoch milliseconds of the last good sync, or 0. */
    val steamSyncedAt: Long = 0,
    /** Phone play time has been counted up to here. Epoch milliseconds, or 0. */
    val phoneReadTo: Long = 0,
    /** Android let Backlit count play time at the last look. */
    val phoneOn: Boolean = false,
    /** Ask how it was once a game on Steam or Xbox is over. */
    val askAfter: Boolean = true,
    /** Entries that came in by themselves and have not been asked about yet. */
    val toAsk: Set<Long> = emptySet(),
    val backupFolder: String = "",
    val backedUpAt: Long = 0,
    val backupFailed: Boolean = false,
    /** Games to finish in a year, or 0 for no goal. */
    val goal: Int = 0,
    val gridKey: String = "",
    val light: LightChoice = LightChoice.SLATE,
    /** In Slate, ratings and progress keep the colour of their game. */
    val spark: Boolean = false,
    /** The name of the profile picture chosen from the app's own, or empty. */
    val face: String = "",
    /** The art the user chose for the top of their profile. Null leaves it to their best game. */
    val banner: BannerArt? = null,
    /** The background shifts a little as the phone tilts and pages scroll. */
    val moves: Boolean = true,
    /** Epoch milliseconds of the last look at release dates, or 0. */
    val datesReadAt: Long = 0,
    val room: RoomChoice = RoomChoice.AURORA,
    val view: LibraryView = LibraryView.SMALL,
    /** What the library is sorted by, as the screen calls it. */
    val order: String = "",
    /** Whether a game in the library was held or pushed aside before. */
    val handled: Boolean = false,
    /** The first screen has been seen, or was never needed. */
    val welcomed: Boolean = false,
    /** The two halves of a free Twitch developer key, which is what IGDB takes. */
    val igdbId: String = "",
    val igdbSecret: String = "",
    val timer: Running? = null,
    /** The user wants to hear about sales on the wishlist. */
    val sales: Boolean = false,
    val pricesReadAt: Long = 0,
    /** A key the user made at OpenXBL, and the number Xbox knows them by. */
    val xboxKey: String = "",
    val xboxPlayer: String = "",
    val xboxSyncedAt: Long = 0,
    val retroName: String = "",
    val retroKey: String = "",
    val retroSyncedAt: Long = 0,
    /** One file, in Google Drive or elsewhere, that is written over every week. */
    val backupFile: String = "",
    val fileBackedUpAt: Long = 0,
    val fileFailed: Boolean = false,
    val hidden: Set<Extra> = emptySet(),
    /** Why the last read failed, or null when it did not. A phone without a connection is no reason. */
    val steamTrouble: SteamProblem? = null,
    val xboxTrouble: LinkProblem? = null,
    val retroTrouble: LinkProblem? = null,
    /** The user has been asked once whether to keep a backup. */
    val backupAsked: Boolean = false,
    /** The same for keeping the library in their account, for someone who signed in before that was there. */
    val keepAsked: Boolean = false,
    /** Says on the first of a month that the recap of the last one is ready. */
    val monthly: Boolean = true,
    /** The month told about last, such as "2026-11". */
    val monthTold: String = "",
    /** A free key for IsThereAnyDeal, which knows the prices of other shops. */
    val dealKey: String = "",
    /** The game a widget shows, by the widget's number. One that is not here follows the current game. */
    val widgets: Map<Int, Long> = emptyMap(),
    /** Backlit installs newer versions of itself. */
    val updates: Boolean = true,
    val updateCheckedAt: Long = 0,
    /** A version Android did not install without a question. */
    val updateAsks: String = "",
    /** A version the user does not want to hear about on Home. */
    val updateLater: String = "",
    /** The version whose news the user has read. */
    val newsSeen: String = "",
) {
    /** The services that will not add time again until the user does something, or that have been silent for days. */
    fun stopped(now: Long = System.currentTimeMillis()): List<Stopped> = listOfNotNull(
        steamTrouble?.takeIf { steamConnected && (it.lasts || silent(steamSyncedAt, now)) }?.let { Stopped("Steam", it.name, steamSyncedAt) },
        xboxTrouble?.takeIf { xboxConnected && (it == LinkProblem.KEY_REFUSED || silent(xboxSyncedAt, now)) }?.let { Stopped("Xbox", it.name, xboxSyncedAt) },
        retroTrouble?.takeIf { retroConnected && (it == LinkProblem.KEY_REFUSED || silent(retroSyncedAt, now)) }?.let { Stopped("RetroAchievements", it.name, retroSyncedAt) },
    )

    private fun silent(at: Long, now: Long) = at > 0 && now - at > SILENT

    fun shows(extra: Extra) = extra !in hidden
    val xboxConnected get() = xboxKey.isNotEmpty()
    val retroConnected get() = retroName.isNotEmpty() && retroKey.isNotEmpty()
    val igdbReady get() = igdbId.isNotEmpty() && igdbSecret.isNotEmpty()
    val steamConnected get() = steamKey.isNotEmpty() && steamId.isNotEmpty()

    /**
     * Who counts the time of the playthrough that is under way: [FROM_STEAM], [FROM_XBOX], or null when the user does.
     * A game linked to Steam and played on a Switch is the user's to log. So is an Xbox game whose hours Xbox does not share.
     */
    fun countedBy(entry: GameEntry): String? {
        val on = entry.current?.playthrough?.platform.orEmpty()
        return when {
            steamConnected && entry.game.steamAppId != null && Device.of(on).let { it == null || it == Device.PC } -> FROM_STEAM
            xboxConnected && entry.game.xboxId != null && entry.game.xboxMinutes > 0 && (on.isBlank() || Platform.of(on) == Platform.XBOX) -> FROM_XBOX
            phoneOn && entry.game.phonePackage != null && Device.of(on).let { it == null || it == Device.MOBILE } -> FROM_PHONE
            else -> null
        }
    }
}

/** A service that stopped answering. [why] is the name of its problem, and [since] the last good read, or 0. */
data class Stopped(val service: String, val why: String, val since: Long)

/** After three days without a good read, even a passing problem is worth a word. */
private const val SILENT = 3 * 86_400_000L

private val Context.store by preferencesDataStore("settings")

class Settings(private val context: Context) {
    private val rawgKey = stringPreferencesKey("rawg_key")
    private val theme = stringPreferencesKey("theme")
    private val lastPlatform = stringPreferencesKey("last_platform")
    private val steamKey = stringPreferencesKey("steam_key")
    private val steamId = stringPreferencesKey("steam_id")
    private val steamSyncedAt = longPreferencesKey("steam_synced_at")
    private val phoneReadTo = longPreferencesKey("phone_read_to")
    private val phoneOn = booleanPreferencesKey("phone_on")
    private val askAfter = booleanPreferencesKey("ask_after")
    private val toAsk = stringSetPreferencesKey("to_ask")
    private val backupFolder = stringPreferencesKey("backup_folder")
    private val backedUpAt = longPreferencesKey("backed_up_at")
    private val backupFailed = booleanPreferencesKey("backup_failed")
    private val gridKey = stringPreferencesKey("grid_key")
    private val light = stringPreferencesKey("light")
    private val spark = booleanPreferencesKey("spark")
    private val face = stringPreferencesKey("face")
    private val banner = stringPreferencesKey("banner")
    private val moves = booleanPreferencesKey("moves")
    private val datesReadAt = longPreferencesKey("dates_read_at")
    private val room = stringPreferencesKey("room")
    private val view = stringPreferencesKey("view")
    private val order = stringPreferencesKey("order")
    private val handled = booleanPreferencesKey("handled")
    private val welcomed = booleanPreferencesKey("welcomed")
    private val igdbId = stringPreferencesKey("igdb_id")
    private val igdbSecret = stringPreferencesKey("igdb_secret")
    private val goal = intPreferencesKey("goal")
    private val timerGame = longPreferencesKey("timer_game")
    private val timerAt = longPreferencesKey("timer_at")
    private val timerSpent = longPreferencesKey("timer_spent")
    private val timerBegan = longPreferencesKey("timer_began")
    private val sales = booleanPreferencesKey("sales")
    private val pricesReadAt = longPreferencesKey("prices_read_at")
    private val xboxKey = stringPreferencesKey("xbox_key")
    private val xboxPlayer = stringPreferencesKey("xbox_player")
    private val xboxSyncedAt = longPreferencesKey("xbox_synced_at")
    private val retroName = stringPreferencesKey("retro_name")
    private val retroKey = stringPreferencesKey("retro_key")
    private val retroSyncedAt = longPreferencesKey("retro_synced_at")
    private val backupFile = stringPreferencesKey("backup_file")
    private val fileBackedUpAt = longPreferencesKey("file_backed_up_at")
    private val fileFailed = booleanPreferencesKey("file_failed")
    private val hidden = stringSetPreferencesKey("hidden")
    private val steamTrouble = stringPreferencesKey("steam_trouble")
    private val xboxTrouble = stringPreferencesKey("xbox_trouble")
    private val retroTrouble = stringPreferencesKey("retro_trouble")
    private val backupAsked = booleanPreferencesKey("backup_asked")
    private val keepAsked = booleanPreferencesKey("keep_asked")
    private val monthly = booleanPreferencesKey("monthly")
    private val tab = stringPreferencesKey("tab")
    private val monthTold = stringPreferencesKey("month_told")
    private val dealKey = stringPreferencesKey("deal_key")
    private val widgets = stringSetPreferencesKey("widgets")
    private val updates = booleanPreferencesKey("updates")
    private val updateCheckedAt = longPreferencesKey("update_checked_at")
    private val updateAsks = stringPreferencesKey("update_asks")
    private val updateLater = stringPreferencesKey("update_later")
    private val newsSeen = stringPreferencesKey("news_seen")

    val values: Flow<Preferences> = context.store.data.map { p ->
        Preferences(
            rawgKey = p[rawgKey].orEmpty(),
            theme = ThemeChoice.entries.find { it.name == p[theme] } ?: ThemeChoice.DARK,
            lastPlatform = p[lastPlatform].orEmpty(),
            steamKey = p[steamKey].orEmpty(),
            steamId = p[steamId].orEmpty(),
            steamSyncedAt = p[steamSyncedAt] ?: 0,
            phoneReadTo = p[phoneReadTo] ?: 0,
            phoneOn = p[phoneOn] ?: false,
            askAfter = p[askAfter] ?: true,
            toAsk = p[toAsk].orEmpty().mapNotNull { it.toLongOrNull() }.toSet(),
            backupFolder = p[backupFolder].orEmpty(),
            backedUpAt = p[backedUpAt] ?: 0,
            backupFailed = p[backupFailed] ?: false,
            goal = p[goal] ?: 0,
            gridKey = p[gridKey].orEmpty(),
            light = LightChoice.entries.find { it.name == p[light] } ?: LightChoice.SLATE,
            spark = p[spark] ?: false,
            face = p[face].orEmpty(),
            banner = BannerArt.of(p[banner]),
            moves = p[moves] ?: true,
            datesReadAt = p[datesReadAt] ?: 0,
            room = RoomChoice.entries.find { it.name == p[room] } ?: RoomChoice.AURORA,
            view = LibraryView.entries.find { it.name == p[view] } ?: LibraryView.SMALL,
            welcomed = p[welcomed] ?: false,
            handled = p[handled] ?: false,
            order = p[order].orEmpty(),
            igdbId = p[igdbId].orEmpty(),
            igdbSecret = p[igdbSecret].orEmpty(),
            timer = p[timerGame]?.let { Running(it, p[timerAt] ?: 0, p[timerSpent] ?: 0, p[timerBegan] ?: 0) },
            sales = p[sales] ?: false,
            pricesReadAt = p[pricesReadAt] ?: 0,
            xboxKey = p[xboxKey].orEmpty(),
            xboxPlayer = p[xboxPlayer].orEmpty(),
            xboxSyncedAt = p[xboxSyncedAt] ?: 0,
            retroName = p[retroName].orEmpty(),
            retroKey = p[retroKey].orEmpty(),
            retroSyncedAt = p[retroSyncedAt] ?: 0,
            backupFile = p[backupFile].orEmpty(),
            fileBackedUpAt = p[fileBackedUpAt] ?: 0,
            fileFailed = p[fileFailed] ?: false,
            hidden = p[hidden].orEmpty().mapNotNullTo(mutableSetOf()) { name -> Extra.entries.find { it.name == name } },
            steamTrouble = SteamProblem.entries.find { it.name == p[steamTrouble] },
            xboxTrouble = LinkProblem.entries.find { it.name == p[xboxTrouble] },
            retroTrouble = LinkProblem.entries.find { it.name == p[retroTrouble] },
            backupAsked = p[backupAsked] ?: false,
            keepAsked = p[keepAsked] ?: false,
            monthly = p[monthly] ?: true,
            monthTold = p[monthTold].orEmpty(),
            dealKey = p[dealKey].orEmpty(),
            widgets = p[widgets].orEmpty().mapNotNull { line -> line.split(":").let { (it[0].toIntOrNull() ?: return@mapNotNull null) to (it.getOrNull(1)?.toLongOrNull() ?: return@mapNotNull null) } }.toMap(),
            updates = p[updates] ?: true,
            updateCheckedAt = p[updateCheckedAt] ?: 0,
            updateAsks = p[updateAsks].orEmpty(),
            updateLater = p[updateLater].orEmpty(),
            newsSeen = p[newsSeen].orEmpty(),
        )
    }

    /** How the app looks, what it shows and the goal of the year: what another phone of the user should know too. Never a key. */
    private val looks: List<androidx.datastore.preferences.core.Preferences.Key<*>> = listOf(goal, theme, light, spark, face, banner, moves, room, view, hidden, monthly)
    val look: Flow<JsonObject> = context.store.data.map { p ->
        JsonObject(looks.mapNotNull { key -> when (val value = p[key]) {
            is String -> JsonPrimitive(value); is Boolean -> JsonPrimitive(value); is Int -> JsonPrimitive(value); is Set<*> -> JsonArray(value.map { "$it" }.sorted().map(::JsonPrimitive)); else -> null
        }?.let { key.name to it } }.toMap())
    }.distinctUntilChanged()

    suspend fun take(look: JsonObject) {
        fun word(key: androidx.datastore.preferences.core.Preferences.Key<*>) = look[key.name] as? JsonPrimitive
        context.store.edit { p ->
            word(goal)?.intOrNull?.let { p[goal] = it.coerceIn(0, 9_999) }
            listOf(theme, light, face, room, view).forEach { key -> word(key)?.contentOrNull?.let { p[key] = it.take(60) } }
            // An empty one is news too: the banner is the best game's again.
            word(banner)?.contentOrNull?.let { p[banner] = it.take(2_000) }
            listOf(spark, moves, monthly).forEach { key -> word(key)?.booleanOrNull?.let { p[key] = it } }
            (look[hidden.name] as? JsonArray)?.let { all -> p[hidden] = all.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.toSet() }
        }
    }

    /** The tab that was open last. Not one of the [values], as nothing on the screen follows it. */
    suspend fun tab(): String = context.store.data.first()[tab].orEmpty()
    suspend fun setTab(value: String) { context.store.edit { it[tab] = value } }

    suspend fun setRawgKey(value: String) = set(rawgKey, value.trim())
    suspend fun setGridKey(value: String) = set(gridKey, value.trim())
    suspend fun setIgdb(id: String, secret: String) {
        context.store.edit { it[igdbId] = id.trim(); it[igdbSecret] = secret.trim() }
    }

    suspend fun setTheme(value: ThemeChoice) = set(theme, value.name)
    suspend fun setLight(value: LightChoice) = set(light, value.name)

    suspend fun setRoom(value: RoomChoice) = set(room, value.name)
    suspend fun setView(value: LibraryView) = set(view, value.name)
    suspend fun setOrder(value: String) = set(order, value)
    suspend fun setHandled() { context.store.edit { it[handled] = true } }

    suspend fun setWelcomed(value: Boolean) {
        context.store.edit { it[welcomed] = value }
    }

    suspend fun setFace(value: String) {
        context.store.edit { it[face] = value }
    }

    suspend fun setBanner(value: BannerArt?) = set(banner, value?.let { Json.encodeToString(it) }.orEmpty())

    suspend fun setSpark(value: Boolean) {
        context.store.edit { it[spark] = value }
    }

    suspend fun setMoves(value: Boolean) {
        context.store.edit { it[moves] = value }
    }

    suspend fun setLastPlatform(value: String) = set(lastPlatform, value.trim())

    suspend fun connectSteam(key: String, id: String) {
        context.store.edit {
            // A new key for the same account carries on where the old one stopped.
            if (it[steamId] != id) it.remove(steamSyncedAt)
            it[steamKey] = key.trim(); it[steamId] = id; it.remove(steamTrouble)
        }
    }

    suspend fun setSteamSyncedAt(value: Long) {
        context.store.edit { it[steamSyncedAt] = value }
    }

    suspend fun disconnectSteam() {
        context.store.edit { it.remove(steamKey); it.remove(steamId); it.remove(steamSyncedAt); it.remove(steamTrouble) }
    }

    suspend fun setPhoneOn(value: Boolean) {
        context.store.edit { it[phoneOn] = value }
    }

    suspend fun setAskAfter(value: Boolean) {
        context.store.edit { it[askAfter] = value }
    }

    suspend fun askLater(sessions: Collection<Long>) {
        if (sessions.isNotEmpty()) context.store.edit { p -> p[toAsk] = p[toAsk].orEmpty() + sessions.map { "$it" } }
    }

    suspend fun asked(sessions: Collection<Long>) {
        if (sessions.isNotEmpty()) context.store.edit { p -> p[toAsk] = p[toAsk].orEmpty() - sessions.map { "$it" }.toSet() }
    }

    suspend fun setPhoneReadTo(value: Long) {
        context.store.edit { it[phoneReadTo] = value }
    }

    /** An empty folder turns automatic backups off. */
    suspend fun setBackupFolder(uri: String) {
        context.store.edit { it[backupFolder] = uri; it.remove(backedUpAt); it.remove(backupFailed) }
    }

    /** [at] is null when the backup could not be written. */
    suspend fun setBackupResult(at: Long?) {
        context.store.edit { if (at != null) it[backedUpAt] = at; it[backupFailed] = at == null }
    }

    suspend fun setDatesReadAt(value: Long) {
        context.store.edit { it[datesReadAt] = value }
    }

    suspend fun setTimer(value: Running?) {
        context.store.edit {
            if (value == null) { it.remove(timerGame); it.remove(timerAt); it.remove(timerSpent); it.remove(timerBegan) }
            else { it[timerGame] = value.gameId; it[timerAt] = value.at; it[timerSpent] = value.spent; it[timerBegan] = value.began }
        }
    }

    suspend fun setSales(value: Boolean) {
        context.store.edit { it[sales] = value }
    }

    suspend fun setPricesReadAt(value: Long) {
        context.store.edit { it[pricesReadAt] = value }
    }

    /** An empty key takes the link away. */
    suspend fun setXbox(key: String, player: String) {
        context.store.edit {
            if (key.isBlank() || it[xboxPlayer] != player) it.remove(xboxSyncedAt)
            it[xboxKey] = key.trim(); it[xboxPlayer] = player; it.remove(xboxTrouble)
        }
    }

    suspend fun setXboxSyncedAt(value: Long) {
        context.store.edit { it[xboxSyncedAt] = value }
    }

    suspend fun setRetro(name: String, key: String) {
        context.store.edit { it[retroName] = name.trim(); it[retroKey] = key.trim(); it.remove(retroSyncedAt); it.remove(retroTrouble) }
    }

    suspend fun setRetroSyncedAt(value: Long) {
        context.store.edit { it[retroSyncedAt] = value }
    }

    /** An empty address stops writing to the file. */
    suspend fun setBackupFile(uri: String) {
        context.store.edit { it[backupFile] = uri; it.remove(fileBackedUpAt); it.remove(fileFailed) }
    }

    suspend fun setFileResult(at: Long?) {
        context.store.edit { if (at != null) it[fileBackedUpAt] = at; it[fileFailed] = at == null }
    }

    suspend fun setShown(extra: Extra, shown: Boolean) {
        context.store.edit { it[hidden] = it[hidden].orEmpty().let { now -> if (shown) now - extra.name else now + extra.name } }
    }

    /** Null after a good read. Being offline says nothing about the service, so it changes nothing. */
    suspend fun setSteamTrouble(problem: SteamProblem?) { if (problem != SteamProblem.OFFLINE) trouble(steamTrouble, problem?.name) }
    suspend fun setXboxTrouble(problem: LinkProblem?) { if (problem != LinkProblem.OFFLINE) trouble(xboxTrouble, problem?.name) }
    suspend fun setRetroTrouble(problem: LinkProblem?) { if (problem != LinkProblem.OFFLINE) trouble(retroTrouble, problem?.name) }

    private suspend fun trouble(key: androidx.datastore.preferences.core.Preferences.Key<String>, name: String?) {
        context.store.edit { if (name == null) it.remove(key) else it[key] = name }
    }

    suspend fun setBackupAsked() {
        context.store.edit { it[backupAsked] = true }
    }

    suspend fun setKeepAsked(value: Boolean = true) {
        context.store.edit { it[keepAsked] = value }
    }

    suspend fun setMonthly(value: Boolean) {
        context.store.edit { it[monthly] = value }
    }

    suspend fun setMonthTold(month: String) = set(monthTold, month)
    suspend fun setDealKey(value: String) = set(dealKey, value.trim())

    suspend fun setUpdates(value: Boolean) { context.store.edit { it[updates] = value } }
    suspend fun setUpdateCheckedAt(value: Long) { context.store.edit { it[updateCheckedAt] = value } }
    suspend fun setUpdateAsks(version: String) = set(updateAsks, version)
    suspend fun setNewsSeen(version: String) = set(newsSeen, version)
    suspend fun setUpdateLater(version: String) = set(updateLater, version)

    /** Null lets the widget follow the current game again. */
    suspend fun setWidget(widget: Int, gameId: Long?) {
        context.store.edit { p -> p[widgets] = p[widgets].orEmpty().filterNot { it.startsWith("$widget:") }.toSet() + listOfNotNull(gameId?.let { "$widget:$it" }) }
    }

    suspend fun setGoal(value: Int) {
        context.store.edit { it[goal] = value }
    }

    private suspend fun set(key: androidx.datastore.preferences.core.Preferences.Key<String>, value: String) {
        context.store.edit { it[key] = value }
    }
}
