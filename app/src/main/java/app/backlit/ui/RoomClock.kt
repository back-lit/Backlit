package app.backlit.ui

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/**
 * The time in the moving room, one for the whole app. It stands still while a page scrolls, so the phone has only the page to draw, and after
 * a minute without a touch, to save the battery. It slows down and picks up again softly, and goes on where it was.
 */
class RoomClock(private val now: () -> Long = System::nanoTime) : NestedScrollConnection {
    var time by mutableLongStateOf(STILL)
        private set

    @Volatile private var touched = now()
    @Volatile private var scrolled = Long.MIN_VALUE
    private val woken = Channel<Unit>(Channel.CONFLATED)
    private var speed = 0f

    private val touches = MutableStateFlow(0L)

    fun touch() { touched = now(); woken.trySend(Unit); touches.value = touched }

    /** How long until the room comes to rest, in milliseconds. */
    internal val left get() = ((touched + REST - now()) / 1_000_000).coerceAtLeast(0) + 1
    /** Waits for the next touch. */
    internal suspend fun woken() { touches.first { !resting } }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (consumed != Offset.Zero) { scrolled = now(); touched = scrolled }
        return Offset.Zero
    }

    internal val scrolling get() = scrolled != Long.MIN_VALUE && now() - scrolled < PAUSE
    internal val resting get() = now() - touched > REST

    /** Moves the time on by one picture that is [passed] later than the last. False once the room has come to rest. */
    internal fun step(passed: Long): Boolean {
        val part = passed.coerceIn(0, 100_000_000L)
        speed = if (scrolling) 0f else if (resting) speed - part / 1.5e9f else speed + part / .8e9f
        speed = speed.coerceIn(0f, 1f)
        if (speed > 0f) time += (part * speed).toLong()
        return speed > 0f || !resting && !scrolling
    }

    suspend fun run() {
        var last = 0L
        while (true) {
            withInfiniteAnimationFrameNanos { at -> val went = step(if (last == 0L) 0L else at - last); last = if (went) at else 0L }
            if (last != 0L) delay(BETWEEN)
            else if (scrolling) delay(100)
            else if (resting) { while (woken.tryReceive().isSuccess) Unit; if (resting) woken.receive() }
        }
    }

    internal companion object {
        /** The time in a picture of the room that does not move. */
        const val STILL = 12_000_000_000L
        const val PAUSE = 180_000_000L
        const val REST = 60_000_000_000L
        /** A little under two frames of most screens, which comes to thirty pictures a second. */
        const val BETWEEN = 27L
    }
}

val LocalRoomClock = staticCompositionLocalOf<RoomClock?> { null }
