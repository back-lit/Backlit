package app.backlit.ui

import app.backlit.data.Rough
import app.backlit.dates
import app.backlit.Language
import app.backlit.mark
import app.backlit.tr
import app.backlit.data.PlayState
import app.backlit.data.Playthrough
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.WeekFields
import java.util.Currency
import java.util.Locale
import kotlin.math.roundToInt

/** A length at a glance: "45 m", then hours with one decimal, such as "18.7 h". The space never breaks across lines. */
fun hours(minutes: Int): String = hoursAndUnit(minutes).let { (value, unit) -> "$value\u00A0${tr(unit)}" }

/** The same in two parts, for numerals set larger than their unit. */
fun hoursAndUnit(minutes: Int): Pair<String, String> {
    if (minutes in 1..59) return "$minutes" to mark("m")
    val tenths = (minutes / 6.0).roundToInt()
    // Past a thousand, a tenth of an hour says nothing anymore.
    if (tenths >= 10_000) return "%,d".format(Language.locale, (minutes / 60.0).roundToInt()) to mark("h")
    return (if (tenths % 10 == 0) "${tenths / 10}" else "${tenths / 10}${Language.point}${tenths % 10}") to mark("h")
}

/** To the minute, for setting and correcting a session. */
fun exactly(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0 -> "$m\u00A0${tr("m")}"
        m == 0 -> "$h\u00A0${tr("h")}"
        else -> "$h\u00A0${tr("h")}\u00A0$m\u00A0${tr("m")}"
    }
}

/** 85 becomes "8.5", 90 becomes "9". */
fun score(tenths: Int): String = if (tenths == 100) "10" else "${tenths / 10}${Language.point}${tenths % 10}"

private val sameYear get() = dates("d MMM")
private val otherYear get() = dates("d MMM yyyy")

/** A day in the middle of a sentence. The name of a month keeps its capital. */
internal fun String.midway() = if (this == tr("Today") || this == tr("Yesterday")) replaceFirstChar(Char::lowercase) else this

fun day(epochDay: Long, today: LocalDate = LocalDate.now()): String {
    val date = LocalDate.ofEpochDay(epochDay)
    return when {
        date == today -> tr("Today")
        date == today.minusDays(1) -> tr("Yesterday")
        date.year == today.year -> date.format(sameYear)
        else -> date.format(otherYear)
    }
}

private val ordinals = listOf(
    mark("First playthrough"), mark("Second playthrough"), mark("Third playthrough"), mark("Fourth playthrough"), mark("Fifth playthrough"),
    mark("Sixth playthrough"), mark("Seventh playthrough"), mark("Eighth playthrough"), mark("Ninth playthrough"), mark("Tenth playthrough"),
)

fun playthroughName(ordinal: Int): String =
    ordinals.getOrNull(ordinal - 1)?.let { tr(it) } ?: tr("Playthrough {1}", ordinal)

/** A day, or as much of it as is known. */
fun dated(on: Long, rough: Rough?): String = when (rough) {
    null -> day(on)
    Rough.MONTH -> LocalDate.ofEpochDay(on).format(dates("LLLL yyyy"))
    Rough.YEAR -> "${LocalDate.ofEpochDay(on).year}"
}

fun status(p: Playthrough): String {
    val ended = p.endedOn?.let { dated(it, p.rough).midway() }
    return when (p.state) {
        PlayState.IN_PROGRESS -> p.startedOn?.let { tr("Since {1}", day(it).midway()) } ?: tr("In progress")
        else -> listOfNotNull(p.state.label, ended).joinToString(" ")
    }
}

fun joinDetails(vararg parts: String?): String = parts.filterNot { it.isNullOrBlank() }.joinToString(", ")

/** "moved from Feb 12" for a game that is still to come and was given another day. */
fun moved(game: app.backlit.data.Game): String? = game.releaseWas?.takeIf { it != game.releasedOn && (game.releasedOn ?: 0) > LocalDate.now().toEpochDay() }?.let { tr("moved from {1}", day(it).midway()) }

/** "Out today", or the date it came or will come out. */
fun release(on: Long, today: LocalDate = LocalDate.now()): String = when (val days = on - today.toEpochDay()) {
    0L -> tr("Out today")
    1L -> tr("Out tomorrow")
    else -> if (days > 0) tr("Out {1}", day(on, today)) else tr("Out since {1}", day(on, today).midway())
}

/** A difference between two scores, with its sign. */
fun difference(tenths: Int): String = if (tenths > 0) "+${score(tenths)}" else if (tenths < 0) "\u2212${score(-tenths)}" else "0"

/** "Saturday 13 March 2027", for the one day a page is about. */
fun longDay(on: Long): String = LocalDate.ofEpochDay(on).format(dates("EEEE d MMMM yyyy")).replaceFirstChar(Char::titlecase)

/** With its year, for something that is read long after today. */
fun fullDay(on: Long): String = LocalDate.ofEpochDay(on).format(otherYear)

/** Hundredths as money, in the user's own way of writing it. Without a currency, it is their own country's. */
fun money(hundredths: Int, currency: String = ""): String {
    val format = NumberFormat.getCurrencyInstance(Locale.getDefault())
    if (currency.isNotEmpty()) try { format.currency = Currency.getInstance(currency) } catch (e: IllegalArgumentException) { return "%.2f %s".format(hundredths / 100.0, currency) }
    // Whole amounts read better without their zeros, and yen never has any.
    format.maximumFractionDigits = 2
    format.minimumFractionDigits = if (hundredths % 100 == 0) 0 else 2
    return format.format(hundredths / 100.0)
}

/** "1:04:09", for time that is running. */
fun clock(millis: Long): String {
    val s = millis / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(Locale.ROOT, s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(Locale.ROOT, s / 60, s % 60)
}

/** The day a week starts with where the phone is, whatever language the app speaks. */
internal fun weekStart(): DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek
