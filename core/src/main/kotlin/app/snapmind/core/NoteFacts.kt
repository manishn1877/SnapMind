package app.snapmind.core

/** Extracts only text present in the screenshot. These helpers never infer missing values. */
object NoteFacts {
    fun details(lines: List<String>, heading: String, limit: Int): List<String> =
        lines.asSequence()
            .filter { !it.equals(heading, ignoreCase = true) && it.length >= 4 }
            .map { it.take(240) }
            .distinctBy { it.lowercase() }
            .take(limit).toList()

    fun fields(lines: List<String>, vararg labels: String): List<String> {
        if (labels.isEmpty()) return emptyList()
        val names = labels.joinToString("|") { Regex.escape(it) }
        val pattern = Regex("""^(?:$names)(?:\s*[:#–-]\s*|\s+)(.+)$""", RegexOption.IGNORE_CASE)
        return lines.mapNotNull { line ->
            pattern.matchEntire(line.trim())?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }?.let {
                line.trim().take(180)
            }
        }.distinctBy { it.lowercase() }.take(8)
    }

    fun matching(lines: List<String>, vararg phrases: String): List<String> =
        lines.filter { line -> phrases.any { phrase -> line.contains(phrase, ignoreCase = true) } }
            .distinctBy { it.lowercase() }.take(4)

    /** Collect lines following a named section, stopping at the next known heading. */
    fun section(lines: List<String>, heading: String, vararg next: String): List<String> {
        val start = lines.indexOfFirst { it.trim().trimEnd(':').equals(heading, ignoreCase = true) }
        if (start < 0) return emptyList()
        return lines.drop(start + 1).takeWhile { line ->
            next.none { line.trim().trimEnd(':').equals(it, ignoreCase = true) }
        }.take(20)
    }
}
