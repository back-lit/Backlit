package app.backlit.data

import java.time.LocalDate
import app.backlit.mark
import app.backlit.tr
import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Ignore
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import kotlinx.serialization.Serializable

enum class Shelf(val english: String) {
    PLAYING(mark("Playing")), FINISHED(mark("Finished")), BACKLOG(mark("Backlog")), WISHLIST(mark("Wishlist")), DROPPED(mark("Dropped"));

    val label get() = tr(english)
}

enum class PlayState(val english: String) {
    IN_PROGRESS(mark("In progress")), FINISHED(mark("Finished")), DROPPED(mark("Dropped"));

    val label get() = tr(english)
}

@Serializable
@Entity(tableName = "games")
data class Game(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val year: Int? = null,
    val genres: String = "",
    /** Platform names from RAWG, joined with "|". Suggestions only. */
    val platforms: String = "",
    val rawgId: Long? = null,
    val rawgSlug: String? = null,
    val coverUrl: String? = null,
    /** File name inside files/covers for a cover picked from the phone. Wins over [coverUrl]. */
    val coverFile: String? = null,
    val shelf: Shelf = Shelf.BACKLOG,
    /** Score in tenths: 85 is 8.5 out of 10. Null means unrated. */
    val tenths: Int? = null,
    val review: String = "",
    /** Last time something was logged or started. Decides which game leads the Playing screen. */
    val touchedAt: Long = 0,
    val steamAppId: Long? = null,
    /** Steam's total for this game when it was last read. Only growth past this becomes a session. */
    val steamMinutes: Int = 0,
    /** The app on this phone whose play time feeds this game. */
    val phonePackage: String? = null,
    /** Average play time reported by RAWG's players, in hours. */
    val typicalHours: Int? = null,
    /** True once RAWG has been asked to fill in what an import lacked. */
    @ColumnInfo(defaultValue = "0") val detailsTried: Boolean = false,
    /** True once the user chose to keep a played game in the backlog. */
    @ColumnInfo(defaultValue = "0") val sorted: Boolean = false,
    /** The user's own lists, joined with "|". */
    @ColumnInfo(defaultValue = "") val lists: String = "",
    /** What the stores say it is like, such as Co-op, joined with "|". Only names from [Traits]. */
    @ColumnInfo(defaultValue = "") val traits: String = "",
    /** A store's description. Never written by the user. */
    @ColumnInfo(defaultValue = "") val about: String = "",
    /** Picture addresses, one per line. */
    @ColumnInfo(defaultValue = "") val screenshots: String = "",
    val aboutSource: Source? = null,
    val aboutLink: String? = null,
    /** When the stores were last asked. 0 is never, and [NEVER_AGAIN] means the user removed what they said. */
    @ColumnInfo(defaultValue = "0") val aboutAskedAt: Long = 0,
    /** True once the cover is settled: chosen by the user, or looked up on SteamGridDB. */
    @ColumnInfo(defaultValue = "0") val coverSettled: Boolean = false,
    /** A square app icon inside files/covers. Shown on a made cover while there is no real one. */
    val iconFile: String? = null,
    /** A wide picture without a logo, for large areas. */
    val wideUrl: String? = null,
    /** The full release date as an epoch day, when it is known. */
    val releasedOn: Long? = null,
    /** The user set the date, so no lookup changes it. */
    @ColumnInfo(defaultValue = "0") val releaseSet: Boolean = false,
    /** A notification is wanted on the release day. */
    @ColumnInfo(defaultValue = "0") val remind: Boolean = false,
    /** What other players give it on average, in tenths like [tenths]. */
    val others: Int? = null,
    /** How far in the user is, in percent. Null until they say. */
    val progress: Int? = null,
    /** How the user has it. */
    val ownership: Ownership? = null,
    /** The platform of the user's copy, for a game that has no playthrough to say so. */
    @ColumnInfo(defaultValue = "") val ownedOn: String = "",
    @ColumnInfo(defaultValue = "") val developer: String = "",
    @ColumnInfo(defaultValue = "") val publisher: String = "",
    /** Alone or together, such as "Single player, Co-op". */
    @ColumnInfo(defaultValue = "") val players: String = "",
    /** Critics' average out of 100. */
    val metacritic: Int? = null,
    /** The share of Steam reviews that recommend it, in percent. */
    val liked: Int? = null,
    /** IGDB's average of players and critics out of 100. */
    val igdbScore: Int? = null,
    val igdbId: Long? = null,
    /** Minutes to the credits, with some extras, and for all of it. From IGDB. */
    val toStory: Int? = null,
    val toExtras: Int? = null,
    val toAll: Int? = null,
    @ColumnInfo(defaultValue = "0") val igdbAskedAt: Long = 0,
    /** The user typed [typicalHours], so it wins over everything looked up. */
    @ColumnInfo(defaultValue = "0") val lengthSet: Boolean = false,
    /** Where it stands among the games with the same score, best first. Null until the user has compared it. */
    val place: Int? = null,
    /** How it is being played. Means something only on the Playing shelf, so read [status]. */
    val mode: Mode? = null,
    /** Its turn in the queue, counted from 0. Null when it is not queued. Read [queued]. */
    val upNext: Int? = null,
    val dropReason: DropReason? = null,
    /** What the user paid, in hundredths of their own currency. */
    val paid: Int? = null,
    /** The Steam store number its price is read from, when it is not linked to Steam otherwise. */
    val priceId: Long? = null,
    /** Steam's price in hundredths of [currency], now and before a discount. */
    val price: Int? = null,
    val fullPrice: Int? = null,
    @ColumnInfo(defaultValue = "") val currency: String = "",
    @ColumnInfo(defaultValue = "0") val priceAskedAt: Long = 0,
    /** The sale price the user was last told about, so one sale is one notification. */
    val toldPrice: Int? = null,
    /** The subscription it is played through, and the day it leaves, typed in by the user. */
    val service: Service? = null,
    val leavesOn: Long? = null,
    /** The leaving date the user has been reminded of. */
    val toldLeaving: Long? = null,
    val condition: Condition? = null,
    @ColumnInfo(defaultValue = "") val edition: String = "",
    @ColumnInfo(defaultValue = "") val lentTo: String = "",
    @ColumnInfo(defaultValue = "") val barcode: String = "",
    /** The main game, for an expansion or another edition of it. */
    val parentId: Long? = null,
    /** Optional scores for parts of it, in tenths. They never change [tenths]. */
    val storyTenths: Int? = null,
    val playTenths: Int? = null,
    val artTenths: Int? = null,
    val soundTenths: Int? = null,
    /** How it feels, in names from [MOODS], joined with "|". */
    @ColumnInfo(defaultValue = "") val moods: String = "",
    val pace: Pace? = null,
    val xboxId: String? = null,
    /** Xbox's total when it was last read, like [steamMinutes]. */
    @ColumnInfo(defaultValue = "0") val xboxMinutes: Int = 0,
    /** How many RAWG players are behind [others]. Null until it has been read. */
    val othersVotes: Int? = null,
    @ColumnInfo(defaultValue = "0") val othersAskedAt: Long = 0,
    /** What IGDB's players give it out of 100, without the critics, and how many of them did. */
    val igdbPlayers: Int? = null,
    val igdbVotes: Int? = null,
    /** The day the score was given. Null for a score from before the app kept it. */
    val ratedOn: Long? = null,
    /** The user is still playing it, and is not asked about it before this day. */
    val quietUntil: Long? = null,
    /** The series it belongs to. Empty when it belongs to none, or nobody knows. */
    @ColumnInfo(defaultValue = "") val series: String = "",
    /** The user named the series, or said there is none, so no lookup changes it. */
    @ColumnInfo(defaultValue = "0") val seriesSet: Boolean = false,
    @ColumnInfo(defaultValue = "0") val seriesAskedAt: Long = 0,
    /** The user picked which game this is, so lookups go by its numbers and never by its title. */
    @ColumnInfo(defaultValue = "0") val matched: Boolean = false,
    /** The user stopped Steam from adding hours, so its title does not link it again. */
    @ColumnInfo(defaultValue = "0") val steamOff: Boolean = false,
    /** Pages the user keeps with it, one per line: the address, a space, and its name. Read [linkList]. */
    @ColumnInfo(defaultValue = "") val links: String = "",
    /** Games the user said are not the same as this one, by id, joined with "|". */
    @ColumnInfo(defaultValue = "") val apart: String = "",
    /** How much more time was here than Steam or Xbox knew of when it was linked. Null until the next read finds out. */
    val steamAhead: Int? = null,
    val xboxAhead: Int? = null,
    /** The part of [steamMinutes] that was played while Steam was offline. Null until Steam has said. */
    val steamOffline: Int? = null,
    /** Offline minutes that are in the log already. Steam may add them to its own total later, and then they are not new. */
    @ColumnInfo(defaultValue = "0") val steamOwed: Int = 0,
    /** A total lower than the last one, seen once. It counts when the next read says the same. */
    val steamLow: Int? = null,
    val xboxLow: Int? = null,
    /** When it was last played on Xbox, as of the last time its hours were read. */
    @ColumnInfo(defaultValue = "0") val xboxPlayed: Long = 0,
    /** The user keeps it to themselves: nothing about it goes online, and it is not on anything that is shared. */
    @ColumnInfo(defaultValue = "0") val secret: Boolean = false,
    /** More copies next to the one in [ownedOn], one per line: the platform, a bar and how it is owned. Read [copies]. */
    @ColumnInfo(defaultValue = "") val moreCopies: String = "",
    /** The release day it had before it moved. */
    val releaseWas: Long? = null,
    /** How many achievements are unlocked, out of how many, and when that was last read. */
    val featsDone: Int? = null,
    val featsAll: Int? = null,
    @ColumnInfo(defaultValue = "0") val featsAskedAt: Long = 0,
) {
    /** What other players think, from the source that asks them best. Null when too few of them have said. */
    val crowd: Crowd? get() = crowdOf("IGDB", igdbPlayers, igdbVotes) ?: crowdOf("RAWG", others, othersVotes)

    private fun crowdOf(from: String, tenths: Int?, votes: Int?) = if (tenths != null && votes != null && votes >= ENOUGH_VOTES) Crowd(tenths, votes, from) else null

    /** Whether it is replayed, endless or paused, while it is being played. */
    val status: Mode? get() = mode.takeIf { shelf == Shelf.PLAYING }
    val queued: Int? get() = upNext.takeIf { shelf == Shelf.BACKLOG || shelf == Shelf.WISHLIST }
    val moodNames: List<String> get() = moods.split("|").filter { it.isNotBlank() }
    val parts: List<Pair<String, Int?>> get() = listOf(tr("Story") to storyTenths, tr("Gameplay") to playTenths, tr("Art") to artTenths, tr("Sound") to soundTenths)
    /** Who made it, or who brought it out while that is unknown. */
    val studio: String get() = developer.ifEmpty { publisher }
    val onSale: Boolean get() = price != null && fullPrice != null && price < fullPrice
    val screenshotUrls: List<String> get() = screenshots.lines().filter { it.isNotBlank() }
    val genreNames: List<String> get() = genres.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    val traitNames: List<String> get() = traits.split("|").filter { it.isNotBlank() }
    /** How long it usually takes: the user's own word, then IGDB's, then the average RAWG's players report. */
    /** IGDB's times in minutes, for the story, with extras and for everything, without those that cannot be. */
    val times: List<Int?> get() = believable(listOf(toStory, toExtras, toAll))
    val lengthHours: Int? get() = if (lengthSet) typicalHours else times.let { (story, extras, all) -> extras ?: story ?: all }?.let { ((it + 30) / 60).coerceAtLeast(1) } ?: typicalHours
    /** Its number in the Steam store, also for a game that is only described by Steam. */
    /** Every read of Steam's hours leaves how far ahead the log was. Without that there never was one. */
    val uncounted: Boolean get() = steamAhead == null && steamMinutes == 0 && steamOffline == null

    val storeId: Long? get() = if (matched) priceId else steamAppId ?: aboutLink?.takeIf { aboutSource == Source.STEAM }?.substringAfterLast("/")?.toLongOrNull()
    val lengthName: String? get() = when (lengthHours) {
        null -> null
        in 0..9 -> mark("Under 10 hours")
        in 10..40 -> "10 to 40 hours"
        else -> mark("Over 40 hours")
    }
    /** A new score puts the game among others, so its old place means nothing there. */
    fun scored(to: Int?) = if (to == tenths) this else copy(tenths = to, place = null)
    val listNames: List<String> get() = lists.split("|").filter { it.isNotBlank() }
    val linkList: List<Link> get() = links.lines().filter { it.isNotBlank() }.map { Link(it.substringBefore(' '), it.substringAfter(' ', "").ifBlank { siteOf(it.substringBefore(' ')) }) }
    val apartIds: Set<Long> get() = apart.split("|").mapNotNullTo(mutableSetOf()) { it.toLongOrNull() }
}

