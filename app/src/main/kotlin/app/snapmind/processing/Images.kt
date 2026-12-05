package app.snapmind.processing

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import app.snapmind.core.PerceptualHash
import java.io.File
import java.io.IOException

object Images {
    private const val MAX_PIXELS = 100_000_000L

    fun bounds(context: Context, uri: Uri): Pair<Int, Int> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // With inJustDecodeBounds the decoder returns null by design, so only the stream is null-checked.
        val stream = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open image")
        stream.use { BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth <= 0 || o.outHeight <= 0) throw IOException("Not a readable image")
        if (o.outWidth.toLong() * o.outHeight > MAX_PIXELS) throw IOException("Image is too large")
        return o.outWidth to o.outHeight
    }

    /** Decodes with the longest side at most [maxSide], honouring EXIF rotation. */
    fun decode(context: Context, uri: Uri, maxSide: Int): Bitmap {
        val (w, h) = bounds(context, uri)
        var sample = 1
        while (maxOf(w, h) / sample > maxSide) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("Image could not be decoded")
        val degrees = try {
            context.contentResolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
        } catch (e: IOException) {
            0 // No readable EXIF block: the pixels are already upright.
        }
        return if (degrees == 0) bitmap
        else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
    }

    private val ExifInterface.rotationDegrees: Int
        get() = when (getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }

    fun dHash(bitmap: Bitmap): Long {
        val small = Bitmap.createScaledBitmap(bitmap, PerceptualHash.WIDTH, PerceptualHash.HEIGHT, true)
        val grey = IntArray(PerceptualHash.WIDTH * PerceptualHash.HEIGHT) { i ->
            val p = small.getPixel(i % PerceptualHash.WIDTH, i / PerceptualHash.WIDTH)
            ((p shr 16 and 255) * 299 + (p shr 8 and 255) * 587 + (p and 255) * 114) / 1000
        }
        return PerceptualHash.dHash(grey)
    }

    /** Writes a new image to Pictures/SnapMind. Existing files are never opened for writing. */
    fun saveNew(context: Context, bitmap: Bitmap, baseName: String, jpeg: Boolean, quality: Int = 92): Uri {
        val format = if (jpeg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG
        val name = "${baseName}_${System.currentTimeMillis()}.${if (jpeg) "jpg" else "png"}"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, if (jpeg) "image/jpeg" else "image/png")
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/SnapMind")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "SnapMind")
                if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Storage permission is needed to save")
                @Suppress("DEPRECATION")
                put(MediaStore.Images.Media.DATA, File(dir, name).absolutePath)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: throw IOException("Could not create the image")
        try {
            resolver.openOutputStream(uri)?.use { if (!bitmap.compress(format, quality, it)) throw IOException("Could not encode the image") }
                ?: throw IOException("Could not write the image")
            if (Build.VERSION.SDK_INT >= 29) resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        return uri
    }
}
