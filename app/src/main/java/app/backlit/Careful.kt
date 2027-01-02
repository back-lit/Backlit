package app.backlit

import android.content.BroadcastReceiver
import android.util.Log
import java.io.IOException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** What a phone without room answers when something is to be written. The next time may go well, so it is no reason to close the app. */
internal val Throwable.noRoom: Boolean get() = this is IOException || this is android.database.SQLException

/** For work that nobody waits for. Anything but a write that failed is a mistake in the app, and closes it as ever. */
internal fun careful(told: () -> Unit = {}) = CoroutineExceptionHandler { _, e ->
    if (!e.noRoom) throw e
    Log.w("Backlit", "Not written: ${e.javaClass.name}")
    told()
}

/** The work of a receiver, which Android keeps alive until it is done. */
internal fun BroadcastReceiver.work(block: suspend () -> Unit) {
    val pending: BroadcastReceiver.PendingResult? = goAsync()
    CoroutineScope(Dispatchers.Default + careful()).launch { try { block() } finally { pending?.finish() } }
}
