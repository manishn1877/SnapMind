package app.snapmind.core

/** A title (or word) that a screenshot clearly answers, with a note of at most two sentences. */
data class Answer(val kind: MediaKind, val title: String, val confidence: Confidence, val note: String)

/**
 * Reads comment threads ("which movie is this?" followed by a reply) and captions ("Anime name: …")
 * on the device. It only ever returns words that are in the text; when no reply names something, it returns null.
 */
object CommentAnswers {
    private const val KIND = "anime|manga|movie|film|tv ?show|web ?series|k-?drama|show|series|drama"
    private val question = listOf(
        Regex("""\b(?:which|what|wht|wat)(?:'s|’s| is| was)?(?: the)?(?: name of)?(?: this| that| the)? ($KIND)\b(?=\s*(?:is\b|was\b|name\b|from\b|\?|please\b|pls\b|plz\b|$))""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:name of (?:this|that|the)) ($KIND)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b($KIND) name\s*(?:\?|please\b|pls\b|plz\b|$)""", RegexOption.IGNORE_CASE),
    )
    private val bareQuestion = Regex("""^(?:@\S+\s+)?(?:sauce|source|name|title)\s*(?:\?+|please|pls|plz)\s*\??$""", RegexOption.IGNORE_CASE)
    private val label = Regex("""^($KIND)(?: name| title)?\s*[:：]\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val prefix = Regex(
        """^(?:it'?s|it’s|it is|this is|that'?s|that’s|(?:the )?(?:$KIND)(?: name)?(?: is| [-–]|\s*:)|name(?: is|\s*:| [-–])|title(?: is|\s*:)|sauce\s*:)\s+(?:called |named )?(.+)$""",
        RegexOption.IGNORE_CASE,
    )
    private val year = Regex("""^(.{2,60}?)\s*\(((?:19|20)\d\d)\)\s*$""")

    private val meta = Regex(
        """^(?:reply|replies|like|liked|share|send|pinned|author|creator|edited|translate|see translation|add a comment.*|comments?|top|newest|(?:view|hide)\s.*repl\w+.*|[—-]+\s*view.*|[\d.,]+\s*[km]?(?:\s*(?:likes?|repl(?:y|ies)|comments?|views?))?|\d+\s*[smhdwy](?:\s.*)?|.*\b\d+\s+(?:second|minute|hour|day|week|month|year)s?\s+ago.*|.*\b\d+\s*[smhdwy]\s*(?:ago)?)$""",
        RegexOption.IGNORE_CASE,
    )
    private val chatter = Regex(
        """\b(?:same|please|pls|plz|anyone|someone|me too|following|thanks?|thank you|lol|lmao|idk|dunno|know|tell|comment|subscribe|watch(?:ing|ed)?|love[ds]?|like[ds]?|check|link|bio|dm|peak|fire|goat|banger|underrated|best|good|great|nice|amazing|awesome)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val notATitle = Regex("""^(?:so|a|an|not|just|in|on|my|very|really|real|fake|true|one of|what|which|who|where|why|how|yes|no|ok|okay|bro|sir|this|that|it)\b""", RegexOption.IGNORE_CASE)
    private val trailing = Regex("""(?:\s+(?:bro|man|dude|sir|mate|btw|dear|bhai|anna))+$""", RegexOption.IGNORE_CASE)

    private fun kindOf(word: String): MediaKind = when {
        word.startsWith("anime", true) || word.equals("manga", true) -> MediaKind.ANIME
        word.startsWith("movie", true) || word.equals("film", true) -> MediaKind.MOVIE
        else -> MediaKind.TV
    }

    /** Null when the line is no question; otherwise the kind asked about, if the question says. */
    private fun asks(line: String): Pair<Boolean, MediaKind?>? {
        question.forEach { re -> re.find(line)?.let { return true to kindOf(it.groupValues[1]) } }
        return if (bareQuestion.matches(line)) true to null else null
    }

    private fun isUsername(line: String): Boolean = ' ' !in line &&
        (line.startsWith("@") || '_' in line || Regex("""[a-z]\.[a-z]|[a-z]\d{2,}$""").containsMatchIn(line))

    private fun clean(raw: String): String {
        var s = raw.replace(Regex("""^(?:@\S+\s+)+"""), "")
        s = s.filter { it.isLetterOrDigit() || it.category.code.startsWith("M") || it in " :'’\"-–.,!?&()/|" }
        s = s.split(Regex("""[!?|]|,\s|\s[-–]\s|(?<=[a-z]{4})\.\s""")).first()
        return s.trim().trim('"', '\'', '“', '”', '.', ',', ':', '-').trim().replace(trailing, "").trim()
    }

    private data class Reply(val title: String, val kind: MediaKind?, val confidence: Confidence, val line: String)

    private fun read(line: String): Reply? {
        if (line.length > 120 || "://" in line) return null
        val body = line.replace(Regex("""^(?:@\S+\s+)+"""), "").trim()
        val named = prefix.matchEntire(body)
        val text = clean(named?.groupValues?.get(1) ?: body)
        if (text.length !in 2..60 || text.count(Char::isLetterOrDigit) < 2 || text.split(' ').size > 8) return null
        KnownTitles.index[TitleNormalizer.key(text)]?.let { return Reply(it.first, it.second, Confidence.HIGH, line) }
        year.matchEntire(text)?.let { return Reply(it.value.trim(), null, Confidence.HIGH, line) }
        if (notATitle.containsMatchIn(text) || chatter.containsMatchIn(text)) return null
        if (named != null) return Reply(text, null, Confidence.HIGH, line)
        if (isUsername(body)) return null
        val words = text.split(' ').size
        return when {
            words <= 6 && !text.first().isLowerCase() -> Reply(text, null, Confidence.MEDIUM, line)
            words <= 4 -> Reply(text, null, Confidence.LOW, line)
            else -> null
        }
    }

    private fun noun(k: MediaKind) = when (k) { MediaKind.ANIME -> "anime"; MediaKind.MOVIE -> "movie"; else -> "show" }

    private fun quote(line: String) = Summary.sentences(line).first().trim().trimEnd('.', '!', '?').take(90)

    fun find(text: String): Answer? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        for (i in lines.indices) {
            val (_, asked) = asks(lines[i]) ?: continue
            val replies = lines.drop(i + 1).take(14)
                .filter { !meta.matches(it) && !Extractors.isUiChrome(it) && asks(it) == null && !it.endsWith("?") }
                .mapNotNull(::read)
            val best = replies.minByOrNull { it.confidence.ordinal } ?: continue
            val kind = asked ?: best.kind ?: MediaKind.MOVIE
            // Without knowing what was asked about, a guess waits for the user.
            val confidence = if (asked == null && best.kind == null) Confidence.LOW else best.confidence
            // Quote the reply only when it says more than the name.
            val extra = TitleNormalizer.key(clean(best.line).replace(prefix, "$1")) != TitleNormalizer.key(best.title)
            val second = if (extra) "The reply says: “${quote(best.line)}”." else "The question was “${quote(lines[i])}?”."
            return Answer(kind, best.title, confidence, "${best.title} is the ${noun(kind)} asked about in the comments. $second")
        }
        for (line in lines) {
            val m = label.matchEntire(line) ?: continue
            val title = clean(m.groupValues[2])
            if (title.length !in 2..60 || title.split(' ').size > 8 || notATitle.containsMatchIn(title) || chatter.containsMatchIn(title)) continue
            val kind = kindOf(m.groupValues[1])
            return Answer(kind, KnownTitles.index[TitleNormalizer.key(title)]?.first ?: title, Confidence.HIGH,
                "$title is the ${noun(kind)} named in this screenshot. It is labelled “${quote(line)}”.")
        }
        return null
    }

    private val wordQuestion = Regex("""(?:what (?:does|is the meaning of)|meaning of)\s+["“']?([A-Za-z][A-Za-z'-]{2,24})["”']?(?:\s+mean)?\s*\??$""", RegexOption.IGNORE_CASE)

    /** "What does ephemeral mean?" answered by "it means …". */
    fun word(text: String): VocabCandidate? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        for (i in lines.indices) {
            val word = wordQuestion.find(lines[i])?.groupValues?.get(1) ?: continue
            if (word.lowercase() in setOf("this", "that", "the", "your", "his", "her")) continue
            val answer = Regex("""^(?:@\S+\s+)?(?:it |${Regex.escape(word)} )?means\s*:?\s+(.{3,160})$""", RegexOption.IGNORE_CASE)
            val meaning = lines.drop(i + 1).take(14).firstNotNullOfOrNull { answer.matchEntire(it)?.groupValues?.get(1) } ?: continue
            return VocabCandidate(word, Summary.sentences(meaning).take(2).joinToString(" "), confidence = Confidence.HIGH)
        }
        return null
    }
}
