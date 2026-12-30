package app.backlit.data

import java.time.Instant
import java.time.ZoneId

/** Play that belongs to one day. [since] is the earliest day it can also have been, when nobody can tell. */
data class PlayPart(val day: Long, val minutes: Int, val since: Long? = null)

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE
private const val WHOLE_DAY = 24 * HOUR
/** How far a total can be behind the playing. Players see Steam catch up every half hour, and Xbox can take longer. */
internal const val STEAM_LAG = 30 * MINUTE
internal const val XBOX_LAG = 2 * HOUR
/** More than this over what fits was not played since the last read, whatever the lag. */
private const val SPARE = 3 * HOUR
/** A piece this short on the far side of midnight is as likely rounding as play. */
private const val SLIVER = 5

/**
 * Works out on which days [minutes] were played. Steam and Xbox share only a running total and when a game was
 * [last] played, so this is what can be known from those two and from when the total was read before, [from].
 *
 * Play is one stretch that ends at [last] and is cut at midnight. Steam sometimes gives the start instead: when the
 * time does not fit before [last] and does fit after it, [startsToo] lets it run forward from there.
 *
 * When Backlit could not look for so long that the play may have been on an earlier day, it stays in one piece and
 * says since when. [before] is the day of the last entry, which is as far back as it goes when the earlier read is of no help.
 * [lag] is how far a total can be behind the playing.
 */
fun playDays(minutes: Int, last: Long, from: Long, now: Long, before: Long?, lag: Long, startsToo: Boolean, zone: ZoneId = ZoneId.systemDefault()): List<PlayPart> {
    if (minutes <= 0) return emptyList()
    fun date(at: Long) = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
    fun dayOf(at: Long) = date(at).toEpochDay()
    val length = minutes * MINUTE
    val opened = if (from > 0) from - lag else 0
    val ended = if (last > 0) last else now
    val fits = from > 0 && length <= ended - opened + lag
    val runsOn = startsToo && !fits && last > 0 && from > 0 && opened - last < WHOLE_DAY && last + length <= now
    val end = if (runsOn) last + length else ended
    val day = dayOf(end - 1)
    val earliest = when {
        runsOn -> null
        // The total grew without the time of the last play moving into view: played offline, or never read before.
        from <= 0 || opened - ended > WHOLE_DAY || !fits && length > ended - opened + 2 * lag + SPARE -> before
        // Room for a break of two hours or more that may have been midnight.
        ended - opened - length > 2 * HOUR + lag -> dayOf(opened + lag)
        else -> null
    }?.takeIf { it < day }
    if (earliest != null || minutes > 24 * 60) return listOf(PlayPart(day, minutes, earliest))

    val parts = mutableListOf<PlayPart>()
    var left = minutes
    var to = end
    while (left > 0) {
        val on = date(to - 1)
        val midnight = on.atStartOfDay(zone).toInstant().toEpochMilli()
        val here = minOf(left, ((to - midnight) / MINUTE).toInt())
        if (here > 0) parts.add(0, PlayPart(on.toEpochDay(), here))
        left -= here
        to = midnight
    }
    val small = parts.indexOfFirst { it.minutes < SLIVER }
    if (parts.size == 2 && small >= 0) return listOf(parts[1 - small].copy(minutes = minutes))
    return parts
}
