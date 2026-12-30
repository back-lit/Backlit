package app.backlit

import android.content.Context
import android.icu.text.PluralRules
import android.os.LocaleList
import android.text.format.DateFormat
import java.io.IOException
import java.text.DecimalFormatSymbols
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The words the app is shown in. English stands in the code; every other language is a file in languages/ at the top of the project,
 * which the build puts in the app. A text without a translation is shown in English.
 */
object Language {
    /** The plural forms of a text by its English. One form for a text that counts nothing. */
    @Volatile private var words: Map<String, List<String>> = emptyMap()
    @Volatile private var forms: PluralRules? = null

    /** What dates and names of days are written in, so they match the words around them. */
    @Volatile var locale: Locale = Locale.getDefault()
        private set
    val english: Boolean get() = words.isEmpty()

    /** Whether there is a language to choose. */
    @Volatile var several = false
        private set

    /** What stands before the tenths of a score or an hour. */
    @Volatile var point: Char = '.'
        private set

    /** Takes the first of the phone's languages that the app has. */
    fun choose(context: Context, wanted: LocaleList = context.resources.configuration.locales) {
        val here = try { context.assets.list(FOLDER).orEmpty().map { it.removeSuffix(".po") } } catch (e: IOException) { emptyList() }
        several = here.isNotEmpty()
        for (i in 0 until wanted.size()) {
            val one = wanted[i]
            if (one.language == "en") return use(one)
            val code = when (one.language) { "in" -> "id"; "iw" -> "he"; else -> one.language }
            // Another country's way of writing it is closer than English, except for the two ways to write Chinese.
            val name = here.find { it == "${code}_${one.country}" } ?: here.find { it == code } ?: here.find { it.startsWith("${code}_") && code != "zh" } ?: continue
            return use(one, try { read(context.assets.open("$FOLDER/$name.po").bufferedReader().use { it.readText() }) } catch (e: IOException) { emptyMap() })
        }
        use(Locale.UK)
    }

    internal fun use(locale: Locale, words: Map<String, List<String>> = emptyMap()) {
        this.locale = locale
        forms = if (words.isEmpty()) null else PluralRules.forLocale(locale)
        point = if (words.isEmpty()) '.' else DecimalFormatSymbols.getInstance(locale).decimalSeparator
        this.words = words
    }

    internal fun one(text: String) = words[text]?.first() ?: text

    internal fun many(n: Long, one: String, many: String): String {
        val known = words[one + BOTH + many] ?: return if (n == 1L) one else many
        val rules = forms ?: return known.last()
        // The file lists them in the order few, many and so on that every such file for the language uses.
        val at = ORDER.filter { it in rules.keywords }.indexOf(rules.select(n.toDouble()))
        return known.getOrElse(at) { known.last() }
    }

    /** Reads a gettext file. Texts that are empty or marked as unsure are left out. */
    internal fun read(file: String): Map<String, List<String>> = buildMap {
        for (block in file.replace("\r", "").split(Regex("\n\\s*\n"))) {
            val lines = block.lines()
            if (lines.any { it.startsWith("#,") && "fuzzy" in it }) continue
            var id = ""; var both: String? = null; val said = mutableListOf<String>(); var into = 0
            for (line in lines) {
                if (line.startsWith("#") || line.isBlank()) continue
                into = when {
                    line.startsWith("msgctxt") -> 3
                    line.startsWith("msgid_plural") -> 1.also { both = "" }
                    line.startsWith("msgid") -> 0
                    line.startsWith("msgstr") -> 2.also { said += "" }
                    else -> into
                }
                val part = plain(line.substringAfter('"', "").substringBeforeLast('"', ""))
                when (into) { 0 -> id += part; 1 -> both += part; 2 -> said[said.lastIndex] += part }
            }
            if (id.isNotEmpty() && said.isNotEmpty() && said.all { it.isNotEmpty() }) put(both?.let { id + BOTH + it } ?: id, said)
        }
    }

    private fun plain(text: String) = if ('\\' !in text) text else Regex("\\\\(.)").replace(text) { when (val c = it.groupValues[1]) { "n" -> "\n"; "t" -> "\t"; else -> c } }

    private const val FOLDER = "languages"
    private const val BOTH = "\u0000"
    private val ORDER = listOf("zero", "one", "two", "few", "many", "other")
}

/** The text in the user's language, with [with] in the places of {1}, {2} and so on. */
fun tr(text: String, vararg with: Any?): String = Language.one(text).let { if (with.isEmpty()) it else fill(it, null, with) }

/** A text that depends on a count, which stands in the place of {n}. */
fun trn(n: Number, one: String, many: String, vararg with: Any?): String = fill(Language.many(n.toLong(), one, many), n, with)

/** Text that is kept in English and looked up when it is shown, with [tr]. This only tells the script that collects the texts. */
@Suppress("NOTHING_TO_INLINE") inline fun mark(text: String): String = text

/** A word that starts a text, put inside a sentence. Only English writes all of its words small there. */
fun String.within(): String = if (Language.english) lowercase() else this

/** Writes dates with [parts] of them, such as "d MMMM", in the order the language has for them. */
fun dates(parts: String): DateTimeFormatter =
    DateTimeFormatter.ofPattern(if (Language.english) parts else DateFormat.getBestDateTimePattern(Language.locale, parts.replace(" ", "").replace('L', 'M')), Language.locale)

private fun fill(text: String, n: Number?, with: Array<out Any?>): String {
    if ('{' !in text) return text
    val out = StringBuilder(text.length + 32)
    var i = 0
    while (i < text.length) {
        val end = if (text[i] == '{') text.indexOf('}', i) else -1
        val name = if (end > 0) text.substring(i + 1, end) else ""
        val at = name.toIntOrNull()
        if (name == "n" && n != null) { out.append(n); i = end + 1 }
        else if (at != null && at in 1..with.size) { out.append(with[at - 1]); i = end + 1 }
        else out.append(text[i++])
    }
    return out.toString()
}

/** "Playing, Backlog or Wishlist". */
fun anyOf(parts: List<String>): String = if (parts.size < 2) parts.joinToString() else tr("{1} or {2}", parts.dropLast(1).joinToString(", "), parts.last())
