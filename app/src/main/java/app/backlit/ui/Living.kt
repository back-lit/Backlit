package app.backlit.ui

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas

private const val WIDE = 72

/** Android also turns animations off to save the battery. */
internal fun moving() = ValueAnimator.areAnimatorsEnabled()

/** Whether the phone's battery saver is on. The aurora stands still for as long as it is. */
@Composable
internal fun rememberSaving(): Boolean {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    var saving by remember { mutableStateOf(power.isPowerSaveMode) }
    DisposableEffect(context) {
        val heard = object : BroadcastReceiver() { override fun onReceive(context: Context, intent: Intent) { saving = power.isPowerSaveMode } }
        ContextCompat.registerReceiver(context, heard, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        saving = power.isPowerSaveMode
        onDispose { context.unregisterReceiver(heard) }
    }
    return saving
}

private val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)

/** The aurora worked out small and drawn large, which softens it and costs little. */
private class Sky {
    private val curtains = Curtains()
    // The last picture may still be on its way to the screen, so the next is drawn on another.
    private var pictures = emptyList<Bitmap>()
    private var pixels = IntArray(0)
    private var turn = 0

    fun DrawScope.draw(seconds: Double, tilt: Offset, light: Turning) {
        val high = (WIDE * size.height / size.width).toInt().coerceIn(8, WIDE * 4)
        if (pixels.size != WIDE * high) {
            pixels = IntArray(WIDE * high)
            pictures = List(2) { Bitmap.createBitmap(WIDE, high, Bitmap.Config.ARGB_8888) }
        }
        curtains.fill(pixels, WIDE, high, seconds, tilt, light)
        turn = 1 - turn
        show(pictures[turn].also { it.setPixels(pixels, 0, WIDE, 0, 0, WIDE, high) })
    }
}

private fun DrawScope.show(picture: Bitmap) = drawIntoCanvas { it.nativeCanvas.drawBitmap(picture, null, RectF(0f, 0f, size.width, size.height), smooth) }

/** Everything is worked out from the time alone: every page shows the same aurora, and nothing has to be kept. */
@Composable
fun LivingGlow(light: Turning) {
    val shared = LocalRoomClock.current
    // Something shown by itself, such as a picture in a test, has a time of its own.
    val clock = shared ?: remember { RoomClock() }
    if (shared == null) LaunchedEffect(Unit) { if (moving()) clock.run() }
    val tilt = LocalTilt.current
    val sky = remember { Sky() }
    // The tilt comes along with the next picture. By itself it draws none, or a phone in the hand would never rest.
    Box(Modifier.fillMaxSize().drawBehind {
        if (size.width > 0f && size.height > 0f) with(sky) { draw(clock.time / 1e9, Snapshot.withoutReadObservation { tilt?.value } ?: Offset.Zero, light) }
    })
}

/** The aurora held still, for an image that leaves the app. It is kept, as such an image is drawn again with every change on the page. */
fun DrawScope.glow(c: Smoke) {
    if (size.width <= 0f || size.height <= 0f) return
    val high = (WIDE * size.height / size.width).toInt().coerceIn(8, WIDE * 4)
    val picture = still?.takeIf { it.first == c && it.second.height == high }?.second ?: run {
        val pixels = IntArray(WIDE * high)
        Curtains().fill(pixels, WIDE, high, RoomClock.STILL / 1e9, Offset.Zero, Turning(c))
        Bitmap.createBitmap(pixels, WIDE, high, Bitmap.Config.ARGB_8888).also { still = c to it }
    }
    show(picture)
}

private var still: Pair<Smoke, Bitmap>? = null
