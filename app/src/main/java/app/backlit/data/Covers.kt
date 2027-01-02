package app.backlit.data

import android.graphics.Matrix
import android.media.ExifInterface
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import java.io.File
import java.io.IOException
import java.io.Writer
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Covers picked from the phone's photos, shrunk and copied so the original can be deleted. */
class Covers(private val context: Context) {
    private val folder get() = File(context.filesDir, "covers").apply { mkdirs() }

    fun file(name: String) = File(folder, File(name).name)

    /** Everything there is to show for a game, best first. */
    fun art(game: Game): GameArt {
        val icon = game.iconFile?.let(::file)
        val own = game.coverFile?.let(::file)
        val covers = listOfNotNull(own ?: game.coverUrl?.ifEmpty { null }, steamHeader(game.coverUrl.takeIf { own == null }))
        // Phone screenshots are tall and full of slogans, so they only ever serve out of focus.
        val shot = game.screenshotUrls.firstOrNull()
        val scenes = if (own != null) listOf(own) else listOfNotNull(
            game.steamAppId?.takeIf { !isToldBySteam(game.wideUrl) }?.let(::steamScene), game.wideUrl, game.coverUrl?.takeIf { "rawg.io" in it }, shot?.takeIf { game.aboutSource != Source.APPLE },
        ).distinct() + covers
        val soft = game.wideUrl ?: shot
        val boxes = if (own != null) emptyList() else game.coverUrl?.takeIf(::carriesTitle)?.let { listOfNotNull(sharpBox(it), it) }.orEmpty()
        val last = MadeArt(game.title, icon, soft, use = MadeArt.Use.SCENE)
        return GameArt(covers + MadeArt(game.title, icon, soft), scenes + last, (boxes + scenes).distinct() + last)
    }

    /** A screenshot has small print in it, so it keeps more than a cover does. */
    suspend fun importPhoto(uri: Uri): String? = import(uri, 1600)

    suspend fun import(uri: Uri, side: Int = MAX_SIDE): String? = withContext(Dispatchers.IO) {
        try {
            val bitmap = decode(uri, side) ?: return@withContext null
            val name = "${UUID.randomUUID()}.jpg"
            file(name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            name
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            null
        } catch (e: RuntimeException) {
            null // The app that has the picture may refuse it in any way it likes.
        }
    }

    /** Downloads an app icon and keeps it. Null when it cannot be fetched. */
    suspend fun iconFrom(url: String): String? {
        val request = ImageRequest.Builder(context).data(url).size(512).allowHardware(false).build()
        val icon = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap() ?: return null
        return withContext(Dispatchers.IO) { saveIcon(icon) }
    }

    fun saveIcon(icon: Bitmap): String {
        val name = "${UUID.randomUUID()}.png"
        file(name).outputStream().use { icon.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return name
    }

    /**
     * Versions before 1.3 saved icons on a flat 600 by 800 tile. This takes the icon back out,
     * or returns null when the file is any other picture.
     */
    fun iconInTile(name: String): Bitmap? {
        val path = file(name).path
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, size)
        if (size.outWidth != 600 || size.outHeight != 800) return null
        val tile = BitmapFactory.decodeFile(path) ?: return null
        val flat = tile.getPixel(8, 8)
        val rim = listOf(8 to 792, 592 to 8, 592 to 792, 300 to 60, 300 to 200, 300 to 600, 300 to 740, 60 to 400, 100 to 400, 500 to 400, 540 to 400)
        val same = rim.all { (x, y) -> tile.getPixel(x, y).let { abs(red(it) - red(flat)) < 8 && abs(green(it) - green(flat)) < 8 && abs(blue(it) - blue(flat)) < 8 } }
        return if (same) Bitmap.createBitmap(tile, 130, 230, 340, 340) else null
    }

    /** Removes covers no game uses. Leaves the last day's alone, as an unsaved form may still hold one. */
    fun prune(used: Set<String>) {
        val old = System.currentTimeMillis() - 86_400_000
        folder.listFiles()?.filter { it.name !in used && it.lastModified() < old }?.forEach { it.delete() }
    }

    fun toBase64(name: String): String? =
        file(name).takeIf { it.exists() }?.let { Base64.encodeToString(it.readBytes(), Base64.NO_WRAP) }

    fun has(name: String) = file(name).exists()

    /** A picture that comes from the user's account under the name it has everywhere. */
    fun keep(name: String, bytes: ByteArray) {
        val fresh = File(folder, "${file(name).name}.new")
        fresh.writeBytes(bytes)
        fresh.renameTo(file(name))
    }

    /** The same, a piece at a time, so that a large picture never stands in memory whole. False when it is gone. */
    fun toBase64(name: String, to: Writer): Boolean {
        val from = file(name).takeIf { it.exists() } ?: return false
        // Whole groups of three bytes fit together without a gap.
        val some = ByteArray(3 * 8_192)
        from.inputStream().use { while (true) {
            var filled = 0
            while (filled < some.size) { val read = it.read(some, filled, some.size - filled); if (read < 0) break; filled += read }
            if (filled == 0) break
            to.write(Base64.encodeToString(some, 0, filled, Base64.NO_WRAP))
        } }
        return true
    }

    fun fromBase64(data: String): String {
        val name = "${UUID.randomUUID()}.jpg"
        file(name).writeBytes(Base64.decode(data, Base64.NO_WRAP))
        return name
    }

    private fun decode(uri: Uri, side: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val scale = side / max(info.size.width, info.size.height).toFloat()
                if (scale < 1) decoder.setTargetSize(
                    (info.size.width * scale).toInt().coerceAtLeast(1),
                    (info.size.height * scale).toInt().coerceAtLeast(1),
                )
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options().apply {
            inSampleSize = (max(bounds.outWidth, bounds.outHeight) / side).coerceAtLeast(1)
        }
        val picture = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        // Before Android 9, a photo comes as the camera lay, with a word about how to turn it.
        val turned = try {
            context.contentResolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
        } catch (e: IOException) { null }
        val by = when (turned) { ExifInterface.ORIENTATION_ROTATE_90 -> 90f; ExifInterface.ORIENTATION_ROTATE_180 -> 180f; ExifInterface.ORIENTATION_ROTATE_270 -> 270f; else -> return picture }
        return Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height, Matrix().apply { setRotate(by) }, true)
    }

    private companion object { const val MAX_SIDE = 1200 }
}
