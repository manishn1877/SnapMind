package app.snapmind.processing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.media.ExifInterface
import app.snapmind.core.OcrLine
import app.snapmind.core.OcrTiles
import app.snapmind.core.ReadingLayout
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

/** [confidence] is the recogniser's own estimate, 0..1; 0 means it gave none. */
data class TextLine(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float, val confidence: Float = 0f)

/** The writing system the recogniser is tuned for. Every model also reads Latin letters. */
enum class OcrScript(val label: String) {
    LATIN("English and other Latin script"), DEVANAGARI("Hindi, Marathi, Nepali (Devanagari)"),
    CHINESE("Chinese"), JAPANESE("Japanese"), KOREAN("Korean");

    companion object { fun from(name: String?) = entries.firstOrNull { it.name == name } ?: LATIN }
}

data class Recognition(val lines: List<TextLine>, val hash: Long) {
    val text: String get() = lines.joinToString("\n") { it.text }
    fun boxesJson(): String = JSONArray().also { a ->
        lines.forEach { a.put(JSONObject().put("t", it.text).put("l", it.left.toDouble()).put("y", it.top.toDouble()).put("r", it.right.toDouble()).put("b", it.bottom.toDouble()).put("c", it.confidence.toDouble())) }
    }.toString()

    companion object {
        fun parseBoxes(json: String): List<TextLine> {
            val a = JSONArray(json)
            return (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                TextLine(o.getString("t"), o.getDouble("l").toFloat(), o.getDouble("y").toFloat(), o.getDouble("r").toFloat(), o.getDouble("b").toFloat(), o.optDouble("c", 0.0).toFloat())
            }
        }
    }
}

/** On-device text recognition using the bundled ML Kit models. */
class Ocr(script: OcrScript = OcrScript.LATIN) : AutoCloseable {
    private val recognizer: TextRecognizer = TextRecognition.getClient(
        when (script) {
            OcrScript.LATIN -> TextRecognizerOptions.DEFAULT_OPTIONS
            OcrScript.DEVANAGARI -> DevanagariTextRecognizerOptions.Builder().build()
            OcrScript.CHINESE -> ChineseTextRecognizerOptions.Builder().build()
            OcrScript.JAPANESE -> JapaneseTextRecognizerOptions.Builder().build()
            OcrScript.KOREAN -> KoreanTextRecognizerOptions.Builder().build()
        },
    )

    suspend fun read(context: Context, uri: Uri): Recognition {
        val bitmap = Images.decode(context, uri, MAX_SIDE)
        val hash = Images.dHash(bitmap)
        val (width, height) = Images.bounds(context, uri)
        if (height.toLong() > width.toLong() * 3) {
            bitmap.recycle()
            val tiled = readTiled(context, uri, width, height)
            if (tiled != null) return Recognition(tiled, hash)
            return readScaled(Images.decode(context, uri, MAX_SIDE), hash)
        }
        return readScaled(bitmap, hash)
    }

    private suspend fun readScaled(bitmap: Bitmap, hash: Long): Recognition {
        val lines = mutableListOf<TextLine>()
        // Long screenshots are read in overlapping slices so small text is not lost to downscaling.
        var top = 0
        while (top < bitmap.height) {
            val height = minOf(SLICE, bitmap.height - top)
            val slice = if (height == bitmap.height) bitmap else Bitmap.createBitmap(bitmap, 0, top, bitmap.width, height)
            val isLast = top + height >= bitmap.height
            val from = if (top == 0) 0 else OVERLAP / 2
            val until = if (isLast) height else height - OVERLAP / 2
            process(slice).forEach { (text, box, confidence) ->
                val centre = (box[1] + box[3]) / 2
                if (centre >= from && centre < until) {
                    lines += TextLine(text, box[0] / bitmap.width.toFloat(), (box[1] + top) / bitmap.height.toFloat(), box[2] / bitmap.width.toFloat(), (box[3] + top) / bitmap.height.toFloat(), confidence)
                }
            }
            if (isLast) break
            top += SLICE - OVERLAP
        }
        return Recognition(inReadingOrder(lines), hash)
    }

    /** Decode long, upright screenshots in strips at their original width when possible. */
    @Suppress("DEPRECATION")
    private suspend fun readTiled(context: Context, uri: Uri, width: Int, height: Int): List<TextLine>? {
        val resolver = context.contentResolver
        val orientation = try {
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: return null
        } catch (_: java.io.IOException) {
            ExifInterface.ORIENTATION_NORMAL
        }
        if (orientation != ExifInterface.ORIENTATION_NORMAL && orientation != ExifInterface.ORIENTATION_UNDEFINED) return null
        val sample = OcrTiles.sampleFor(width)
        val stream = resolver.openInputStream(uri) ?: return null
        return stream.use {
            val decoder = try {
                BitmapRegionDecoder.newInstance(it, false)
            } catch (_: java.io.IOException) {
                null
            } ?: return@use null
            try {
                val lines = mutableListOf<TextLine>()
                for (tile in OcrTiles.plan(height, sample)) {
                    val strip = try {
                        decoder.decodeRegion(Rect(0, tile.top, width, tile.bottom), BitmapFactory.Options().apply {
                            inSampleSize = sample
                            inPreferredConfig = Bitmap.Config.ARGB_8888
                        })
                    } catch (_: IllegalArgumentException) {
                        null
                    } ?: return@use null
                    try {
                        val sy = (tile.bottom - tile.top).toFloat() / strip.height
                        val sx = width.toFloat() / strip.width
                        process(strip).forEach { (text, box, confidence) ->
                            val centre = tile.top + (box[1] + box[3]) * sy / 2
                            if (centre >= tile.keepFrom && centre < tile.keepUntil) {
                                lines += TextLine(text, box[0] * sx / width, (tile.top + box[1] * sy) / height,
                                    box[2] * sx / width, (tile.top + box[3] * sy) / height, confidence)
                            }
                        }
                    } finally {
                        strip.recycle()
                    }
                }
                inReadingOrder(lines)
            } finally {
                decoder.recycle()
            }
        }
    }

    private fun inReadingOrder(lines: List<TextLine>): List<TextLine> {
        val boxes = lines.map { OcrLine(it.text, it.left, it.top, it.right, it.bottom) }
        val source = java.util.IdentityHashMap<OcrLine, TextLine>()
        boxes.forEachIndexed { i, box -> source[box] = lines[i] }
        return ReadingLayout.order(boxes).map { source.getValue(it) }
    }

    private data class Found(val text: String, val box: IntArray, val confidence: Float)

    private suspend fun process(bitmap: Bitmap): List<Found> = suspendCoroutine { cont ->
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { result ->
                cont.resume(
                    result.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                        line.boundingBox?.let { Found(line.text, intArrayOf(it.left, it.top, it.right, it.bottom), line.confidence) }
                    },
                )
            }
            .addOnFailureListener { cont.resumeWithException(it) }
    }

    override fun close() = recognizer.close()

    private companion object {
        const val MAX_SIDE = 8192
        const val SLICE = 2400
        const val OVERLAP = 160
    }
}
