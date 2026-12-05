package app.snapmind.core

object ScreenshotHeuristics {
    private val name = Regex("""(?:^|[^a-z])screen[ _\-]?shot|^scrshot|^截屏|^スクリーンショット""", RegexOption.IGNORE_CASE)
    private val folder = Regex("""(?:^|/)screen[ _\-]?shots?(?:/|$)""", RegexOption.IGNORE_CASE)

    /** Deliberately strict: camera photos called IMG_… or files containing "snap" are not screenshots. */
    fun isScreenshot(displayName: String, relativePath: String): Boolean {
        if (relativePath.contains("Pictures/SnapMind", ignoreCase = true)) return false
        return folder.containsMatchIn(relativePath) || name.containsMatchIn(displayName)
    }

    /** Makes an untrusted name safe to use as a single file name. */
    fun safeFileName(input: String, fallback: String = "image"): String {
        val base = input.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("""[^\p{L}\p{N}._ \-]"""), "_")
            .trim(' ', '.')
        return base.take(100).ifEmpty { fallback }
    }
}

object PerceptualHash {
    const val WIDTH = 9
    const val HEIGHT = 8

    /** Difference hash of a 9x8 grey-level grid given row by row. */
    fun dHash(grey: IntArray): Long {
        require(grey.size == WIDTH * HEIGHT) { "Expected ${WIDTH * HEIGHT} samples" }
        var hash = 0L
        for (y in 0 until HEIGHT) for (x in 0 until WIDTH - 1) {
            hash = hash shl 1
            if (grey[y * WIDTH + x] > grey[y * WIDTH + x + 1]) hash = hash or 1L
        }
        return hash
    }

    fun distance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /** Groups ids whose hashes are within [maxDistance] bits. Blank images are ignored. */
    fun groups(hashes: List<Pair<Long, Long>>, maxDistance: Int = 4): List<List<Long>> {
        val usable = hashes.filter { it.second != 0L }
        val used = HashSet<Long>()
        val out = mutableListOf<List<Long>>()
        for (i in usable.indices) {
            val (id, h) = usable[i]
            if (id in used) continue
            val group = mutableListOf(id)
            for (j in i + 1 until usable.size) {
                val (other, oh) = usable[j]
                if (other !in used && distance(h, oh) <= maxDistance) { group += other; used += other }
            }
            if (group.size > 1) { used += id; out += group }
        }
        return out
    }
}

data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
}

object CropMath {
    /** Finds uniform borders. [pixel] returns packed RGB. Returns the full image if nothing else is left. */
    fun contentBounds(width: Int, height: Int, tolerance: Int = 12, pixel: (Int, Int) -> Int): Bounds {
        val full = Bounds(0, 0, width, height)
        if (width < 3 || height < 3) return full
        fun near(a: Int, b: Int) = maxOf(
            kotlin.math.abs((a shr 16 and 255) - (b shr 16 and 255)),
            kotlin.math.abs((a shr 8 and 255) - (b shr 8 and 255)),
            kotlin.math.abs((a and 255) - (b and 255)),
        ) <= tolerance
        val step = maxOf(1, minOf(width, height) / 400)
        fun rowUniform(y: Int, ref: Int) = (0 until width step step).all { near(pixel(it, y), ref) }
        fun colUniform(x: Int, ref: Int, t: Int, b: Int) = (t until b step step).all { near(pixel(x, it), ref) }
        var top = 0
        val topRef = pixel(0, 0)
        while (top < height && rowUniform(top, topRef)) top++
        if (top == height) return full
        var bottom = height
        val bottomRef = pixel(0, height - 1)
        while (bottom > top && rowUniform(bottom - 1, bottomRef)) bottom--
        var left = 0
        val leftRef = pixel(0, top)
        while (left < width && colUniform(left, leftRef, top, bottom)) left++
        var right = width
        val rightRef = pixel(width - 1, top)
        while (right > left && colUniform(right - 1, rightRef, top, bottom)) right--
        return if (right - left < 2 || bottom - top < 2) full else Bounds(left, top, right, bottom)
    }
}

object StitchMath {
    /**
     * Number of rows at the bottom of [upper] that repeat at the top of [lower]. Each entry is a
     * per-row signature. Returns 0 when no convincing overlap exists.
     */
    fun overlap(upper: LongArray, lower: LongArray, minRows: Int = 24): Int {
        val max = minOf(upper.size, lower.size)
        for (n in max downTo minRows) {
            val start = upper.size - n
            var same = 0
            val allowedMisses = n / 50
            var misses = 0
            for (i in 0 until n) {
                if (upper[start + i] == lower[i]) same++ else if (++misses > allowedMisses) break
            }
            // A block of identical rows (plain background) matches anywhere, so require variety.
            if (misses <= allowedMisses && same >= n - allowedMisses && lower.copyOfRange(0, n).distinct().size >= 8) return n
        }
        return 0
    }
}

enum class SensitiveKind(val label: String) { CARD("Card number"), EMAIL("E-mail"), PHONE("Phone"), UPI("UPI ID"), ID_NUMBER("ID number"), SECRET("Password, OTP or key") }

object SensitiveData {
    private val card = Regex("""\b\d(?:[ \-]?\d){12,18}\b""")
    private val upi = Regex("""\b[\w.\-]{2,}@(?:ok\w+|ybl|ibl|axl|upi|paytm|apl)\b""", RegexOption.IGNORE_CASE)
    private val idNumber = Regex("""\b\d{4}\s\d{4}\s\d{4}\b|\b[A-Z]{5}\d{4}[A-Z]\b|\b\d{3}-\d{2}-\d{4}\b""")
    private val secret = Regex("""\b(?:password|passcode|otp|cvv|pin|api[_ \-]?key|secret|token)\b\s*(?:is|[:=])\s*\S+|\b(?:sk|ghp|AKIA)[A-Za-z0-9_\-]{16,}\b""", RegexOption.IGNORE_CASE)

    fun luhn(digits: String): Boolean {
        var sum = 0
        digits.reversed().forEachIndexed { i, c ->
            var d = c - '0'
            if (i % 2 == 1) { d *= 2; if (d > 9) d -= 9 }
            sum += d
        }
        return sum % 10 == 0
    }

    fun find(line: String): Set<SensitiveKind> {
        val out = linkedSetOf<SensitiveKind>()
        if (card.findAll(line).any { m -> m.value.filter(Char::isDigit).let { it.length in 13..19 && luhn(it) } }) out += SensitiveKind.CARD
        val links = LinkExtractor.extract(line)
        if (links.any { it.type == LinkType.EMAIL }) out += SensitiveKind.EMAIL
        if (links.any { it.type == LinkType.PHONE }) out += SensitiveKind.PHONE
        if (upi.containsMatchIn(line)) out += SensitiveKind.UPI
        if (idNumber.containsMatchIn(line)) out += SensitiveKind.ID_NUMBER
        if (secret.containsMatchIn(line)) out += SensitiveKind.SECRET
        return out
    }
}
