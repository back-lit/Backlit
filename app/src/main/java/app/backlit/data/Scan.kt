package app.backlit.data

import android.graphics.Bitmap
import android.graphics.Matrix
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer

/** Reads the barcode on a photo of a box, on the phone. Tries it lying on its side too. Null when there is none to read. */
fun barcodeIn(photo: Bitmap): String? = read(photo) ?: read(Bitmap.createBitmap(photo, 0, 0, photo.width, photo.height, Matrix().apply { postRotate(90f) }, true))

private fun read(photo: Bitmap): String? {
    val pixels = IntArray(photo.width * photo.height).also { photo.getPixels(it, 0, photo.width, 0, 0, photo.width, photo.height) }
    val hints = mapOf(
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.EAN_13, BarcodeFormat.UPC_A, BarcodeFormat.EAN_8, BarcodeFormat.UPC_E),
    )
    return try {
        MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(photo.width, photo.height, pixels))), hints).text
    } catch (e: NotFoundException) {
        null
    }
}

/** True for a number a shop's till would take: 8, 12 or 13 digits with a fitting last one. */
fun validBarcode(code: String): Boolean {
    if (code.length !in setOf(8, 12, 13) || code.any { !it.isDigit() }) return false
    val digits = code.map { it - '0' }
    val sum = digits.dropLast(1).reversed().mapIndexed { i, d -> if (i % 2 == 0) d * 3 else d }.sum()
    return (10 - sum % 10) % 10 == digits.last()
}
