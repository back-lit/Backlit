package app.backlit.data

import java.io.Writer
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlin.math.roundToInt

/** A library as a spreadsheet: one game on each row. It goes in and out of any spreadsheet app, and reads what other trackers export. */
object Csv {
    private val columns: List<Pair<String, (GameEntry) -> Any?>> = listOf(
        "Title" to { it.game.title }, "Shelf" to { it.game.shelf.english }, "Status" to { it.game.status?.english },
        "Score" to { it.game.tenths?.let(::tenth) }, "Hours" to { it.minutes.takeIf { m -> m > 0 }?.let { m -> tenth((m / 6.0).roundToInt()) } },
        "Platform" to { it.platform }, "Copy" to { it.game.ownership?.english }, "Started" to { e -> e.playthroughs.mapNotNull { it.playthrough.startedOn }.minOrNull()?.let(LocalDate::ofEpochDay) },
        "Finished" to { e -> e.playthroughs.filter { it.playthrough.state != PlayState.IN_PROGRESS }.map { it.playthrough }.filter { it.endedOn != null }.maxByOrNull { it.endedOn!! }?.let { "${LocalDate.ofEpochDay(it.endedOn!!)}".take(when (it.rough) { null -> 10; Rough.MONTH -> 7; Rough.YEAR -> 4 }) } },
        "Playthroughs" to { it.playthroughs.size.takeIf { n -> n > 0 } }, "Progress" to { it.game.progress }, "Year" to { it.game.year }, "Genres" to { it.game.genres }, "Lists" to { it.game.listNames.joinToString(", ") },
        "Story" to { it.game.storyTenths?.let(::tenth) }, "Gameplay" to { it.game.playTenths?.let(::tenth) }, "Art" to { it.game.artTenths?.let(::tenth) }, "Sound" to { it.game.soundTenths?.let(::tenth) },
        "Moods" to { it.game.moodNames.joinToString(", ") }, "Pace" to { it.game.pace?.english }, "Paid" to { it.game.paid?.let { p -> "%d.%02d".format(Locale.ROOT, p / 100, p % 100) } },
        "Edition" to { it.game.edition }, "Condition" to { it.game.condition?.english }, "Lent to" to { it.game.lentTo }, "Barcode" to { it.game.barcode },
        "Dropped because" to { it.game.dropReason?.english }, "Review" to { it.game.review },
    )

    private fun tenth(tenths: Int) = "${tenths / 10}.${tenths % 10}"

    fun write(entries: List<GameEntry>, to: Writer) {
        // Excel takes the file for another alphabet without this mark.
        to.write("\uFEFF")
        to.write(columns.joinToString(",") { it.first } + "\r\n")
        entries.sortedBy { it.game.title.lowercase() }.forEach { e -> to.write(columns.joinToString(",") { quoted(it.second(e)?.toString().orEmpty()) } + "\r\n") }
        to.flush()
    }

