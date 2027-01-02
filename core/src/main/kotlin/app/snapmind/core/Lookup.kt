package app.snapmind.core

/**
 * Decides which few words of a screenshot are worth looking up in a public encyclopaedia, anime list or
 * dictionary, and what the answer means. Only those words ever leave the phone.
 */
object Lookup {
    data class Page(val title: String, val description: String)
    data class Match(val kind: MediaKind, val title: String, val description: String)
    /** [sure] is false when nothing in the screenshot says it is about films or shows. */
    data class Candidate(val name: String, val sure: Boolean)

    // "Watch" or "series" alone are not enough: a shop page for a watch is not a film list.
    private val hint = Regex("""\b(?:anime|manga|movies?|films?|episodes?|netflix|crunchyroll|imdb|k-?drama|sauce|trailer|to watch|watch ?list|must[- ]watch|(?:web|tv) series|season \d+)\b""", RegexOption.IGNORE_CASE)
    private val numbering = Regex("""^\s*(?:\d{1,2}\s*[.)\]:-]|[•*·▶►-])\s*""")
    private val yearSuffix = Regex("""\s*\((?:19|20)\d\d\)\s*$""")

    private fun nameLike(line: String): String? {
        val t = line.replace(numbering, "").replace(yearSuffix, "").trim().trim('"', '“', '”')
        if (t.length !in 3..50 || t.split(' ').size > 7 || "://" in t || '@' in t || '#' in t || '_' in t) return null
        if (t.endsWith('?') || t.endsWith('.') || t.endsWith(':') || Noise.isFiller(t) || hint.matches(t)) return null
        if (t.count(Char::isLetter) < t.length * 0.6 || t.first().isLowerCase()) return null
        return t
    }

    fun candidates(text: String): List<Candidate> {
        CommentAnswers.find(text)?.let { return listOf(Candidate(it.title.replace(yearSuffix, ""), true)) }
        val lines = Noise.content(text.lines().map { it.trim() }.filter { it.isNotEmpty() })
        val hinted = hint.containsMatchIn(text)
        // A long page with no mention of films or shows is not searched line by line.
        if (!hinted && lines.size > 3) return emptyList()
        return lines.mapNotNull(::nameLike).distinctBy { TitleNormalizer.key(it) }.take(6).map { Candidate(it, hinted) }
    }

    fun kindOf(description: String): MediaKind? {
        val d = description.lowercase()
        return when {
            Regex("""\b(?:anime|manga)\b""").containsMatchIn(d) -> MediaKind.ANIME
            Regex("""\b(?:television|tv|web|streaming|drama|animated)\s(?:series|show|drama|miniseries)\b|\b(?:sitcom|miniseries)\b""").containsMatchIn(d) -> MediaKind.TV
            Regex("""\b(?:film|movie)\b""").containsMatchIn(d) && !Regex("""\b(?:director|actor|actress|producer|composer|soundtrack|studio|company|festival|award)\b""").containsMatchIn(d) -> MediaKind.MOVIE
            else -> null
        }
    }

    private fun bare(title: String) = TitleNormalizer.key(title.replace(Regex("""\s*\([^)]*\)\s*$"""), ""))

    /** Only a page with exactly this name counts; a similar one would be a guess. */
    fun match(name: String, pages: List<Page>): Match? {
        val wanted = bare(name)
        return pages.filter { bare(it.title) == wanted }.firstNotNullOfOrNull { p ->
            kindOf(p.description)?.let { Match(it, p.title.replace(Regex("""\s*\([^)]*\)\s*$"""), ""), p.description) }
        }
    }

    /** A screenshot that is essentially one word, such as a "word of the day" card. */
    fun soleWord(text: String): String? {
        val lines = Noise.content(text.lines().map { it.trim() }.filter { it.isNotEmpty() })
            .filterNot { it.equals("word of the day", true) }
        if (lines.size !in 1..3) return null
        val words = lines.filter { Regex("""^[A-Za-z][a-z]{4,19}$""").matches(it) }
        return words.singleOrNull()?.lowercase()
    }

    fun noteFor(m: Match): String {
        val noun = when (m.kind) { MediaKind.ANIME -> "an anime"; MediaKind.MOVIE -> "a movie"; else -> "a show" }
        val about = m.description.trim().trimEnd('.')
        return "${m.title} is $noun. ${about.replaceFirstChar { it.uppercase() }}."
    }
}
