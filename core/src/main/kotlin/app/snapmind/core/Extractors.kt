package app.snapmind.core

object Extractors {
    private val price = Regex(
        """(?:(?:₹|\$|€|£|¥|\bRs\.?|\bINR\b|\bUSD\b|\bEUR\b)\s?\d{1,3}(?:[,\d]*\d)?(?:\.\d{1,2})?)|(?:\b\d[\d,]*(?:\.\d{1,2})?\s?(?:INR|USD|EUR|GBP)\b)""",
        RegexOption.IGNORE_CASE,
    )
    private const val MONTH = "(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*"
    private val date = Regex(
        """\b(?:\d{4}-\d{2}-\d{2}|\d{1,2}[/.\-]\d{1,2}[/.\-]\d{2,4}|\d{1,2}(?:st|nd|rd|th)?\s+$MONTH\.?(?:,?\s+\d{4})?|$MONTH\.?\s+\d{1,2}(?:st|nd|rd|th)?\b(?:,?\s+\d{4})?)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun prices(text: String): List<String> = price.findAll(text).map { it.value.trim() }.distinct().toList()
    fun dates(text: String): List<String> = date.findAll(text).map { it.value.trim() }.distinct().toList()

    private val bullet = Regex("""^\s*(?:\d{1,3}[.)\]:]|[•●▪◦‣·*\-–—>]|\[[ xX✓]?\]|[☐☑✓✔□■])\s*""")

    fun isListLine(line: String): Boolean = bullet.containsMatchIn(line)
    fun stripBullet(line: String): String = line.replaceFirst(bullet, "").trim()

    private val chrome = Regex(
        """^(?:\d{1,2}:\d{2}(?:\s?[ap]m)?|\d{1,3}\s?%|like|reply|share|comment|follow|following|send|back|home|search|more|view all|see more|translate|today|yesterday|online|typing\.*|[\d.,]+[km]?\s*(?:likes?|views?|comments?|shares?|replies)?|(?:4g|5g|lte|volte)\b.*)$""",
        RegexOption.IGNORE_CASE,
    )

    /** Status-bar and button text that OCR picks up but which carries no information. */
    fun isUiChrome(line: String): Boolean = chrome.matches(line.trim())

    fun meaningfulLines(text: String): List<String> =
        text.lines().map { it.trim() }.filter { it.length > 1 && !isUiChrome(it) }

    fun heading(text: String): String? = meaningfulLines(text)
        .firstOrNull { line -> line.length in 4..80 && line.count(Char::isLetter) >= line.length / 2 && "://" !in line }
}