/** A page the user keeps with a game, such as a wiki or a map. */
data class Link(val url: String, val name: String)

/** The site an address is on, as a name for it: "eldenring.wiki.fextralife.com" stays whole, "www." goes. */
fun siteOf(url: String): String = url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#').removePrefix("www.")

/** What the user typed as a web address, or null when it is none. Only pages a browser opens. */
fun addressOf(typed: String): String? {
    val text = typed.trim()
    val url = when {
        text.isEmpty() || text.any { it.isWhitespace() } -> return null
        text.startsWith("https://", true) || text.startsWith("http://", true) -> text
        "://" in text || text.startsWith("javascript:", true) || text.startsWith("mailto:", true) -> return null
        else -> "https://$text"
    }
    return url.takeIf { siteOf(it).let { site -> '.' in site.trim('.') && '@' !in site } }
}

/** With fewer votes than this, one or two people move the average. */
const val ENOUGH_VOTES = 20

/** Other players' average in tenths, and how many of them [from] asked. */
data class Crowd(val tenths: Int, val votes: Int, val from: String)

enum class Ownership(val english: String) { DIGITAL(mark("Digital")), DISC(mark("Disc or cartridge")), SUBSCRIPTION(mark("Subscription")), BORROWED(mark("Borrowed")); val label get() = tr(english) }

