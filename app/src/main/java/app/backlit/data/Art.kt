package app.backlit.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.content.res.ResourcesCompat
import app.backlit.R
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pictures for one game, best first. Each list ends in a [MadeArt], which always works, so something is always shown.
 * [covers] are tall and may carry the title. [scenes] are for large areas and carry no logo where there is a choice.
 * [boxes] are for one large tall area: box art at its full size, then the scenes.
 */
data class GameArt(val covers: List<Any>, val scenes: List<Any>, val boxes: List<Any> = scenes, val spot: Spot? = null)

/** True for box art. Every other picture needs the title written on it when it stands alone. */
fun carriesTitle(picture: Any): Boolean = picture is String && (isSteamBox(picture) || "steamgriddb.com" in picture || isWikiBox(picture) || "igdb.com" in picture && "t_cover" in picture)

/** Pictures for something that is not in the library yet. [picture] is an address, or a small square icon. */
fun artOf(title: String, picture: Any?): GameArt {
    val icon = picture as? Bitmap
    val covers = if (icon != null) emptyList() else listOfNotNull(picture, steamHeader(picture))
    return GameArt(covers + MadeArt(title, icon), covers + MadeArt(title, icon, use = MadeArt.Use.SCENE))
}

/**
 * A picture Backlit draws for a game that only has an icon, or nothing.
 *
 * The icon is never stretched. It stands as a tile at its own size in front of a soft field: the game's own [scene] out of
 * focus when a store has one, or else the colours of the icon. Without an icon, the first letter takes its place.
 */
data class MadeArt(val title: String, val icon: Any?, val scene: String? = null, val use: Use = Use.COVER) {
    enum class Use { COVER, SCENE, ROW, WIDE }
}

class MadeArtKeyer : Keyer<MadeArt> {
    override fun key(data: MadeArt, options: Options): String {
        val icon = (data.icon as? Bitmap)?.let { "${System.identityHashCode(it)}-${it.generationId}" } ?: data.icon
        return "made:${data.title}:$icon:${data.scene}:${data.use}"
    }
}

class MadeArtFetcher(private val art: MadeArt, private val options: Options, private val loader: ImageLoader) : Fetcher {
    class Factory : Fetcher.Factory<MadeArt> {
        override fun create(data: MadeArt, options: Options, imageLoader: ImageLoader) = MadeArtFetcher(data, options, imageLoader)
    }

    override suspend fun fetch(): FetchResult {
        val icon = art.icon?.let { it as? Bitmap ?: load(it, 512) }
        val scene = art.scene?.let { load(thumbnail(it), 320) }
        val picture = when (art.use) {
            MadeArt.Use.COVER -> draw(options.context, art.title, icon, scene, 480, 720, .56f, .42f)
            MadeArt.Use.SCENE -> draw(options.context, art.title, icon, scene, 960, 1200, .40f, .34f)
            MadeArt.Use.WIDE -> draw(options.context, art.title, icon, scene, 640, 500, .30f, .42f)
            // At thumbnail size only a large icon can be made out.
            MadeArt.Use.ROW -> draw(options.context, art.title, icon, scene, 180, 256, .78f, .5f)
        }
        return ImageFetchResult(picture.asImage(), isSampled = false, DataSource.MEMORY)
    }

    private suspend fun load(from: Any, size: Int): Bitmap? =
        (loader.execute(ImageRequest.Builder(options.context).data(from).size(size).allowHardware(false).build()) as? SuccessResult)?.image?.toBitmap()
}

/** Never brighter than this, so an icon stands out from its field and white text can be read over it. */
private const val FIELD_LIGHT = .16

