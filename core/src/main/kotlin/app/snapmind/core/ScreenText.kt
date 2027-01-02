package app.snapmind.core

/** One recognised line with its box in 0..1 image coordinates (top-left origin). */
data class OcrLine(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val centreY: Float get() = (top + bottom) / 2
    val centreX: Float get() = (left + right) / 2
}

/**
 * Separates what a screenshot is *about* from the phone's own interface: the status bar (clock, signal,
 * battery, data speed), the system navigation bar, an app's tab bar, and repeated lines. It looks at where a
 * line sits AND what it says, so text near the screen edge that is real content is kept.
 */
object ScreenTextCleaner {
    private const val EDGE_TOP = 0.075f
    private const val EDGE_BOTTOM = 0.90f
    private val clock = Regex("""^\d{1,2}[:.]\d{2}\s?([AaPp]\.?[Mm]\.?)?$""")
    private val battery = Regex("""^\d{1,3}\s?%$""")
    private val network = Regex("""^(?:[345]G\+?|LTE\+?|VoLTE|VoWiFi|Wi-?Fi\s?\d?|H\+?|E|R|SOS|\d+(?:\.\d+)?\s?(?:KB/s|MB/s|K/s|M/s|Kbps|Mbps)|5G\s?UC|No SIM|Airplane mode)$""", RegexOption.IGNORE_CASE)
    private val systemButtons = Regex("""^(?:Back|Home|Recents|Overview|Menu)$""", RegexOption.IGNORE_CASE)
    private val iconNoise = Regex("""^[\W_\d]{1,3}$""")

    // Everything a status bar can hold, even when the recogniser merges it into one line.
    private val statusBits = Regex("""\d{1,2}[:.]\d{2}(?:\s?[ap]\.?m\.?)?|\d+(?:\.\d+)?\s?(?:[kmg]i?b/?s|[kmg]bps)|\d{1,3}\s?%|[345]g\+?|\blte\+?|volte|vowifi|wi-?fi|\bvpn\b|\bnfc\b|\bsos\b""", RegexOption.IGNORE_CASE)
    // Kilo units only: "100 Mbps" in the middle of a screen is usually a plan or a spec, not the status bar.
    private val dataSpeed = Regex("""^\W*\d+(?:\.\d+)?\s?(?:ki?b/s|kbps)\W*$""", RegexOption.IGNORE_CASE)

    fun isStatusBarText(l: OcrLine): Boolean {
        val t = l.text.trim()
        if (t.isEmpty()) return true
        if (dataSpeed.matches(t)) return true
        if (l.centreY > EDGE_TOP) return false
        // Nothing but status items and a stray letter or two from the icons.
        if (statusBits.containsMatchIn(t) && statusBits.replace(t, "").count(Char::isLetter) <= 2) return true
        // A line spanning much of the width at the top is a heading or a title, not the status bar.
        if (l.right - l.left > 0.55f && t.length > 12) return false
        return clock.matches(t) || battery.matches(t) || network.matches(t) || iconNoise.matches(t) ||
            (t.length <= 14 && t.split(' ', '·', '|').filter { it.isNotBlank() }.all { clock.matches(it) || battery.matches(it) || network.matches(it) })
    }

    fun isNavBarText(l: OcrLine): Boolean {
        val t = l.text.trim()
        return l.centreY >= 0.95f && (systemButtons.matches(t) || iconNoise.matches(t))
    }

    /** Three or more short one-word labels on the same row near the bottom: an app's tab bar. */
    private fun tabBarRows(lines: List<OcrLine>): Set<OcrLine> {
        val candidates = lines.filter { it.centreY >= EDGE_BOTTOM - 0.04f && it.text.trim().length <= 14 && it.text.trim().split(' ').size <= 2 }
        val out = HashSet<OcrLine>()
        candidates.groupBy { (it.centreY * 60).toInt() }.values.forEach { row -> if (row.size >= 3) out += row }
        return out
    }

    private fun key(t: String) = t.lowercase().filter { it.isLetterOrDigit() || it == ' ' || it.category.code.startsWith("M") }.replace(Regex("\\s+"), " ").trim()

    private fun similar(a: String, b: String): Boolean {
        if (a == b) return true
        if (a.length < 8 || b.length < 8) return false
        val (small, big) = if (a.length <= b.length) a to b else b to a
        if (big.contains(small) && small.length >= big.length * 0.8) return true
        val sa = a.split(' ').toSet(); val sb = b.split(' ').toSet()
        val union = (sa + sb).size
        return union > 0 && sa.intersect(sb).size.toDouble() / union >= 0.9
    }

    /** Keeps the clearest occurrence (the longest, then the first) of repeated or near-identical lines. Checklist items are never merged. */
    fun dedupe(lines: List<OcrLine>): List<OcrLine> {
        val kept = ArrayList<OcrLine>()
        for (line in lines) {
            val k = key(line.text)
            // Braces in code and short table values ("Yes", "₹450") legitimately repeat.
            if (k.length < 8 || Extractors.isListLine(line.text) || ReadingLayout.looksLikeCode(line.text)) { kept += line; continue }
            val i = kept.indexOfFirst { !Extractors.isListLine(it.text) && !ReadingLayout.looksLikeCode(it.text) && similar(key(it.text), k) }
            if (i < 0) kept += line
            else if (line.text.trim().length > kept[i].text.trim().length) kept[i] = line
        }
        return kept
    }

    fun clean(lines: List<OcrLine>): List<OcrLine> {
        val tabs = tabBarRows(lines)
        return dedupe(ReadingLayout.order(lines.filter { !isStatusBarText(it) && !isNavBarText(it) && it !in tabs }))
    }

    fun cleanText(lines: List<OcrLine>): String = clean(lines).joinToString("\n") { it.text.trim() }
}
