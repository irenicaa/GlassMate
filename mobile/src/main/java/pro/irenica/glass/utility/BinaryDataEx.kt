package pro.irenica.glass.utility

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import pro.irenica.glass.shared.BinaryData
import java.io.ByteArrayOutputStream

fun BinaryData?.toBitmap(): Bitmap? = this?.bytes
    ?.takeIf(ByteArray::isNotEmpty)
    ?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }

fun Bitmap.toPngBinaryData(): BinaryData? = encode(Bitmap.CompressFormat.PNG, 100, "image/png")

fun Bitmap.toJpegBinaryData(quality: Int): BinaryData? =
    encode(Bitmap.CompressFormat.JPEG, quality.coerceIn(0, 100), "image/jpeg")

private fun Bitmap.encode(format: Bitmap.CompressFormat, quality: Int, mime: String): BinaryData? {
    val buffer = ByteArrayOutputStream()
    return buffer.use { if (compress(format, quality, it)) BinaryData(it.toByteArray(), mime) else null }
}
