package app.backlit.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/** Knows when the screen was touched last. After a minute without a touch nothing follows the phone any more, to save the battery. */
class RoomClock(private val now: () -> Long = System::nanoTime) : NestedScrollConnection {
    @Volatile private var touched = now()
    private val touches = MutableStateFlow(0L)

    fun touch() { touched = now(); touches.value = touched }

    /** How long until the room comes to rest, in milliseconds. */
    internal val left get() = ((touched + REST - now()) / 1_000_000).coerceAtLeast(0) + 1
    /** Waits for the next touch. */
    internal suspend fun woken() { touches.first { !resting } }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (consumed != Offset.Zero) touched = now()
        return Offset.Zero
    }

    internal val resting get() = now() - touched > REST

    internal companion object { const val REST = 60_000_000_000L }
}
