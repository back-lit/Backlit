package app.backlit.ui

import android.animation.ValueAnimator
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/**
 * How far the phone is tilted from the way it is usually held, -1 to 1 each way. Null when nothing may move.
 * Read it only while drawing, so a tilt redraws the background and lays nothing out again.
 */
val LocalTilt = staticCompositionLocalOf<State<Offset>?> { null }

/** Lets the background follow the phone, unless it is turned off here or Android has animations off. */
@Composable
fun Moving(on: Boolean, clock: RoomClock, content: @Composable () -> Unit) {
    val shift = remember { mutableStateOf(Offset.Zero) }
    val context = LocalContext.current
    val view = LocalView.current
    // The sensor costs battery, so it sleeps and wakes with the room.
    var awake by remember { mutableStateOf(true) }
    if (on) LaunchedEffect(clock) { while (true) { if (clock.resting) { awake = false; clock.woken(); awake = true } else delay(clock.left) } }
    LifecycleResumeEffect(on, awake) {
        val sensors = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = if (on && awake && ValueAnimator.areAnimatorsEnabled()) sensors.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) else null
        val tilt = Tilt()
        val listener = object : SensorEventListener {
            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
            override fun onSensorChanged(event: SensorEvent) {
                val (x, y, z) = event.values
                val to = when (view.display?.rotation) {
                    Surface.ROTATION_90 -> tilt.read(-y, x, z)
                    Surface.ROTATION_180 -> tilt.read(-x, -y, z)
                    Surface.ROTATION_270 -> tilt.read(y, -x, z)
                    else -> tilt.read(x, y, z)
                }
                // A phone lying still draws nothing.
                if ((to - shift.value).getDistance() > .006f) shift.value = to
            }
        }
        if (sensor != null) sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onPauseOrDispose { sensors.unregisterListener(listener); if (awake) shift.value = Offset.Zero }
    }
    CompositionLocalProvider(LocalTilt provides if (on && ValueAnimator.areAnimatorsEnabled()) shift else null, content = content)
}

/** Turns gravity into a tilt. The resting position follows the hand, so any way of holding the phone becomes the middle. */
class Tilt {
    private var now: Offset? = null
    private var rest = Offset.Zero

    fun read(x: Float, y: Float, z: Float): Offset {
        val seen = Offset(atan2(x, hypot(y, z)), atan2(y, z))
        val last = now
        if (last == null) { now = seen; rest = seen; return Offset.Zero }
        // Past upside down the angle jumps a full turn. Start again from there.
        if (abs(seen.y - last.y) > PI) { now = seen; rest = seen; return Offset.Zero }
        val next = last + (seen - last) * .12f
        now = next
        rest += (next - rest) * .008f
        val by = (next - rest) / FULL
        return Offset(by.x.coerceIn(-1f, 1f), by.y.coerceIn(-1f, 1f))
    }

    private companion object { const val FULL = .4f } // About 23 degrees.
}

/** A picture behind glass: a touch larger than its frame, so it can shift without showing an edge. The frame must clip it. */
@Composable
fun Modifier.drifts(): Modifier {
    val tilt = LocalTilt.current ?: return this
    return graphicsLayer {
        scaleX = OVERSIZE; scaleY = OVERSIZE
        // Never further than the part that hangs over.
        val reach = 8.dp.toPx()
        translationX = (tilt.value.x * reach).coerceIn(-size.width * (OVERSIZE - 1) / 2, size.width * (OVERSIZE - 1) / 2)
        translationY = (tilt.value.y * reach).coerceIn(-size.height * (OVERSIZE - 1) / 2, size.height * (OVERSIZE - 1) / 2)
    }
}

const val OVERSIZE = 1.05f