enum class Mode(val english: String) { REPLAYING(mark("Replaying")), ENDLESS(mark("Endless")), PAUSED(mark("Paused")); val label get() = tr(english) }

/** Why a game was put down for good. One tap each. */
enum class DropReason(val english: String) {
    BORING(mark("Got boring")), HARD(mark("Too hard")), LONG(mark("Too long")), STORY(mark("The story")), CONTROLS(mark("The controls")), BUGS(mark("Bugs")), SPENDING(mark("Pushes spending")), TIME(mark("No time for it")),;

    val label get() = tr(english)
}

enum class Service(val english: String) { GAME_PASS("Game Pass"), PS_PLUS("PS Plus"), SWITCH_ONLINE("Switch Online"), EA_PLAY("EA Play"), UBISOFT("Ubisoft+"), OTHER(mark("Another")); val label get() = tr(english) }

enum class Condition(val english: String) { SEALED(mark("Sealed")), LIKE_NEW(mark("Like new")), GOOD(mark("Good")), WORN(mark("Worn")), LOOSE(mark("No case")); val label get() = tr(english) }

enum class Pace(val english: String) { SLOW(mark("Slow")), STEADY(mark("Steady")), FAST(mark("Fast")); val label get() = tr(english) }

val MOODS = listOf(mark("Calm"), mark("Cozy"), mark("Funny"), mark("Hopeful"), mark("Sad"), mark("Dark"), mark("Tense"), mark("Scary"), mark("Epic"), mark("Thoughtful"), mark("Challenging"), mark("Social"))

