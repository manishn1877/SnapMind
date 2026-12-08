package app.snapmind.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Matrix
import android.graphics.pdf.PdfDocument
import android.net.Uri
import app.snapmind.core.CropMath
import app.snapmind.core.StitchMath
import app.snapmind.processing.Images
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStream
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

enum class Tool(val label: String) {
    CROP("Crop"), PEN("Draw"), HIGHLIGHT("Highlight"), ARROW("Arrow"), LINE("Line"), BOX("Rectangle"), OVAL("Circle"),
    TEXT("Text"), BLUR("Blur"), PIXELATE("Pixelate"), REDACT("Redact"), ROTATE("Rotate")
}

/**
 * One edit. Coordinates are fractions (0..1) of the image as it is at that step, so a saved project
 * replays identically at any resolution.
 */
data class EditOp(val tool: Tool, val points: List<Float> = emptyList(), val color: Int = Color.RED, val width: Float = 0.008f, val text: String = "")

object EditProjects {
    fun encode(ops: List<EditOp>): String = JSONArray().also { a ->
        ops.forEach { op ->
            a.put(JSONObject().put("tool", op.tool.name).put("p", JSONArray().also { p -> op.points.forEach { p.put(it.toDouble()) } }).put("color", op.color).put("w", op.width.toDouble()).put("text", op.text))
        }
    }.toString()

    fun decode(json: String): List<EditOp> {
        val a = JSONArray(json)
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val p = o.getJSONArray("p")
            EditOp(Tool.valueOf(o.getString("tool")), (0 until p.length()).map { p.getDouble(it).toFloat() }, o.getInt("color"), o.getDouble("w").toFloat(), o.getString("text"))
        }
    }
}

object Renderer {
    /** Replays the operations on a copy; [source] is not modified. */
    fun render(source: Bitmap, ops: List<EditOp>): Bitmap {
        var image = source.copy(Bitmap.Config.ARGB_8888, true)
        for (op in ops) image = apply(image, op)
        return image
    }

    private fun rect(b: Bitmap, p: List<Float>): Rect? {
        if (p.size < 4) return null
        val r = Rect(
            (min(p[0], p[2]) * b.width).roundToInt().coerceIn(0, b.width), (min(p[1], p[3]) * b.height).roundToInt().coerceIn(0, b.height),
            (max(p[0], p[2]) * b.width).roundToInt().coerceIn(0, b.width), (max(p[1], p[3]) * b.height).roundToInt().coerceIn(0, b.height),
        )
        return if (r.width() < 2 || r.height() < 2) null else r
    }

    private fun apply(image: Bitmap, op: EditOp): Bitmap {
        if (op.tool == Tool.ROTATE) return Bitmap.createBitmap(image, 0, 0, image.width, image.height, Matrix().apply { postRotate(90f) }, true)
        if (op.tool == Tool.CROP) {
            val r = rect(image, op.points) ?: return image
            return Bitmap.createBitmap(image, r.left, r.top, r.width(), r.height()).copy(Bitmap.Config.ARGB_8888, true)
        }
        val canvas = Canvas(image)
        val stroke = max(2f, op.width * image.width)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = op.color; style = Paint.Style.STROKE; strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        val p = op.points
        fun x(i: Int) = p[i] * image.width
        fun y(i: Int) = p[i] * image.height
        when (op.tool) {
            Tool.PEN, Tool.HIGHLIGHT -> if (p.size >= 4) {
                val path = Path().apply { moveTo(x(0), y(1)); for (i in 2 until p.size - 1 step 2) lineTo(x(i), y(i + 1)) }
                if (op.tool == Tool.HIGHLIGHT) { paint.strokeWidth = stroke * 4; paint.alpha = 90 }
                canvas.drawPath(path, paint)
            }
            Tool.LINE, Tool.ARROW -> if (p.size >= 4) {
                canvas.drawLine(x(0), y(1), x(2), y(3), paint)
                if (op.tool == Tool.ARROW) {
                    val angle = atan2(y(3) - y(1), x(2) - x(0))
                    val head = stroke * 5
                    for (side in listOf(-0.5f, 0.5f)) canvas.drawLine(x(2), y(3), x(2) - head * cos(angle + side), y(3) - head * sin(angle + side), paint)
                }
            }
            Tool.BOX -> rect(image, p)?.let { canvas.drawRect(RectF(it), paint) }
            Tool.OVAL -> rect(image, p)?.let { canvas.drawOval(RectF(it), paint) }
            Tool.TEXT -> if (p.size >= 2) {
                val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = op.color; textSize = image.width * 0.05f; isFakeBoldText = true; setShadowLayer(4f, 0f, 0f, Color.BLACK) }
                canvas.drawText(op.text, x(0), y(1), text)
            }
            Tool.REDACT -> rect(image, p)?.let { canvas.drawRect(it, Paint().apply { color = Color.BLACK }) }
            Tool.BLUR, Tool.PIXELATE -> rect(image, p)?.let { r ->
                val part = Bitmap.createBitmap(image, r.left, r.top, r.width(), r.height())
                val block = max(8, image.width / 45)
                val small = Bitmap.createScaledBitmap(part, max(1, r.width() / block), max(1, r.height() / block), true)
                canvas.drawBitmap(small, null, r, Paint().apply { isFilterBitmap = op.tool == Tool.BLUR })
            }
            Tool.CROP, Tool.ROTATE -> Unit
        }
        return image
    }

    /** Crop operation that removes uniform borders, or null if there is nothing to remove. */
    fun autoCrop(image: Bitmap): EditOp? {
        val pixels = IntArray(image.width * image.height)
        image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        val b = CropMath.contentBounds(image.width, image.height) { x, y -> pixels[y * image.width + x] and 0xFFFFFF }
        if (b.width == image.width && b.height == image.height) return null
        return EditOp(Tool.CROP, listOf(b.left.toFloat() / image.width, b.top.toFloat() / image.height, b.right.toFloat() / image.width, b.bottom.toFloat() / image.height))
    }
}

