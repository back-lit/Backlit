package app.backlit.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import app.backlit.data.Hues
import app.backlit.data.blue
import app.backlit.data.green
import app.backlit.data.linear
import app.backlit.data.mixed
import app.backlit.data.red
import app.backlit.data.within
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** The colours of the light in a room: blue at the hem of a curtain and violet where it thins out above, or those a cover puts in their place. */
val AuroraColors = listOf(0xFF3E74E8, 0xFF8F84F7, 0xFF4C9CF2, 0xFFA9B4FB, 0xFF5B55D6).map { it.toInt() }

/** A cover's own colours, each as bright as its place in the curtains asks for. */
fun auroraOf(hues: Hues): List<Int> = listOf(
    alike(hues.first, .20), alike(mixed(hues.second, WHITE, .25), .30), alike(hues.accent, .38), alike(mixed(hues.accent, WHITE, .4), .50), alike(hues.first, .14),
)

private const val WHITE = -1
private fun alike(color: Int, light: Double) = within(color, light, light)

/** What the light of a page is, and what it was on the page before. The colour runs from one to the other, outward from where the screen was touched. */
class Turning(first: Smoke) {
    private var from by mutableStateOf(first)
    var to by mutableStateOf(first)
        private set
    private val along = Animatable(1f)
    /** Where the new colour comes from, in parts of the width. Null when it comes from everywhere at once. */
    internal var source by mutableStateOf<Offset?>(null)
        private set

    val before get() = from
    /** From 0, the light it was, to 1, the light it will be. */
    val part get() = along.value

    /** The light halfway, for a room that turns as a whole. */
    fun now(): Smoke = along.value.let { t -> if (t >= 1f) to else if (t <= 0f) from else between(from, to, t) }

    suspend fun turn(next: Smoke, at: Offset?) {
        if (next.lights == to.lights) { if (next != to) { to = next; if (along.value >= 1f) from = next }; return }
        // Daylight and night have nothing in common to pass through.
        from = if (next.dark == to.dark) now() else next
        to = next
        source = at
        along.snapTo(0f)
        along.animateTo(1f, spring(1f, FLOW))
        from = next
    }

    private companion object { const val FLOW = 40f }
}

private val Smoke.lights get() = listOf(ground, dark, aurora)

private fun between(a: Smoke, b: Smoke, t: Float) = b.copy(
    ground = lerp(a.ground, b.ground, t),
    aurora = List(b.aurora.size) { lerp(Color(a.aurora[it]), Color(b.aurora[it]), t).toArgb() },
)

/** The light on the page that was seen last, and the last touch, in pixels. One for the whole app. */
class LastLight { var light: Smoke? = null; var touch: Offset? = null; var wide = 0f }
val LocalLastLight = staticCompositionLocalOf<LastLight?> { null }

/** The light of this page, which begins as the light of the page before it. */
@Composable
fun rememberTurning(c: Smoke): Turning {
    val seen = LocalLastLight.current
    val light = remember { Turning(seen?.light?.takeIf { it.dark == c.dark } ?: c) }
    LaunchedEffect(c) { seen?.light = c; light.turn(c, seen?.touch?.takeIf { seen.wide > 0f }?.let { it / seen.wide }) }
    return light
}

// The aurora itself.

/**
 * One curtain. [hang] is where its hem hangs, in parts of the height, [reach] how far its light goes up from there, [folds] how many
 * folds fit in the width, [drift] how many of them pass in a second, and [near] how far it moves with the phone.
 */
private class Curtain(
    val hang: Float, val reach: Float, val folds: Float, val drift: Float, val lean: Float, val near: Float, val strength: Float,
    /** Makes the folds of this one its own. */
    val salt: Int,
    /** Places in the list of colours. */
    val hem: Int, val top: Int,
)

private val curtains = listOf(
    Curtain(.74f, .46f, 3.6f, .042f, .34f, .012f, .70f, 3, 4, 1),
    Curtain(.47f, .42f, 5.2f, -.056f, .24f, .022f, .95f, 17, 0, 1),
    Curtain(.22f, .34f, 6.8f, .074f, .16f, .034f, .95f, 29, 2, 3),
)

private const val FINE = 240
private val light = FloatArray(256) { linear(it).toFloat() }

/** As bright as it may get behind text in the dark theme, and as dark as it may get in the light one. */
private const val MOST = .092
private const val LEAST = .56

/**
 * An aurora as it hangs in the sky: three curtains of light, one behind the other. The hem of each is a slow wave and its sharpest line,
 * the light above it thins out upward, and soft folds wander along it.
 */
internal class Curtains {
    private val hems = FloatArray(FINE); private val rays = FloatArray(FINE)
    private var r = FloatArray(0); private var g = FloatArray(0); private var b = FloatArray(0)

