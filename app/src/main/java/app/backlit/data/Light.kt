package app.backlit.data

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** The colours a cover gives the app: two for the light behind the glass and one for accents. Plain ARGB, not yet safe to read on. */
data class Hues(val first: Int, val second: Int, val accent: Int) {
    /** Also when a game lends it an accent. */
    val slate get() = first == Slate.first && second == Slate.second

    companion object {
        /** Before there is a game: tungsten light in a teal room. */
        val House = Hues(0xFF17606F.toInt(), 0xFF6A3A14.toInt(), 0xFFFFA252.toInt())

        /** For black and white covers, which have no colour to give. */
        val Plain = Hues(0xFF4B4D54.toInt(), 0xFF3F3A36.toInt(), 0xFFE9DCC6.toInt())

        /** No colour at all: black in the dark theme, white in the light one. It has tokens of its own. */
        val Slate = Hues(0xFF282D35.toInt(), 0xFF1F2329.toInt(), 0xFFF4F5F7.toInt())
    }
}

private const val BINS = 24

/** Reads the hues out of a small copy of a cover. */
fun huesOf(pixels: IntArray): Hues {
    class Bin { var weight = 0.0; var r = 0.0; var g = 0.0; var b = 0.0 }
    val body = Array(BINS) { Bin() }
    val vivid = Array(BINS) { Bin() }
    fun Array<Bin>.add(hue: Double, weight: Double, color: Int) = with(this[(hue / 360 * BINS).toInt() % BINS]) {
        this.weight += weight; r += red(color) * weight; g += green(color) * weight; b += blue(color) * weight
    }
    for (pixel in pixels) {
        if (pixel ushr 24 < 128) continue
        val (hue, saturation, value) = hsv(pixel)
        if (saturation < .12 || value < .08) continue
        // By area, so a wide night sky outweighs a small bright planet. Only near black counts for less.
        body.add(hue, saturation * min(1.0, value / .25), pixel)
        if (saturation > .35 && value > .5) vivid.add(hue, saturation * saturation * value, pixel)
    }
    if (pixels.isEmpty() || body.sumOf { it.weight } / pixels.size < .03) return Hues.Plain

    fun Bin.color() = rgb((r / weight).toInt(), (g / weight).toInt(), (b / weight).toInt())
    fun apart(a: Int, b: Int) = min(Math.floorMod(a - b, BINS), Math.floorMod(b - a, BINS))
    val first = body.indices.maxBy { body[it].weight }
    val second = body.indices.filter { apart(it, first) >= 3 }.maxBy { body[it].weight }
    val a = body[first].color()
    val b = if (body[second].weight > body[first].weight * .06) body[second].color() else turned(a, 28.0)

    // An accent that differs from the light around it is easier to find, as long as the cover really has one.
    val best = vivid.indices.maxBy { vivid[it].weight }
    val other = vivid.indices.filter { apart(it, first) >= 3 }.maxBy { vivid[it].weight }
    val accent = when {
        vivid[best].weight == 0.0 -> a
        apart(best, first) < 3 && vivid[other].weight > vivid[best].weight * .3 -> vivid[other].color()
        else -> vivid[best].color()
    }
    return Hues(a, b, accent)
}

/** A steady pair of colours for a game with no picture at all, so each one still looks like itself. */
fun huesOf(title: String): Pair<Int, Int> {
    val hue = Math.floorMod(plain(title).hashCode() * 47, 360).toDouble()
    return fromHsv(hue, .62, .50) to fromHsv((hue + 48) % 360, .66, .34)
}

// Colour arithmetic, kept free of Android so it can be tested on its own.

fun red(c: Int) = c shr 16 and 255
fun green(c: Int) = c shr 8 and 255
fun blue(c: Int) = c and 255
fun rgb(r: Int, g: Int, b: Int) = (255 shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

fun linear(channel: Int): Double {
    val v = channel / 255.0
    return if (v <= .04045) v / 12.92 else ((v + .055) / 1.055).pow(2.4)
}

private fun encoded(v: Double): Int = ((if (v <= .0031308) v * 12.92 else 1.055 * v.pow(1 / 2.4) - .055) * 255).roundToInt().coerceIn(0, 255)

/** Moves a colour's brightness into a range and keeps its hue. Dimming scales it, and lifting mixes in white. */
fun within(color: Int, lowest: Double, highest: Double): Int {
    var r = linear(red(color))
    var g = linear(green(color))
    var b = linear(blue(color))
    val light = .2126 * r + .7152 * g + .0722 * b
    if (light > highest) {
        val k = highest / light
        r *= k; g *= k; b *= k
    } else if (light < lowest) {
        // First as bright as the hue goes by itself, then paler.
        val top = max(r, max(g, b))
        val k = if (top == 0.0) 0.0 else min(1 / top, lowest / light)
        r *= k; g *= k; b *= k
        val now = light * k
        if (now < lowest) {
            val w = (lowest - now) / (1 - now)
            r += (1 - r) * w; g += (1 - g) * w; b += (1 - b) * w
        }
    }
    return rgb(encoded(r), encoded(g), encoded(b))
}

/** [amount] of [other] stirred into a colour. */
fun mixed(color: Int, other: Int, amount: Double): Int {
    fun part(a: Int, b: Int) = (a + (b - a) * amount).roundToInt()
    return rgb(part(red(color), red(other)), part(green(color), green(other)), part(blue(color), blue(other)))
}

private fun hsv(c: Int): Triple<Double, Double, Double> {
    val r = red(c) / 255.0; val g = green(c) / 255.0; val b = blue(c) / 255.0
    val top = max(r, max(g, b)); val spread = top - min(r, min(g, b))
    val hue = when {
        spread == 0.0 -> 0.0
        top == r -> 60 * ((g - b) / spread)
        top == g -> 60 * ((b - r) / spread + 2)
        else -> 60 * ((r - g) / spread + 4)
    }
    return Triple((hue + 360) % 360, if (top == 0.0) 0.0 else spread / top, top)
}

private fun fromHsv(hue: Double, saturation: Double, value: Double): Int {
    fun channel(n: Int): Int {
        val k = (n + hue / 60) % 6
        return ((value - value * saturation * max(0.0, min(k, min(4 - k, 1.0)))) * 255).toInt()
    }
    return rgb(channel(5), channel(3), channel(1))
}

private fun turned(color: Int, by: Double) = hsv(color).let { (h, s, v) -> fromHsv((h + by) % 360, s, v) }
