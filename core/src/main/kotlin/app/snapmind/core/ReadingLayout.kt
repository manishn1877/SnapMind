package app.snapmind.core

enum class BlockType { HEADING, PARAGRAPH, LIST_ITEM, CODE, TABLE_ROW }

data class TextBlock(val type: BlockType, val text: String)

/**
 * Turns recognised line boxes into reading order and document structure. Everything here is geometry plus
 * light text rules; it does not guess words the recogniser did not see.
 */
object ReadingLayout {
    private const val FULL_WIDTH = 0.6f
    private const val MIN_GUTTER = 0.025f
    private const val MIN_COLUMN_LINES = 3

    /** Rows top to bottom, cells left to right; genuine text columns are read one after the other. */
    fun order(lines: List<OcrLine>): List<OcrLine> = regions(lines).flatMap { region -> rows(region).flatten() }

    /** Splits the page into regions that can each be read row by row. */
    private fun regions(lines: List<OcrLine>): List<List<OcrLine>> {
        if (lines.size < MIN_COLUMN_LINES * 2) return listOf(lines)
        val out = mutableListOf<List<OcrLine>>()
        val band = mutableListOf<OcrLine>()
        fun flush() {
            if (band.isEmpty()) return
            val split = columns(band)
            if (split == null) out += band.toList()
            else { out += regions(split.first); out += regions(split.second) }
            band.clear()
        }
        // A line that spans the page (a headline, a banner) ends the columns above it.
        lines.sortedWith(compareBy<OcrLine> { it.top }.thenBy { it.left }).forEach { line ->
            if (line.right - line.left > FULL_WIDTH) { flush(); out += listOf(line) } else band += line
        }
        flush()
        return out
    }

    /** A vertical gutter with prose on both sides. Label/value pairs and tables have short cells and stay as rows. */
    private fun columns(lines: List<OcrLine>): Pair<List<OcrLine>, List<OcrLine>>? {
        var edge = -1f
        val gutters = mutableListOf<Float>()
        lines.sortedBy { it.left }.forEach {
            if (edge >= 0 && it.left - edge >= MIN_GUTTER) gutters += (edge + it.left) / 2
            edge = maxOf(edge, it.right)
        }
        for (x in gutters) {
            val (a, b) = lines.partition { it.centreX < x }
            if (!isProse(a) || !isProse(b)) continue
            val overlap = minOf(a.maxOf { it.bottom }, b.maxOf { it.bottom }) - maxOf(a.minOf { it.top }, b.minOf { it.top })
            if (overlap > 0) return a to b
        }
        return null
    }

    private fun isProse(side: List<OcrLine>): Boolean = side.size >= MIN_COLUMN_LINES &&
        median(side.map { it.right - it.left }) >= 0.22f && median(side.map { it.text.length.toFloat() }) >= 14f

    private fun rows(lines: List<OcrLine>): List<List<OcrLine>> {
        val rows = mutableListOf<MutableList<OcrLine>>()
        lines.sortedBy { it.centreY }.forEach { line ->
            val row = rows.lastOrNull()
            val anchor = row?.first()
            if (anchor != null && line.centreY - anchor.centreY < minOf(anchor.bottom - anchor.top, line.bottom - line.top) * 0.6f) row += line
            else rows += mutableListOf(line)
        }
        return rows.map { row -> row.sortedBy { it.left } }
    }

    fun blocks(lines: List<OcrLine>): List<TextBlock> {
        if (lines.isEmpty()) return emptyList()
        val typical = median(lines.map { it.bottom - it.top })
        return regions(lines).flatMap { regionBlocks(it, typical) }
    }