/** [share] is the icon's part of the width and [at] how far down its middle sits. */
private fun draw(context: Context, title: String, icon: Bitmap?, scene: Bitmap?, width: Int, height: Int, share: Float, at: Float): Bitmap {
    val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val w = width.toFloat()
    val h = height.toFloat()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val from = scene ?: icon
    if (from != null) {
        canvas.drawBitmap(outOfFocus(from, width, height), 0f, 0f, paint)
    } else {
        val (first, second) = huesOf(title)
        paint.shader = LinearGradient(w, 0f, 0f, h, within(first, 0.0, FIELD_LIGHT), within(second, 0.0, FIELD_LIGHT / 3), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
    }
    // One lamp above, as on every pane in the app.
    paint.shader = RadialGradient(w * .5f, 0f, w, Color.argb(46, 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, w, h, paint)
    paint.shader = null

    if (icon == null) {
        val letter = title.trim().take(1).uppercase()
        paint.typeface = ResourcesCompat.getFont(context, R.font.anton)
        paint.textAlign = Paint.Align.CENTER
        // A wide one is cut at the top and fades at the foot.
        paint.textSize = if (w > h) h * .36f else min(w * .78f, h * .52f)
        paint.color = Color.argb(150, 255, 255, 255)
        val bounds = android.graphics.Rect().also { paint.getTextBounds(letter, 0, letter.length, it) }
        canvas.drawText(letter, w / 2, h * at - bounds.exactCenterY(), paint)
        return out
    }
    val side = w * share
    val tile = RectF((w - side) / 2, h * at - side / 2, (w + side) / 2, h * at + side / 2)
    val corner = side * .225f
    paint.color = Color.BLACK
    paint.setShadowLayer(side * .14f, 0f, side * .07f, Color.argb(120, 0, 0, 0))
    canvas.drawRoundRect(tile.insetBy(side * .02f), corner, corner, paint)
    paint.clearShadowLayer()

    // An older icon has its own outline. It stands on a pane of glass instead of being cut again.
    val shaped = icon.hasAlpha() && Color.alpha(icon.getPixel(icon.width / 32, icon.height / 32)) < 128
    if (shaped) {
        paint.color = within(average(icon), .02, .07)
        canvas.drawRoundRect(tile, corner, corner, paint)
        canvas.drawBitmap(icon, null, tile.insetBy(side * .13f), paint)
    } else {
        paint.shader = BitmapShader(icon, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setScale(side / icon.width, side / icon.height); postTranslate(tile.left, tile.top) })
        }
        canvas.drawRoundRect(tile, corner, corner, paint)
        paint.shader = null
    }
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = side * .012f
    paint.shader = LinearGradient(0f, tile.top, 0f, tile.top + corner * 1.6f, Color.argb(150, 255, 255, 255), Color.argb(36, 255, 255, 255), Shader.TileMode.CLAMP)
    canvas.drawRoundRect(tile.insetBy(paint.strokeWidth / 2), corner, corner, paint)
    return out
}

private fun RectF.insetBy(by: Float) = RectF(left + by, top + by, right - by, bottom - by)

fun average(bitmap: Bitmap): Int = Bitmap.createScaledBitmap(bitmap, 1, 1, true).getPixel(0, 0)

/** Fills the size with the middle of a picture, far out of focus. Shrinking and growing in steps works on every Android version. */
private fun outOfFocus(from: Bitmap, width: Int, height: Int): Bitmap {
    var w = 8
    var h = (8f * height / width).roundToInt()
    var now = Bitmap.createBitmap(w * 4, h * 4, Bitmap.Config.ARGB_8888)
    val scale = max(now.width / from.width.toFloat(), now.height / from.height.toFloat())
    Canvas(now).apply {
        drawColor(average(from) or (255 shl 24))
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.35f) }) }
        val place = Matrix().apply { setScale(scale, scale); postTranslate((now.width - from.width * scale) / 2, (now.height - from.height * scale) / 2) }
        drawBitmap(from, place, paint)
    }
    now = Bitmap.createScaledBitmap(now, w * 2, h * 2, true)
    now = Bitmap.createScaledBitmap(now, w, h, true)
    val pixels = IntArray(w * h)
    now.getPixels(pixels, 0, w, 0, 0, w, h)
    for (i in pixels.indices) pixels[i] = within(pixels[i], .012, FIELD_LIGHT)
    now = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    while (w * 2 < width) {
        w *= 2; h *= 2
        now = Bitmap.createScaledBitmap(now, w, h, true)
    }
    return Bitmap.createScaledBitmap(now, width, height, true)
}
