package app.backlit.data

/** What the library lacks, so that it can be put right in one place. */
class Untidy(entries: List<GameEntry>, feats: List<Feat> = emptyList(), /** What the user said no to. */ waved: Set<String> = emptySet()) {
    private val ends = endings(feats)

    /** Games that an achievement says were played to the end. Whoever wants them elsewhere says so once. */
    val ended: List<Pair<GameEntry, Feat>> = entries.filter { e -> e.game.shelf.let { it == Shelf.PLAYING || it == Shelf.BACKLOG } && e.playthroughs.none { it.playthrough.state == PlayState.FINISHED } && "ended ${e.game.id}" !in waved }
        .mapNotNull { e -> ends[e.game.id]?.let { e to it } }

    /** Entries that a sync could only place between two days, newest first. */
    val unsure: List<Pair<GameEntry, Session>> = entries.flatMap { e -> e.playthroughs.flatMap { p -> p.sessions.filter { it.since != null }.map { e to it } } }.sortedByDescending { it.second.playedOn }

    /** The day an achievement gave away, for a game finished once. */
    fun dayFor(entry: GameEntry): Long? = if (entry.playthroughs.size == 1) ends[entry.game.id]?.doneOn else null

    /** Playthroughs that ended on a day nobody wrote down. */
    val endless: List<Pair<GameEntry, PlaythroughWithSessions>> = entries.flatMap { e ->
        e.playthroughs.filter { it.playthrough.state != PlayState.IN_PROGRESS && it.playthrough.endedOn == null }.map { e to it }
    }

    /** Games the user has without a word on what they are played on. */
    val placeless: List<GameEntry> = entries.filter { it.game.shelf != Shelf.WISHLIST && it.platform.isBlank() }

    /** Games that stand under a made cover. */
    val coverless: List<GameEntry> = entries.filter { it.game.coverUrl == null && it.game.coverFile == null }

    val twice: Int = twins(entries).size

    val count: Int get() = ended.size + unsure.size + endless.size + placeless.size + coverless.size + twice
}
