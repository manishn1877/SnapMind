package app.snapmind.core

/** Buttons, counters and labels of social apps and phones. Searchable, but never worth putting in a note. */
object Noise {
    private val filler = Regex(
        """^(?:reply|replies|like|liked by.*|share|send|save|remix|follow|following|subscribe|subscribed|join|comments?|add a comment.*|pinned(?: by.*)?|sponsored|suggested for you|see translation|(?:\.{2,3}|…)?\s?more|shorts|reels|for you|explore|home|you|library|summary|details|important points|links|wi-?fi|(?:view|hide)\s.*repl\w+.*|[\d.,]+\s?[kmb]?(?:\s?(?:likes?|views?|comments?|repl(?:y|ies)|shares?|subscribers?|followers?))?|\d+\s?[smhdwy](?:\s(?:ago|reply))?|.*\b\d+\s+(?:second|minute|hour|day|week|month|year)s?\s+ago|\d{1,2}[:.]\d{2}(?:\s?[ap]m)?(?:\s*/\s*\d{1,2}[:.]\d{2})?|\d+(?:\.\d+)?\s?[kmg](?:i?b/?s|bps))\s*:?$""",
        RegexOption.IGNORE_CASE,
    )

    fun isFiller(line: String): Boolean {
        val t = line.trim()
        return t.count(Char::isLetterOrDigit) < 2 || filler.matches(t)
    }

    fun content(lines: List<String>): List<String> = lines.filterNot(::isFiller)
}