/** The systems a copy can be on. A more exact name the user typed, such as PlayStation 5, belongs to one of them. */
enum class Platform(val english: String, private val names: Regex, val usual: String) {
    PC("PC", Regex("^(pc|steam|windows|mac.*|linux)$", RegexOption.IGNORE_CASE), "PC"),
    DECK("Steam Deck", Regex("steam deck", RegexOption.IGNORE_CASE), "Steam Deck"),
    PLAYSTATION("PlayStation", Regex("playstation|^ps ?[1-5]$|ps vita", RegexOption.IGNORE_CASE), "PlayStation"),
    XBOX("Xbox", Regex("xbox", RegexOption.IGNORE_CASE), "Xbox"),
    SWITCH(mark("Switch"), Regex("switch", RegexOption.IGNORE_CASE), "Nintendo Switch"),
    PHONE(mark("Phone"), Regex("\\b(android|ios|iphone|ipad|mobile|phone|tablet)\\b", RegexOption.IGNORE_CASE), "Android");

    val label get() = tr(english)

    /** The newest of the game's own platforms of this kind, or the plain name. */
    fun nameFor(game: Game): String = game.platforms.split("|").filter { of(it) == this }.maxOrNull() ?: usual

    companion object { fun of(platform: String): Platform? = entries.find { it.names.containsMatchIn(platform.trim()) } }
}

