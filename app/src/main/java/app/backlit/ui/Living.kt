package app.backlit.ui

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import app.backlit.data.RoomChoice
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.flow.map

/** What the light in the room is made of. */
val LocalRoom = staticCompositionLocalOf { RoomChoice.AURORA }

private const val WIDE = 72

/** Android also turns animations off to save the battery. */
internal fun moving() = ValueAnimator.areAnimatorsEnabled()

/**
 * A room that keeps moving, in the light of the game on view.
 *
 * Nothing in it is ever brighter than the two lights or darker than the ground between them, so text stays readable over all
 * of it. The aurora has limits of its own for that. Everything is worked out from the time alone: every page shows the same room, and nothing has to be kept.
 */
private interface Living {
    fun DrawScope.draw(seconds: Double, tilt: Offset, light: Turning)
}

@Composable
fun LivingGlow(light: Turning, room: RoomChoice) {
    val shared = LocalRoomClock.current
    // Something shown by itself, such as a picture in a test, has a time of its own.
    val clock = shared ?: remember { RoomClock() }
    if (shared == null) LaunchedEffect(Unit) { if (moving()) clock.run() }
    val tilt = LocalTilt.current
    val living = remember(room) {
        when (room) {
            RoomChoice.LAVA -> Lava()
            RoomChoice.DUST -> Dust()
            else -> Aurora()
        }
    }
    // The tilt comes along with the next picture. By itself it draws none, or a phone in the hand would never rest.
    Box(Modifier.fillMaxSize().drawBehind {
        if (size.width > 0f && size.height > 0f) with(living) { draw(clock.time / 1e9, Snapshot.withoutReadObservation { tilt?.value } ?: Offset.Zero, light) }
    })
}

private val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)

/** A picture worked out small and drawn large, which softens it and costs little. */
private abstract class Field : Living {
    // The last picture may still be on its way to the screen, so the next is drawn on another.
    private var pictures = emptyList<Bitmap>()
    protected var pixels = IntArray(0)
    private var turn = 0

    /** Fills in [pixels], [WIDE] across. */
    abstract fun fill(high: Int, seconds: Double, tilt: Offset, light: Turning)

    override fun DrawScope.draw(seconds: Double, tilt: Offset, light: Turning) {
        val high = (WIDE * size.height / size.width).toInt().coerceIn(8, WIDE * 4)
        if (pixels.size != WIDE * high) {
            pixels = IntArray(WIDE * high)
            pictures = List(2) { Bitmap.createBitmap(WIDE, high, Bitmap.Config.ARGB_8888) }
        }
        fill(high, seconds, tilt, light)
        turn = 1 - turn
        val picture = pictures[turn].also { it.setPixels(pixels, 0, WIDE, 0, 0, WIDE, high) }
        drawIntoCanvas { it.nativeCanvas.drawBitmap(picture, null, RectF(0f, 0f, size.width, size.height), smooth) }
    }
}

/** A field between the ground and the two lights. */
private abstract class Shaded : Field() {
    private var of: Smoke? = null
    private var shades = IntArray(0)

    override fun fill(high: Int, seconds: Double, tilt: Offset, light: Turning) {
        val c = light.now()
        if (c != of) { of = c; shades = shadesOf(c) }
        fill(high, seconds, tilt)
    }

    abstract fun fill(high: Int, seconds: Double, tilt: Offset)

    /** [light] goes from the ground to a light, and [mix] from the left one to the right one. */
    protected fun shade(light: Float, mix: Float) =
        shades[(light.coerceIn(0f, 1f) * (LIGHTS - 1) + .5f).toInt() * MIXES + (mix.coerceIn(0f, 1f) * (MIXES - 1) + .5f).toInt()]
}

private const val LIGHTS = 64
private const val MIXES = 33

/** Every shade a moving room can show: from the ground up to its lights, and from the left light to the right one. */
internal fun shadesOf(c: Smoke) = IntArray(LIGHTS * MIXES) { i ->
    lerp(c.ground, lerp(c.lampB, c.lampA, (i % MIXES) / (MIXES - 1f)), (i / MIXES) / (LIGHTS - 1f)).toArgb()
}

