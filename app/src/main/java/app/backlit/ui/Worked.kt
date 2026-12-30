package app.backlit.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The last answers to questions about the whole library, so that coming back to a page asks nothing twice. */
class Worked {
    private class Answer(val from: List<Any?>, val it: Any)
    private val last = java.util.concurrent.ConcurrentHashMap<String, Answer>()

    /** What was worked out from exactly these. */
    @Suppress("UNCHECKED_CAST")
    internal fun <T : Any> of(name: String, from: List<Any?>): T? = last[name]?.takeIf { a -> a.from.size == from.size && a.from.indices.all { a.from[it] === from[it] || a.from[it] == from[it] } }?.it as T?
    @Suppress("UNCHECKED_CAST")
    internal fun <T : Any> latest(name: String): T? = last[name]?.it as T?
    internal fun keep(name: String, from: List<Any?>, it: Any) { last[name] = Answer(from, it) }
}

/** From this many games on, going through all of them takes longer than a picture may. */
internal const val MANY = 250

/**
 * Works something out from [from], beside the screen where the library is large, so that no swipe has to wait for it. Null until the first answer.
 * After a change the answer before it stays until the new one is there.
 */
@Composable
internal fun <T : Any> rememberWorked(held: Worked, name: String, games: Int, vararg from: Any?, work: () -> T): T? {
    if (games < MANY) return remember(*from) { work() }
    val all = from.asList()
    val answer by produceState(remember { held.of<T>(name, all) ?: held.latest(name) }, name, *from) {
        value = held.of(name, all) ?: withContext(Dispatchers.Default) { work() }.also { held.keep(name, all, it) }
    }
    return answer
}