    fun fill(into: IntArray, wide: Int, high: Int, seconds: Double, tilt: Offset, turning: Turning) {
        val n = wide * high
        if (r.size != n) { r = FloatArray(n); g = FloatArray(n); b = FloatArray(n) }
        val c = turning.now(); val dark = c.dark; val tall = high.toFloat() / wide
        val ground = c.ground.toArgb(); val gr = red(ground); val gg = green(ground); val gb = blue(ground)
        r.fill(gr.toFloat()); g.fill(gg.toFloat()); b.fill(gb.toFloat())
        val before = turning.before.aurora; val after = turning.to.aurora; val part = turning.part
        val at = turning.source ?: Offset(.5f, tall / 2)
        val far = hypot(maxOf(at.x, 1 - at.x), maxOf(at.y, tall - at.y)) + EDGE
        // A phone held sideways or a tablet shows the same folds, only more of them.
        val spread = (1f / tall * 2f).coerceIn(1f, 2.4f)

        for (one in curtains) {
            for (i in 0 until FINE) {
                val u = (i / (FINE - 1f) * 2f - .5f) * spread
                hems[i] = tall * (one.hang + .075f * wave(u * .62 + seconds / 44 + one.salt * .31) + .035f * wave(u * 1.7 - seconds / 26 + one.salt * .17))
                val along = u * one.folds + seconds * one.drift + .7 * wave(u * .8 - seconds / 33 + one.salt * .23)
                val fold = noise(along.toFloat(), one.salt); val fine = noise(along.toFloat() * 2.7f + 9f, one.salt + 5)
                rays[i] = .05f + .95f * ease((.70f * fold + .30f * fine - .22f) / .56f)
            }
            val reach = one.reach * tall
            // Looked up once for a curtain. For every dot, that was most of the work.
            val hem = after[one.hem]; val top = after[one.top]; val hemWas = before[one.hem]; val topWas = before[one.top]
            val hr = red(hem).toFloat(); val hg = green(hem).toFloat(); val hb = blue(hem).toFloat()
            val dr = red(top) - hr; val dg = green(top) - hg; val db = blue(top) - hb
            val wr = red(hemWas).toFloat(); val wg = green(hemWas).toFloat(); val wb = blue(hemWas).toFloat()
            val vr = red(topWas) - wr; val vg = green(topWas) - wg; val vb = blue(topWas) - wb
            for (y in 0 until high) for (x in 0 until wide) {
                val px = (x + .5f) / wide + tilt.x * one.near; val py = (y + .5f) / wide
                val u = ((px + (py / tall - .5f) * one.lean + .5f) / 2f).coerceIn(0f, 1f) * (FINE - 1)
                val k = u.toInt().coerceAtMost(FINE - 2); val f = u - k
                val up = hems[k] + (hems[k + 1] - hems[k]) * f - py
                val ray = rays[k] + (rays[k + 1] - rays[k]) * f
                val glow = if (up >= 0f) exp(-up / reach * 1.9f) else exp(-(up / (.085f * tall)).let { it * it })
                // Toward the left it gives way, where the headings stand.
                val much = (glow * ray * one.strength * (.30f + .70f * ease(px * 1.25f))).coerceIn(0f, 1f)
                if (much < .004f) continue
                val i = y * wide + x
                val height = (up / reach * 1.1f).coerceIn(0f, 1f)
                val mix = if (part >= 1f) 1f else ease((part * far - hypot(px - at.x, py - at.y)) / EDGE + 1f)
                var cr = hr + dr * height; var cg = hg + dg * height; var cb = hb + db * height
                if (mix < 1f) { cr = (wr + vr * height) * (1 - mix) + cr * mix; cg = (wg + vg * height) * (1 - mix) + cg * mix; cb = (wb + vb * height) * (1 - mix) + cb * mix }
                val m = much * if (dark) NIGHT else DAY
                r[i] += (cr - r[i]) * m; g[i] += (cg - g[i]) * m; b[i] += (cb - b[i]) * m
            }
        }
        for (i in 0 until n) {
            val color = (255 shl 24) or (r[i].roundToInt().coerceIn(0, 255) shl 16) or (g[i].roundToInt().coerceIn(0, 255) shl 8) or b[i].roundToInt().coerceIn(0, 255)
            val bright = .2126f * light[red(color)] + .7152f * light[green(color)] + .0722f * light[blue(color)]
            into[i] = if (dark && bright > MOST) within(color, 0.0, MOST) else if (!dark && bright < LEAST) within(color, LEAST, 1.0) else color
        }
    }

    /** How soft the edge of a new colour is as it spreads, and how much of the light is seen by night and by day. */
    private companion object { const val EDGE = .5f; const val NIGHT = .52f; const val DAY = .62f }
}

private fun wave(turns: Double) = sin(turns * 2 * PI).toFloat()
private fun ease(at: Float) = at.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

/** A smooth line through numbers that chance gave. */
private fun noise(at: Float, salt: Int): Float {
    val i = floor(at).toInt(); val a = lot(i, salt); val b = lot(i + 1, salt)
    return a + (b - a) * ease(at - i)
}

private fun lot(i: Int, salt: Int): Float {
    var h = i * 374_761_393 + salt * 668_265_263
    h = (h xor (h ushr 13)) * 1_274_126_177
    return ((h xor (h ushr 16)) and 0xFFFFFF) / 16_777_216f
}
