package app.backlit.ui

import app.backlit.data.PlayState
import app.backlit.data.Playthrough
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Currency
import java.util.Locale
import kotlin.math.roundToInt

/** A length at a glance: "45 m", then hours with one decimal, such as "18.7 h". The space never breaks across lines. */
fun hours(minutes: Int): String = hoursAndUnit(minutes).let { (value, unit) -> "$value\u00A0$unit" }

/** The same in two parts, for numerals set larger than their unit. */
fun hoursAndUnit(minutes: Int): Pair<String, String> {
    if (minutes in 1..59) return "$minutes" to "m"
    val tenths = (minutes / 6.0).roundToInt()
    return (if (tenths % 10 == 0) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}") to "h"
}

/** To the minute, for setting and correcting a session. */
fun exactly(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0 -> "$m\u00A0m"
        m == 0 -> "$h\u00A0h"
        else -> "$h\u00A0h\u00A0$m\u00A0m"
    }
}

/** 85 becomes "8.5", 90 becomes "9". */
fun score(tenths: Int): String = if (tenths == 100) "10" else "${tenths / 10}.${tenths % 10}"

private val sameYear = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
private val otherYear = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())

fun day(epochDay: Long, today: LocalDate = LocalDate.now()): String {
    val date = LocalDate.ofEpochDay(epochDay)
    return when {
        date == today -> "Today"
        date == today.minusDays(1) -> "Yesterday"
        date.year == today.year -> date.format(sameYear)
        else -> date.format(otherYear)
    }
}

private val ordinals = listOf("First", "Second", "Third", "Fourth", "Fifth", "Sixth", "Seventh", "Eighth", "Ninth", "Tenth")

fun playthroughName(ordinal: Int): String =
    ordinals.getOrNull(ordinal - 1)?.let { "$it playthrough" } ?: "Playthrough $ordinal"

fun status(p: Playthrough): String {
    val ended = p.endedOn?.let { day(it).replaceFirstChar(Char::lowercase) }
    return when (p.state) {
        PlayState.IN_PROGRESS -> p.startedOn?.let { "Since ${day(it).replaceFirstChar(Char::lowercase)}" } ?: "In progress"
        else -> listOfNotNull(p.state.label, ended).joinToString(" ")
    }
}

fun joinDetails(vararg parts: String?): String = parts.filterNot { it.isNullOrBlank() }.joinToString(", ")

/** "Out today", or the date it came or will come out. */
fun release(on: Long, today: LocalDate = LocalDate.now()): String = when (val days = on - today.toEpochDay()) {
    0L -> "Out today"
    1L -> "Out tomorrow"
    else -> if (days > 0) "Out ${day(on, today)}" else "Out since ${day(on, today).replaceFirstChar(Char::lowercase)}"
}

/** A difference between two scores, with its sign. */
fun difference(tenths: Int): String = if (tenths > 0) "+${score(tenths)}" else if (tenths < 0) "\u2212${score(-tenths)}" else "0"

/** "Saturday 13 March 2027", for the one day a page is about. */
fun longDay(on: Long): String = LocalDate.ofEpochDay(on).format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", java.util.Locale.getDefault())).replaceFirstChar(Char::titlecase)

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
