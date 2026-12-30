package app.backlit

import android.content.Context
import android.os.Build
import java.io.File
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Keeps what went wrong when Backlit closed by itself, so that the user can send it. Nothing is sent without them. */
object Crash {
    private fun file(context: Context) = File(context.filesDir, "problem.txt")

    /** Writes before anything else handles it, and then lets Android close the app as it always does. */
    fun watch(context: Context) {
        val next = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try { file(context).writeText(report(error)) } catch (e: Exception) { /* A full phone. The app closes all the same. */ }
            next?.uncaughtException(thread, error)
        }
    }

    /** The versions, the time and where in the code it happened. Addresses lose what follows the question mark, as keys stand there. */
    fun report(error: Throwable, at: LocalDateTime = LocalDateTime.now()): String = buildString {
        appendLine("Backlit ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        appendLine("Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine(at.truncatedTo(ChronoUnit.MINUTES).toString().replace("T", " "))
        appendLine()
        append(traced(error).replace(ASKED, "$1").replace(LONG, "(left out)").take(LONGEST))
    }

    /** Where it happened. What an error says is only kept from Android and Kotlin themselves, as others quote what they read, and that can be a title or a note. */
    private fun traced(error: Throwable): String = buildString {
        var one: Throwable? = error
        var depth = 0
        while (one != null && depth++ < 6) {
            if (depth > 1) append("Caused by: ")
            appendLine(one.javaClass.name + one.message?.takeIf { _ -> one!!.javaClass in PLAIN }?.let { ": $it" }.orEmpty())
            one.stackTrace.take(80).forEach { appendLine("    at $it") }
            one = one.cause
        }
    }

    private val PLAIN = setOf<Class<*>>(
        IllegalStateException::class.java, IllegalArgumentException::class.java, NullPointerException::class.java, ClassCastException::class.java,
        IndexOutOfBoundsException::class.java, ArrayIndexOutOfBoundsException::class.java, NoSuchElementException::class.java, UnsupportedOperationException::class.java, OutOfMemoryError::class.java,
    )

    fun last(context: Context): String? = file(context).takeIf { it.exists() }?.let { try { it.readText() } catch (e: java.io.IOException) { null } }?.takeIf { it.isNotBlank() }

    fun forget(context: Context) { file(context).delete() }

    private val ASKED = Regex("""(https?://[^\s?]+)\?\S*""")
    /** Anything that could be a key. */
    private val LONG = Regex("""(?<![\w.$/])(?=\w*\d)[A-Za-z0-9_-]{24,}(?![\w.$(])""")
    private const val LONGEST = 40_000
}