    private fun quoted(text: String) = if (text.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"${text.replace("\"", "\"\"")}\"" else text

    /** Rows of cells. Quoted cells may hold separators, quotes and line breaks. */
    internal fun cells(text: String): List<List<String>> {
        val body = text.removePrefix("\uFEFF")
        val first = body.lineSequence().firstOrNull().orEmpty()
        val split = listOf(',', ';', '\t').maxByOrNull { c -> first.count { it == c } } ?: ','
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        fun endCell() { row += cell.toString().trim(); cell.clear() }
        fun endRow() { endCell(); if (row.any { it.isNotEmpty() }) rows += row; row = mutableListOf() }
        while (i < body.length) {
            val c = body[i]
            when {
                quoted && c == '"' && body.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                quoted && c == '"' -> quoted = false
                quoted -> cell.append(c)
                c == '"' && cell.isBlank() -> { cell.clear(); quoted = true }
                c == split -> endCell()
                c == '\n' -> endRow()
                c == '\r' -> if (body.getOrNull(i + 1) != '\n') endRow()
                else -> cell.append(c)
            }
            i++
        }
        endRow()
        return rows
    }

    private val names = mapOf(
        "title" to listOf("title", "name", "game", "game title", "game name"),
        "shelf" to listOf("shelf", "shelves", "status", "list", "state", "play status", "category", "completion status"),
        "score" to listOf("score", "rating", "my rating", "your rating", "user rating", "stars"),
        "hours" to listOf("hours", "hours played", "playtime", "play time", "time played", "playtime (hours)", "main story", "time"),
        "platform" to listOf("platform", "platforms", "system", "console", "played on"),
        "started" to listOf("started", "date started", "start date", "started on"),
        "finished" to listOf("finished", "date finished", "finish date", "completed", "completion date", "date completed", "finished on", "end date", "beaten"),
        "year" to listOf("year", "release year", "release date", "released", "first release date"),
        "genres" to listOf("genres", "genre"), "lists" to listOf("lists", "tags"), "review" to listOf("review", "notes", "comment", "comments", "note"),
        "paid" to listOf("paid", "price", "price paid", "cost", "purchase price"), "copy" to listOf("copy", "ownership", "ownership type", "format"),
        "story" to listOf("story"), "gameplay" to listOf("gameplay"), "art" to listOf("art"), "sound" to listOf("sound"), "moods" to listOf("moods", "mood"), "pace" to listOf("pace"),
        "mode" to listOf("status"), "progress" to listOf("progress"), "edition" to listOf("edition"), "condition" to listOf("condition"), "lent" to listOf("lent to"), "barcode" to listOf("barcode", "upc", "ean"),
        "reason" to listOf("dropped because"),
    )

    /** Null when no column holds titles. Columns are found by name, so their order and any others do not matter. */
    fun read(text: String): List<Row>? {
        val cells = cells(text)
        val head = cells.firstOrNull()?.map { it.lowercase().replace('_', ' ').trim() } ?: return null
        val at = names.mapValues { (_, known) -> known.firstNotNullOfOrNull { n -> head.indexOf(n).takeIf { it >= 0 } } }
        val title = at["title"] ?: return null
        val rows = cells.drop(1).filter { !it.getOrNull(title).isNullOrBlank() }
        fun List<String>.of(name: String) = at[name]?.let { getOrNull(it) }.orEmpty().trim()
        // Every site has its own scale. The highest score in the file tells which.
        val top = rows.mapNotNull { number(it.of("score")) }.maxOrNull() ?: 0.0
        val scale = if (top > 10) 1.0 else if (top > 5 || "shelf" in head && "status" in head) 10.0 else 20.0
        val dayFirst = dayFirst(rows.flatMap { listOf(it.of("started"), it.of("finished")) })
        return rows.map { row ->
            val ended = date(row.of("finished"), dayFirst)
            val about = if (ended == null) rough(row.of("finished")) else null
            val hours = hours(row.of("hours"))
            val shelf = shelf(row.of("shelf")) ?: if (ended != null || about != null) Shelf.FINISHED else Shelf.BACKLOG
            fun part(name: String) = number(row.of(name))?.let { (it * 10).roundToInt().coerceIn(1, 100) }
            fun words(name: String) = row.of(name).split('|', ',', ';').map { it.trim() }.filter { it.isNotEmpty() }
            Row(
                Game(
                    title = row.of("title"), shelf = shelf, year = Regex("(19|20)\\d{2}").find(row.of("year"))?.value?.toInt(), genres = words("genres").joinToString(", "),
                    tenths = number(row.of("score"))?.takeIf { it > 0 }?.let { (it * scale).roundToInt().coerceIn(1, 100) }, review = row.of("review"),
                    lists = words("lists").distinctBy { it.lowercase() }.sortedBy { it.lowercase() }.joinToString("|"), ownedOn = row.of("platform").split(several).map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty(),
                    ownership = labelled<Ownership>(row.of("copy")) { it.english }, mode = labelled<Mode>(row.of("mode")) { it.english }.takeIf { shelf == Shelf.PLAYING },
                    paid = number(row.of("paid"))?.let { (it * 100).roundToInt() }, storyTenths = part("story"), playTenths = part("gameplay"), artTenths = part("art"), soundTenths = part("sound"),
                    moods = MOODS.filter { m -> words("moods").any { it.equals(m, ignoreCase = true) } }.joinToString("|"), pace = labelled<Pace>(row.of("pace")) { it.english },
                    progress = number(row.of("progress"))?.roundToInt()?.coerceIn(0, 100) ?: if (shelf == Shelf.FINISHED) 100 else null, edition = row.of("edition"), condition = labelled<Condition>(row.of("condition")) { it.english },
                    lentTo = row.of("lent"), barcode = row.of("barcode"), dropReason = labelled<DropReason>(row.of("reason")) { it.english },
                ),
                minutes = hours, startedOn = date(row.of("started"), dayFirst), endedOn = ended ?: about?.first, rough = about?.second,
            )
        }
    }

    private inline fun <reified T : Enum<T>> labelled(text: String, label: (T) -> String): T? = enumValues<T>().find { label(it).equals(text, ignoreCase = true) }

    /** Between two platforms. The line in "Xbox Series X|S" is part of its name. */
    private val several = Regex("[,;]|\\|(?!S\\b)")

    /** The words trackers use for a shelf, the most telling first: "unplayed" also holds "played". */
    private fun shelf(text: String): Shelf? {
        val word = text.lowercase()
        fun has(vararg parts: String) = parts.any { it in word }
        return when {
            word.isBlank() -> null
            has("wish", "want") -> Shelf.WISHLIST
            has("unplayed", "not played", "never played", "backlog", "to play", "not started", "owned", "up next") -> Shelf.BACKLOG
            has("drop", "abandon", "retired", "shelved", "gave up", "quit", "not finish", "n't finish", "dnf") -> Shelf.DROPPED
            has("playing", "in progress", "started", "paused", "on hold", "replaying", "endless") -> Shelf.PLAYING
            has("unfinish", "incomplet", "uncomplet", "not complet", "not beat", "unbeat", "never finish", "never beat", "never complet") -> Shelf.BACKLOG
            has("finish", "complet", "beat", "played", "master", "done", "100%") -> Shelf.FINISHED
            else -> null
        }
    }

    /** "8,5", "8.5/10" and "$19.99" all hold one number. */
    private fun number(text: String): Double? = Regex("\\d+(?:[.,]\\d+)?").find(text.replace(Regex("(?<=\\d)[ ,.](?=\\d{3}\\b)"), ""))?.value?.replace(',', '.')?.toDoubleOrNull()

    /** Hours as a number, or written out such as "12h 30m" or "12:30". */
    private fun hours(text: String): Int {
        val word = text.lowercase()
        Regex("^(\\d+):(\\d{2})(?::\\d{2})?$").find(word)?.let { return it.groupValues[1].toInt() * 60 + it.groupValues[2].toInt() }
        val h = Regex("(\\d+(?:[.,]\\d+)?)\\s*h").find(word)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
        val m = Regex("(\\d+)\\s*m").find(word)?.groupValues?.get(1)?.toIntOrNull()
        if (h != null || m != null) return ((h ?: 0.0) * 60).roundToInt() + (m ?: 0)
        // "12.333" is twelve and a third. Only a comma stands between thousands here.
        return ((Regex("^\\d+\\.\\d+$").find(word)?.value?.toDoubleOrNull() ?: number(word) ?: 0.0) * 60).roundToInt()
    }

    /** Whether 03/04 is the third of April. One date in the file that can only be read one way settles it for all. */
    private fun dayFirst(dates: List<String>): Boolean {
        val pairs = dates.mapNotNull { Regex("^(\\d{1,2})[/.-](\\d{1,2})[/.-]\\d{4}").find(it)?.destructured?.let { (a, b) -> a.toInt() to b.toInt() } }
        return if (pairs.any { it.first > 12 }) true else if (pairs.any { it.second > 12 }) false else Locale.getDefault().country !in setOf("US", "PH")
    }

    /** "2019", "March 2019", "2019-03" or "3/2019": the first day of it, and how much of it is known. */
    private fun rough(text: String): Pair<Long, Rough>? {
        val word = text.trim().replace(Regex("\\s+"), " ")
        fun first(year: Int, month: Int) = if (year in 1951..LocalDate.now().year && month in 1..12) LocalDate.of(year, month, 1).toEpochDay() else null
        if (Regex("^\\d{4}$").matches(word)) return first(word.toInt(), 1)?.let { it to Rough.YEAR }
        Regex("^(\\d{4})[-/.](\\d{1,2})$").find(word)?.destructured?.let { (y, m) -> return first(y.toInt(), m.toInt())?.let { it to Rough.MONTH } }
        Regex("^(\\d{1,2})[-/.](\\d{4})$").find(word)?.destructured?.let { (m, y) -> return first(y.toInt(), m.toInt())?.let { it to Rough.MONTH } }
        val (name, year) = Regex("^(\\p{L}{3,9})\\.?,? (\\d{4})$").find(word)?.destructured ?: return null
        val month = MONTHS.indexOfFirst { it == name.lowercase() || it.take(3) == name.lowercase() }
        return if (month < 0) null else first(year.toInt(), month + 1)?.let { it to Rough.MONTH }
    }
    private val MONTHS = listOf("january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december")

    private fun date(text: String, dayFirst: Boolean): Long? {
        // The time of day, if there is one, comes last.
        val word = text.trim().replace(Regex("[T ]+\\d{1,2}:\\d{2}.*$"), "").replace(Regex("\\s+"), " ").trim()
        if (word.isEmpty()) return null
        val short = if (dayFirst) "d/M/yyyy" else "M/d/yyyy"
        val plain = if (Regex("^\\d{1,2}[.-]\\d{1,2}[.-]\\d{4}$").matches(word)) word.replace('.', '/').replace('-', '/') else word
        return listOf("yyyy-M-d", "yyyy/M/d", short, "MMM d, yyyy", "MMMM d, yyyy", "d MMM yyyy", "d MMMM yyyy").firstNotNullOfOrNull {
            try { LocalDate.parse(plain, DateTimeFormatter.ofPattern(it, Locale.ENGLISH)).toEpochDay() } catch (e: DateTimeParseException) { null }
        }
    }
}