private fun step(from: Float, to: Float, at: Float): Float {
    val t = ((at - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

/** A number from 0 to 1 that is always the same for the same [i] and [salt]. */
private fun chance(i: Int, salt: Int): Float {
    var h = i * 374_761_393 + salt * 668_265_263
    h = (h xor (h ushr 13)) * 1_274_126_177
    return ((h xor (h ushr 16)) and 0xFFFFFF) / 16_777_216f
}

/** One lump of wax. Sizes and places are in parts of the screen's width and height, and [turn] is the seconds it takes to rise and sink again. */
private class Wax(val size: Float, val x: Float, val sway: Float, val turn: Float, val start: Float, val warm: Boolean)

private val lamp = listOf(
    Wax(.27f, .24f, .10f, 47f, .05f, false),
    Wax(.21f, .74f, .12f, 38f, .42f, true),
    Wax(.16f, .48f, .16f, 29f, .70f, true),
    Wax(.23f, .84f, .08f, 53f, .81f, false),
    Wax(.13f, .16f, .10f, 33f, .55f, true),
    Wax(.18f, .56f, .14f, 43f, .22f, false),
)

/** Wax that rises, sinks and runs together. */
private class Lava : Shaded() {
    override fun fill(high: Int, seconds: Double, tilt: Offset) {
        val n = lamp.size
        val xs = FloatArray(n); val ys = FloatArray(n); val squash = FloatArray(n)
        lamp.forEachIndexed { i, w ->
            val way = (seconds / w.turn + w.start) * 2 * PI
            xs[i] = (w.x + w.sway * sin(way * .5).toFloat() + tilt.x * w.size * .5f) * WIDE
            // It lingers at the top and bottom, where it cools and warms.
            val rise = sin(way).toFloat()
            // Wax on its way is drawn out, and round again once it rests.
            squash[i] = 1f - .32f * (1f - rise * rise)
            ys[i] = (.5f + .56f * rise * (1.25f - .25f * rise * rise) + tilt.y * w.size * .25f) * high
        }
        for (y in 0 until high) for (x in 0 until WIDE) {
            var warm = 0f; var cool = 0f
            for (i in 0 until n) {
                val dx = x + .5f - xs[i]; val dy = (y + .5f - ys[i]) * squash[i]
                val reach = lamp[i].size * WIDE
                val pull = reach * reach / (dx * dx + dy * dy + 1f)
                // Squared, so wax joins only when it nearly touches.
                if (lamp[i].warm) warm += pull * pull else cool += pull * pull
            }
            val all = warm + cool
            pixels[y * WIDE + x] = shade(.30f * step(.04f, .75f, all) + .70f * step(.70f, 1.45f, all), if (all <= 0f) 0f else warm / all)
        }
    }
}

private class Aurora : Field() {
    private val sky = Curtains()
    override fun fill(high: Int, seconds: Double, tilt: Offset, light: Turning) = sky.fill(pixels, WIDE, high, seconds, tilt, light)
}

/** How much of the projector's beam falls on a place. Both are parts of the width, so the beam keeps its shape. */
private fun beam(x: Float, y: Float, lean: Float): Float {
    val dx = 1.08f - x; val dy = y + .10f
    val off = abs(atan2(dy, dx) - .98f - lean)
    return (1f - step(.10f, .40f, off)) * (1.12f - .30f * hypot(dx, dy)).coerceIn(0f, 1f)
}

/** Dust that drifts through the beam of a projector, and only shows where the light falls on it. */
private class Dust : Living {
    private val beam = object : Shaded() {
        override fun fill(high: Int, seconds: Double, tilt: Offset) {
            val flicker = 1f + .05f * sin(seconds * 1.9).toFloat() * sin(seconds * .73).toFloat()
            for (y in 0 until high) for (x in 0 until WIDE) {
                val across = (x + .5f) / WIDE; val down = (y + .5f) / WIDE
                // Never full, so the dust in it is brighter than the beam.
                pixels[y * WIDE + x] = shade(.50f * flicker * beam(across, down, tilt.x * .05f) + .10f * step(1.6f, 0f, hypot(across, down - .9f)), across)
            }
        }
    }
    private var of: Smoke? = null
    private var specks = emptyList<Bitmap>()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    override fun DrawScope.draw(seconds: Double, tilt: Offset, light: Turning) {
        val c = light.now()
        if (c != of) { of = c; specks = listOf(c.lampB, c.lampA).map { speck(it) } }
        with(beam) { draw(seconds, tilt, light) }
        val tall = size.height / size.width
        drawIntoCanvas { canvas ->
            repeat(130) { i ->
                // A near speck is larger and moves further.
                val near = chance(i, 1)
                val sway = sin(seconds / (9 + 8 * chance(i, 2)) + i) * .035 + sin(seconds / 23 + i * 2.0) * .05
                val x = wrap(chance(i, 3) - seconds * (.002 + .004 * near) + sway + tilt.x * .05 * near, 1.0)
                val y = wrap(chance(i, 4) * tall + seconds * (.0035 + .006 * near) * (if (i % 4 == 0) -1 else 1) + tilt.y * .05 * near, tall.toDouble())
                val lit = beam(x, y, tilt.x * .05f) * (.55f + .45f * sin(seconds / (1.6 + 2 * chance(i, 5)) + i * 1.7).toFloat())
                if (lit > .04f) {
                    val r = (1.1f + 2.4f * near * near).dp.toPx()
                    paint.alpha = (255 * (lit * 1.5f).coerceAtMost(1f)).toInt()
                    canvas.nativeCanvas.drawBitmap(specks[if (chance(i, 6) < x) 1 else 0], null, RectF(x * size.width - r, y * size.width - r, x * size.width + r, y * size.width + r), paint)
                }
            }
        }
    }

    private fun wrap(at: Double, around: Double) = (at - floor(at / around) * around).toFloat()

    private fun speck(color: Color) = sprite(16, 16) { x, y -> color to step(1f, .45f, hypot(x, y)) }
}

/** A small picture, given a colour and how much of it at each place from -1 to 1. */
private fun sprite(wide: Int, high: Int, at: (Float, Float) -> Pair<Color, Float>) = Bitmap.createBitmap(
    IntArray(wide * high) { i ->
        val (color, much) = at((i % wide + .5f) / wide * 2 - 1, (i / wide + .5f) / high * 2 - 1)
        color.copy(alpha = much.coerceIn(0f, 1f)).toArgb()
    },
    wide, high, Bitmap.Config.ARGB_8888,
)
