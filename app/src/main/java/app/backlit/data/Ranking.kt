package app.backlit.data

/** Best first: by score, then by the places the user gave to games with the same score. */
val rankOrder: Comparator<GameEntry> = compareByDescending<GameEntry> { it.game.tenths ?: 0 }
    .thenBy { it.game.place ?: Int.MAX_VALUE }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.game.title }

private val FAVORITES = setOf("favorites", "favourites", "favorite", "favourite")

/** The games on a list the user named Favorites. */
fun List<GameEntry>.favored(): List<GameEntry> = filter { e -> e.game.listNames.any { it.lowercase() in FAVORITES } }
