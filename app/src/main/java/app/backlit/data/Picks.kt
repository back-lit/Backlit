package app.backlit.data

import app.backlit.mark
import app.backlit.tr
import kotlin.random.Random

/** How much time there is, by a game's usual length. */
enum class Room(val english: String, val hours: IntRange?) {
    ANY(mark("Any length"), null), SHORT(mark("Under 10 hours"), 0..9), MIDDLE(mark("10 to 40 hours"), 10..40), LONG(mark("Over 40 hours"), 41..Int.MAX_VALUE),
    /** These two go by the hours the user really has, which [Forecast] knows. */
    WEEKEND(mark("Fits this weekend"), null), BEFORE(mark("Before the next release"), null);

    val label get() = tr(english)
}

/** What the user feels like, by genres and kinds. */
enum class Mood(val english: String, vararg val kinds: String) {
    ANY(mark("Anything")),
    CALM(mark("Something calm"), "Cozy", "Puzzle", "Casual", "Simulation", "Card", "Family", "Board Games", "Educational"),
    STORY(mark("A story"), "Story rich", "RPG", "Adventure"),
    ACTION(mark("Action"), "Action", "Shooter", "Fighting", "Racing", "Arcade", "Sports"),
    THINKING(mark("Something to think about"), "Strategy", "Puzzle", "Turn-based", "Card", "Board Games"),
    HARD(mark("A challenge"), "Difficult", "Soulslike", "Roguelike", "Metroidvania", "Platformer"),
    TOGETHER(mark("Playing together"), "Co-op", "Multiplayer", "Split screen", "Online"),
    SCARY(mark("A scare"), "Horror");

    val label get() = tr(english)

    /** The user's own tags that say the same. */
    val moods: Set<String> get() = when (this) {
        ANY -> emptySet()
        CALM -> setOf("Calm", "Cozy")
        STORY -> setOf("Sad", "Hopeful", "Epic")
        ACTION -> setOf("Tense", "Epic")
        THINKING -> setOf("Thoughtful")
        HARD -> setOf("Challenging")
        TOGETHER -> setOf("Social")
        SCARY -> setOf("Scary", "Dark")
    }
}

/** Suggests from the backlog. The user's own scores decide which come first, with enough chance in it to surprise. */
object Picks {
    /** [liked] is a genre in this game that the user rates above their average, with that genre's average. */
    data class Pick(val entry: GameEntry, val liked: Taste.Group?)

    fun of(entries: List<GameEntry>, room: Room, mood: Mood, seed: Int, pace: Pace? = null, /** In minutes, for this player. */ most: Int? = null, tempo: Double? = null): List<Pick> {
        val taste = Taste(entries)
        val average = taste.average ?: 0
        val chance = Random(seed)
        return entries.filter { it.game.shelf == Shelf.BACKLOG }.sortedBy { it.game.id }.map { it to chance.nextInt(20) }
            .filter { (e, _) -> room.hours == null || e.game.lengthHours?.let { it in room.hours } == true }
            .filter { (e, _) -> most == null || e.leftFor(tempo)?.let { it <= most } == true }
            .filter { (e, _) -> mood == Mood.ANY || (e.game.genreNames + e.game.traitNames).any { it in mood.kinds } || e.game.moodNames.any { it in mood.moods } }
            .filter { (e, _) -> pace == null || e.game.pace == pace }
            .map { (e, luck) ->
                val known = taste.genres.filter { it.name in e.game.genreNames }
                val expected = if (known.isEmpty()) average else known.map { it.average }.average().toInt()
                Pick(e, known.filter { it.average > average }.maxByOrNull { it.average }) to expected + luck
            }
            .sortedByDescending { it.second }.map { it.first }
    }
}