const val FROM_STEAM = "From Steam"
const val FROM_PHONE = "From this phone"
const val FROM_XBOX = "From Xbox"
/** Before 2.3 these stood in the place of a note. */
val AUTOMATIC = setOf(FROM_STEAM, FROM_PHONE, FROM_XBOX)

const val NEVER_AGAIN = Long.MAX_VALUE

/** The broad kind of device, worked out from a platform name typed or picked by the user. */
enum class Device(val english: String) {
    PC("PC"), CONSOLE(mark("Console")), MOBILE(mark("Mobile"));

    val label get() = tr(english)

    companion object {
        private val mobile = Regex("\\b(ios|iphone|ipad|android|mobile|phone|tablet)\\b", RegexOption.IGNORE_CASE)
        private val pc = Regex("\\b(pc|steam|steam deck|windows|mac|macos|linux)\\b", RegexOption.IGNORE_CASE)

        fun of(platform: String): Device? = when {
            platform.isBlank() -> null
            mobile.containsMatchIn(platform) -> MOBILE
            pc.containsMatchIn(platform) -> PC
            else -> CONSOLE
        }
    }
}

@Serializable
@Entity(
    tableName = "playthroughs",
    foreignKeys = [ForeignKey(Game::class, ["id"], ["gameId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("gameId")],
)
data class Playthrough(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val gameId: Long,
    val platform: String = "",
    val state: PlayState = PlayState.IN_PROGRESS,
    /** Dates are epoch days, so they never shift with the time zone. */
    val startedOn: Long? = null,
    val endedOn: Long? = null,
    /** Time played before the app knew about this playthrough. */
    val startingMinutes: Int = 0,
    /** How much of [endedOn] is known, when it is not the day. The date is then the first day of that month or year. */
    val rough: Rough? = null,
)

/** What someone still knows about when they finished a game years ago. */
enum class Rough { MONTH, YEAR }

/** One copy of a game: what it is for, and how it is owned. */
data class GameCopy(val platform: String, val ownership: Ownership?) { val line get() = "$platform|${ownership?.name.orEmpty()}" }

/** Without the games the user keeps to themselves. Whatever others get to see is made of these. */
val List<GameEntry>.told: List<GameEntry> get() = if (none { it.game.secret }) this else filter { !it.game.secret }

/** Every copy the user has, the one the game page names first. */
val Game.copies: List<GameCopy> get() = listOf(GameCopy(ownedOn, ownership)).filter { it.platform.isNotBlank() || it.ownership != null } +
    moreCopies.lines().filter { it.isNotBlank() }.map(::copyIn)

/** A copy from its [GameCopy.line]. */
fun copyIn(line: String) = GameCopy(line.substringBeforeLast("|"), Ownership.entries.find { it.name == line.substringAfterLast("|") })

/** Every day this may have ended on. One, unless only the month or the year is known. */
val Playthrough.span: LongRange? get() = endedOn?.let { on ->
    val day = LocalDate.ofEpochDay(on)
    on..when (rough) { null -> on; Rough.MONTH -> day.withDayOfMonth(day.lengthOfMonth()).toEpochDay(); Rough.YEAR -> day.withDayOfYear(day.lengthOfYear()).toEpochDay() }
}

/** The day it ended, when that is known to the day. */
val Playthrough.endDay: Long? get() = endedOn.takeIf { rough == null }

internal operator fun LongRange.contains(other: LongRange) = other.first >= first && other.last <= last

@Serializable
@Entity(
    tableName = "sessions",
    foreignKeys = [ForeignKey(Playthrough::class, ["id"], ["playthroughId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("playthroughId")],
)
data class Session(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playthroughId: Long,
    val playedOn: Long,
    val minutes: Int,
    val note: String = "",
    /** File names of the user's own pictures, one on each line. */
    @ColumnInfo(defaultValue = "") val photos: String = "",
    /** Who counted the time, when it was not the user. The note stays the user's own. */
    @ColumnInfo(defaultValue = "") val source: String = "",
    /** The earliest day it can have been, when Steam or Xbox left that open. Null once the day is certain or the user has settled it. */
    val since: Long? = null,
    val feel: Feel? = null,
    /** Which phone or tablet counted it, for time from this phone. Two of them can count the same game on one day. */
    @ColumnInfo(defaultValue = "") val device: String = "",
) {
    /** Says nothing but how long it was. */
    val bare: Boolean get() = note.isBlank() && photos.isBlank() && feel == null
    val photoFiles: List<String> get() = photos.lines().filter { it.isNotBlank() }
}

/** The entry that a note about a day belongs to: what [source] counted, or whatever was logged last. */
fun noted(day: List<Session>, source: String): Session? = day.filter { it.source == source }.maxByOrNull { it.id } ?: day.maxByOrNull { it.id }

/** How an evening was. */
enum class Feel(val english: String, val englishWord: String) { GREAT(mark("Great"), mark("great")), FINE(mark("Fine"), mark("fine")), SLOG(mark("A slog"), mark("a slog")); val label get() = tr(english); /** As in "3 great". */ val word get() = tr(englishWord) }

/** Something that was done to the library, by the user or by a sync, and can be taken back. */
@Entity(tableName = "changes")
data class Change(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    /** The game, or how many of them. */
    val title: String,
    val text: String,
    val gameId: Long? = null,
    /** Changes with the same key in a row are one change, such as a score that is being adjusted. */
    val key: String = "",
)

/** One saved thing before and after a change. Without [before] it was added, and without [after] it was deleted. */
@Entity(
    tableName = "change_rows",
    foreignKeys = [ForeignKey(Change::class, ["id"], ["changeId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("changeId")],
)
data class ChangeRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val changeId: Long = 0, val kind: String, val item: String, val before: String?, val after: String?)

/** A score the user gave before and has moved on from. */
@Serializable
@Entity(
    tableName = "opinions",
    foreignKeys = [ForeignKey(Game::class, ["id"], ["gameId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("gameId")],
)
data class Opinion(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val gameId: Long,
    val tenths: Int,
    /** The day it was given, when that is known. */
    val ratedOn: Long? = null,
    val changedOn: Long,
)

enum class StepKind(val english: String, val englishMany: String) { QUEST(mark("Quest"), mark("Quests")), BOSS(mark("Boss"), mark("Bosses")), COLLECTIBLE(mark("Collectible"), mark("Collectibles")); val label get() = tr(english); val many get() = tr(englishMany) }

/** One line of a game's checklist. A boss also keeps its tries, and a collectible can be counted. */
@Serializable
@Entity(
    tableName = "steps",
    foreignKeys = [ForeignKey(Game::class, ["id"], ["gameId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("gameId")],
)
data class Step(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val gameId: Long,
    val kind: StepKind,
    val text: String,
    val done: Boolean = false,
    val doneOn: Long? = null,
    /** Tries at a boss, with the winning one last. For a collectible, how many are found. */
    val count: Int = 0,
    /** How many there are to find. 0 when nobody counts. */
    val total: Int = 0,
    val deaths: Int = 0,
    val note: String = "",
)

/** An achievement that is unlocked, as Steam or Xbox described it. It can be read again, so it is not kept in the account. */
@Serializable
@Entity(
    tableName = "feats", primaryKeys = ["gameId", "item"],
    foreignKeys = [ForeignKey(Game::class, ["id"], ["gameId"], onDelete = ForeignKey.CASCADE)],
)
data class Feat(val gameId: Long, val item: String, val name: String, val about: String = "", val icon: String? = null, /** The percentage of players who have it. */ val share: Double? = null, val doneOn: Long? = null)

enum class AwardKind(val english: String) { GAME(mark("Game of the year")), STORY(mark("Best story")), ART(mark("Best art")), SOUNDTRACK(mark("Best soundtrack")); val label get() = tr(english) }

/** The user's own award. Each kind goes to one game a year. */
@Serializable
@Entity(
    tableName = "awards", primaryKeys = ["year", "kind"],
    foreignKeys = [ForeignKey(Game::class, ["id"], ["gameId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("gameId")],
)
data class Award(val year: Int, val kind: AwardKind, val gameId: Long)

/** What a challenge counts. [ask] is the question for its second number, when it has one. */
enum class ChallengeKind(val english: String, val englishAsk: String? = null) {
    SHORT(mark("Finish short games"), mark("Hours at most")), LONG(mark("Finish long games"), mark("Hours at least")), OLD(mark("Finish older games"), mark("Released before")),
    GENRES(mark("Finish different genres")), PLATFORMS(mark("Finish on different platforms")), HOURS(mark("Play for hours")), DAYS(mark("Play on days")),;

    val label get() = tr(english)
    val ask get() = englishAsk?.let { tr(it) }
}

/** A goal the user sets for one year. */
@Serializable
@Entity(tableName = "challenges")
data class Challenge(@PrimaryKey(autoGenerate = true) val id: Long = 0, val kind: ChallengeKind, val target: Int, val bound: Int = 0, val year: Int)

data class PlaythroughWithSessions(
    @Embedded val playthrough: Playthrough,
    @Relation(parentColumn = "id", entityColumn = "playthroughId") val sessions: List<Session>,
) {
    val minutes: Int get() = playthrough.startingMinutes + sessions.sumOf { it.minutes }
}

data class GameEntry(
    @Embedded val game: Game,
    @Relation(entity = Playthrough::class, parentColumn = "id", entityColumn = "gameId")
    val playthroughs: List<PlaythroughWithSessions>,
    @Relation(parentColumn = "id", entityColumn = "gameId") val steps: List<Step> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "gameId") val awards: List<Award> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "gameId") val opinions: List<Opinion> = emptyList(),
) {
    /** Without what the user chose not to see. Only for showing: saving this copy would lose what is hidden. */
    fun without(hidden: Set<Extra>): GameEntry = if (hidden.isEmpty()) this else bare?.takeIf { it.first == hidden }?.second ?: copy(
        game = game.let { if (Extra.SERIES in hidden) it.copy(series = "") else it }.let { game -> if (Extra.PARTS in hidden) game.copy(storyTenths = null, playTenths = null, artTenths = null, soundTenths = null, moods = "", pace = null) else game },
        steps = if (Extra.CHECKLIST in hidden) emptyList() else steps,
        awards = if (Extra.AWARDS in hidden) emptyList() else awards,
    ).also { bare = hidden to it }

    /** The last copy made by [without], so a game that did not change stays the same object there too. */
    @Ignore @Volatile private var bare: Pair<Set<Extra>, GameEntry>? = null

    val current: PlaythroughWithSessions?
        get() = playthroughs.filter { it.playthrough.state == PlayState.IN_PROGRESS }.maxByOrNull { it.playthrough.id }

    // Added up once. Sorting a library asks for these thousands of times.
    @delegate:Ignore val minutes: Int by lazy(LazyThreadSafetyMode.PUBLICATION) { playthroughs.sumOf { it.minutes } }

    /** What it is played on: the playthrough in progress or the last one, then the copy at hand. */
    val platform: String get() = ((current ?: playthroughs.maxByOrNull { it.playthrough.id })?.playthrough?.platform).orEmpty().ifBlank { game.ownedOn }

    val lastSession: Session?
        get() = playthroughs.flatMap { it.sessions }.maxWithOrNull(compareBy({ it.playedOn }, { it.id }))

    @delegate:Ignore val lastPlayedOn: Long? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        playthroughs.flatMap { p -> p.sessions.map { it.playedOn } + listOfNotNull(p.playthrough.startedOn, p.playthrough.endedOn) }.maxOrNull()
    }

    /** Where it has been played, or where it could be when it has not been started. */
    val devices: Set<Device>
        get() = playthroughs.map { it.playthrough.platform }.filter { it.isNotBlank() }
            .ifEmpty { listOf(game.ownedOn).filter { it.isNotBlank() } }.ifEmpty { game.platforms.split("|") }
            .mapNotNullTo(mutableSetOf(), Device::of)

    /** The latest thing the user wrote down about where they are. What an automatic read wrote does not count. */
    val lastNote: Session?
        get() = (current ?: playthroughs.maxByOrNull { it.playthrough.id })?.sessions?.filter { it.note.isNotBlank() }?.maxWithOrNull(compareBy({ it.playedOn }, { it.id }))

    /** [timeLeft] for someone who takes [tempo] times as long as most. */
    fun leftFor(tempo: Double?): Int? = timeLeft?.let { left ->
        val usual = game.lengthHours?.let { it * 60 } ?: return left
        if (tempo == null || left != usual - (current?.minutes ?: 0)) left else ((usual * tempo).toInt() - (current?.minutes ?: 0)).takeIf { it > 0 } ?: left
    }

    /** Minutes still to go. Null when there is no telling, as for a game without an end. */
    val timeLeft: Int?
        get() {
            if (game.status == Mode.ENDLESS) return null
            val spent = current?.minutes ?: 0
            val usual = game.lengthHours?.let { it * 60 - spent }
            if (usual != null && usual > 0) return usual
            val part = game.progress ?: return null
            return if (spent > 0 && part in 5..99) spent * (100 - part) / part else null
        }

    val photoFiles: List<String> get() = playthroughs.flatMap { p -> p.sessions.flatMap { it.photoFiles } }

    /** One-based position, oldest first. */
    fun ordinalOf(playthroughId: Long): Int =
        playthroughs.map { it.playthrough.id }.sorted().indexOf(playthroughId) + 1
}

/**
 * Leaves out the times that cannot be true. IGDB's are averages of what a few people typed in, so one wrong entry can make thousands of hours.
 * What stays rises from the first to the last, each at most ten times the one before (forty while it is under 100 hours), and none is over
 * 1000 hours. As many stay as can. Between two that rule each other out the shorter is believed, as the mistakes are nearly always too long.
 */
internal fun believable(times: List<Int?>): List<Int?> {
    fun fits(kept: List<Int>) = kept.all { it in 1..60_000 } && kept.zipWithNext().all { (a, b) -> b >= a && (b <= a * 10L || b <= 6_000 && b <= a * 40L) }
    val known = times.indices.filter { times[it] != null }
    val best = (0 until (1 shl known.size)).map { pick -> known.filterIndexed { i, _ -> pick shr i and 1 == 1 } }
        .filter { kept -> fits(kept.map { times[it]!! }) }
        .maxWith(compareBy<List<Int>> { it.size }.thenByDescending { kept -> kept.sumOf { times[it]!!.toLong() } })
    return times.mapIndexed { i, time -> time.takeIf { i in best } }
}