object Combine {
    private const val MAX_OUTPUT_HEIGHT = 16000

    private fun load(context: Context, uris: List<Uri>, width: Int): List<Bitmap> = uris.map { uri ->
        val b = Images.decode(context, uri, 2400)
        if (b.width == width) b else Bitmap.createScaledBitmap(b, width, max(1, b.height * width / b.width), true)
    }

    private fun signatures(b: Bitmap): LongArray {
        val row = IntArray(b.width)
        return LongArray(b.height) { y ->
            b.getPixels(row, 0, b.width, 0, y, b.width, 1)
            var h = 1125899906842597L
            // The right edge is skipped because scroll bars differ between captures.
            for (x in 0 until b.width * 95 / 100 step 4) h = h * 31 + (row[x] and 0xF0F0F0)
            h
        }
    }

    /** Joins images top to bottom, dropping exactly repeated overlap. Returns the image and joins that matched. */
    fun stitch(context: Context, uris: List<Uri>): Pair<Bitmap, Int> {
        require(uris.size in 2..10) { "Choose 2 to 10 images to stitch" }
        val first = Images.decode(context, uris.first(), 2400)
        val images = listOf(first) + load(context, uris.drop(1), first.width)
        val cuts = images.mapIndexed { i, b -> if (i == 0) 0 else StitchMath.overlap(signatures(images[i - 1]), signatures(b)) }
        val height = images.indices.sumOf { images[it].height - cuts[it] }
        require(height <= MAX_OUTPUT_HEIGHT) { "The stitched image would be too tall" }
        val out = Bitmap.createBitmap(first.width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        var y = 0
        images.forEachIndexed { i, b ->
            val h = b.height - cuts[i]
            canvas.drawBitmap(b, Rect(0, cuts[i], b.width, b.height), Rect(0, y, b.width, y + h), null)
            y += h
        }
        return out to cuts.count { it > 0 }
    }

    fun collage(context: Context, uris: List<Uri>): Bitmap {
        require(uris.size in 2..9) { "Choose 2 to 9 images for a collage" }
        val columns = if (uris.size <= 4) 2 else 3
        val rows = (uris.size + columns - 1) / columns
        val cellW = 540
        val cellH = 960
        val gap = 12
        val out = Bitmap.createBitmap(columns * cellW + (columns + 1) * gap, rows * cellH + (rows + 1) * gap, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out).apply { drawColor(Color.WHITE) }
        uris.forEachIndexed { i, uri ->
            val b = Images.decode(context, uri, 1200)
            val left = gap + (i % columns) * (cellW + gap)
            val top = gap + (i / columns) * (cellH + gap)
            val scale = min(cellW.toFloat() / b.width, cellH.toFloat() / b.height)
            val w = b.width * scale
            val h = b.height * scale
            canvas.drawBitmap(b, null, RectF(left + (cellW - w) / 2, top + (cellH - h) / 2, left + (cellW + w) / 2, top + (cellH + h) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return out
    }

    /** One image per page. The PDF is image only and has no searchable text layer. */
    fun pdf(context: Context, uris: List<Uri>, out: OutputStream) {
        require(uris.isNotEmpty() && uris.size <= 100) { "Choose 1 to 100 images" }
        val document = PdfDocument()
        try {
            uris.forEachIndexed { i, uri ->
                val b = Images.decode(context, uri, 2000)
                val width = 595
                val height = max(1, b.height * width / b.width)
                val page = document.startPage(PdfDocument.PageInfo.Builder(width, height, i + 1).create())
                page.canvas.drawBitmap(b, null, Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
                document.finishPage(page)
            }
            document.writeTo(out)
        } finally {
            document.close()
        }
    }
}
