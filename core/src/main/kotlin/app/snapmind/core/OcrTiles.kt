package app.snapmind.core

/** Source-image coordinates for one overlapping OCR strip. */
data class OcrTile(val top: Int, val bottom: Int, val keepFrom: Int, val keepUntil: Int)

object OcrTiles {
    private const val MAX_WIDTH = 2048
    private const val STRIP_HEIGHT = 2400
    private const val OVERLAP = 160

    /** Bitmap decoders use power-of-two sampling. Preserve narrow screenshots at native width. */
    fun sampleFor(width: Int): Int {
        require(width > 0)
        var sample = 1
        while (width.toLong() > MAX_WIDTH.toLong() * sample) sample *= 2
        return sample
    }

    /** The keep ranges partition the image, so overlap never produces duplicate lines. */
    fun plan(height: Int, sample: Int): List<OcrTile> {
        require(height > 0 && sample > 0 && sample <= Int.MAX_VALUE / STRIP_HEIGHT)
        val size = STRIP_HEIGHT * sample
        val overlap = OVERLAP * sample
        val tiles = mutableListOf<OcrTile>()
        var top = 0
        while (top < height) {
            val bottom = minOf(height.toLong(), top.toLong() + size).toInt()
            val last = bottom == height
            tiles += OcrTile(top, bottom, if (top == 0) 0 else top + overlap / 2,
                if (last) height else bottom - overlap / 2)
            if (last) break
            top = bottom - overlap
        }
        return tiles
    }
}
