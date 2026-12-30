package app.backlit.data

import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Which part of a picture shows, in percent. [x] and [y] say how far along the hidden part it is, and [zoom] how much larger than needed the picture is. */
@Serializable
data class Spot(val x: Int = 50, val y: Int = 50, val zoom: Int = 100) {
    /** The same within what makes sense, whoever wrote it. */
    fun tidy() = Spot(x.coerceIn(0, 100), y.coerceIn(0, 100), zoom.coerceIn(100, MOST))
    companion object { const val MOST = 250 }
}

/** Art of one game that stands at the top of the user's profile. [picture] is an address, the name of a file among the covers, or empty for what the game itself shows. */
@Serializable
data class BannerArt(val title: String, val picture: String, val spot: Spot = Spot()) {
    /** What to show, best first. The game itself steps in when the picture is gone. */
    fun art(covers: Covers, game: Game?): GameArt {
        val own = game?.let(covers::art) ?: artOf(title, null)
        val chosen = if (picture.isEmpty()) null else if (picture.startsWith("https://")) picture else covers.file(picture).takeIf(File::exists)
        return GameArt(listOfNotNull(chosen) + own.covers, listOfNotNull(chosen) + own.scenes, spot = spot.tidy())
    }

    companion object { fun of(text: String?): BannerArt? = if (text.isNullOrEmpty()) null else try { Json.decodeFromString<BannerArt>(text) } catch (e: IllegalArgumentException) { null } }
}

/** One picture to choose from. [small] is a lighter copy to show in the list. */
data class BannerChoice(val picture: String, val small: String = picture)

/** The art of a game that suits a banner: made wide first, then its covers, then its screenshots. */
fun bannerChoices(game: Game, covers: Covers, found: List<CoverChoice>): List<BannerChoice> = buildList {
    covers.art(game).scenes.forEach { one -> when (one) { is String -> add(BannerChoice(one)); is File -> add(BannerChoice(one.name)) } }
    found.forEach { one -> (one.file ?: one.url)?.let { add(BannerChoice(it, one.preview ?: it)) } }
    game.screenshotUrls.forEach { add(BannerChoice(it)) }
}.filter { it.picture.startsWith("https://") || covers.file(it.picture).exists() }.distinctBy { it.picture }