    private fun regionBlocks(region: List<OcrLine>, typical: Float): List<TextBlock> {
        val out = mutableListOf<TextBlock>()
        val leftEdge = region.minOf { it.left }
        val rightEdge = region.maxOf { it.right }
        var previous: OcrLine? = null
        rows(region).forEach { row ->
            if (row.size > 1) {
                out += TextBlock(BlockType.TABLE_ROW, row.joinToString("  |  ") { it.text.trim() })
                previous = null
                return@forEach
            }
            val line = row.single()
            val text = line.text.trim()
            val height = line.bottom - line.top
            val prev = previous
            val adjacent = prev != null && line.top - prev.bottom < height * 0.9f
            val last = out.lastOrNull()
            when {
                looksLikeCode(text) -> {
                    val charWidth = (line.right - line.left) / text.length.coerceAtLeast(1)
                    val indent = if (charWidth > 0) Math.round((line.left - leftEdge) / charWidth).coerceIn(0, 24) else 0
                    val code = " ".repeat(indent) + text
                    if (last?.type == BlockType.CODE && adjacent) out[out.lastIndex] = last.copy(text = last.text + "\n" + code)
                    else out += TextBlock(BlockType.CODE, code)
                }
                Extractors.isListLine(text) -> out += TextBlock(BlockType.LIST_ITEM, text)
                height >= typical * 1.3f && text.length <= 80 -> out += TextBlock(BlockType.HEADING, text)
                // A wrapped bullet: indented under the item above it.
                last?.type == BlockType.LIST_ITEM && adjacent && line.left > prev!!.left + 0.015f ->
                    out[out.lastIndex] = last.copy(text = join(last.text, text))
                last?.type == BlockType.PARAGRAPH && adjacent && kotlin.math.abs(line.left - prev!!.left) < 0.05f &&
                    // A line that stops well short of the margin ends its paragraph.
                    prev.right - leftEdge > (rightEdge - leftEdge) * 0.7f ->
                    out[out.lastIndex] = last.copy(text = join(last.text, text))
                else -> out += TextBlock(BlockType.PARAGRAPH, text)
            }
            previous = line
        }
        return out
    }

    /** Structure for text without boxes, such as a corrected transcript: blank lines separate paragraphs. */
    fun fromText(text: String): List<TextBlock> {
        val out = mutableListOf<TextBlock>()
        var open = false
        text.lines().forEach { raw ->
            val line = raw.trim()
            when {
                line.isEmpty() -> open = false
                looksLikeCode(line) -> { out += TextBlock(BlockType.CODE, raw.trimEnd()); open = false }
                Extractors.isListLine(line) -> { out += TextBlock(BlockType.LIST_ITEM, line); open = false }
                open -> out[out.lastIndex] = out.last().copy(text = out.last().text + "\n" + line)
                else -> { out += TextBlock(BlockType.PARAGRAPH, line); open = true }
            }
        }
        return out
    }

    fun looksLikeCode(line: String): Boolean {
        val t = line.trim()
        return t.endsWith(";") || t.endsWith("{") || t == "}" || t == "};" || t.startsWith("//") || t.startsWith("#include") ||
            Regex("""^(?:def \w+|fun \w+|class \w+\s*[({:]|import [\w.]+$|(?:const|let|var|val) \w+\s*[=:]|(?:public|private) \w+|if \(|for \()""").containsMatchIn(t)
    }

    private fun join(a: String, b: String): String = when {
        a.length > 1 && a.last() == '-' && a[a.length - 2].isLetter() && b.firstOrNull()?.isLowerCase() == true -> a.dropLast(1) + b
        a.isNotEmpty() && b.isNotEmpty() && TextScripts.isUnspaced(a.last()) && TextScripts.isUnspaced(b.first()) -> a + b
        else -> "$a $b"
    }

    private fun median(values: List<Float>): Float = if (values.isEmpty()) 0f else values.sorted()[values.size / 2]
}

object TextScripts {
    /** Chinese and Japanese are written without spaces between words. */
    fun isUnspaced(c: Char): Boolean = c.code in 0x3040..0x30FF || c.code in 0x3400..0x4DBF || c.code in 0x4E00..0x9FFF ||
        c.code in 0x3001..0x3002 || c.code in 0xFF00..0xFF9F

    /** The full-text index cannot find words inside unspaced scripts, so those need a substring search. */
    fun needsSubstringSearch(term: String): Boolean = term.any(::isUnspaced)
}
