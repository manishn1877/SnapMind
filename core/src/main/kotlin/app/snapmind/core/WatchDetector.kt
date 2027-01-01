package app.snapmind.core

enum class Confidence { HIGH, MEDIUM, LOW }

data class DetectedTitle(val title: String, val kind: MediaKind, val confidence: Confidence)

data class WatchDetection(val kind: MediaKind, val titles: List<DetectedTitle>, val heading: String?, val note: String? = null)

object WatchDetector {
    private val kindWords: List<Pair<MediaKind, Regex>> = listOf(
        MediaKind.ANIME to "animes?|manga",
        MediaKind.DOCUMENTARY to "documentar(?:y|ies)",
        MediaKind.WEB_SERIES to "web[ -]?series",
        MediaKind.TV to "tv shows?|tv series|series|shows|k-?dramas?",
        MediaKind.BOOK to "books?|novels?|reading list",
        MediaKind.GAME to "games?",
        MediaKind.MOVIE to "movies?|films?|watch ?list|imdb|netflix|prime video",
    ).map { it.first to Regex("\\b(?:${it.second})\\b", RegexOption.IGNORE_CASE) }

    private val intent = Regex(
        """\b(?:to (?:watch|read|play)|watch ?list|must[ -](?:watch|read|play)|recommend\w*|top\s*\d+|best|favou?rites?|suggestions?|binge|list|reading list)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val sentenceWords = Regex(
        """\b(?:i|you|we|they|he|she|is|are|was|were|am|have|has|will|would|should|can|could|please|thanks|bro|lol|your|my)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun isHeading(line: String): Boolean {
        val l = Extractors.stripBullet(line)
        return l.split(' ').size <= 10 && intent.containsMatchIn(l) && kindWords.any { it.second.containsMatchIn(l) }
    }

    private fun looksLikeTitle(cleaned: String): Boolean {
        if (cleaned.length !in 2..70) return false
        if (cleaned.split(' ').size > 9) return false
        if (cleaned.count(Char::isLetter) < 2) return false
        if ("://" in cleaned || '@' in cleaned || cleaned.startsWith("#") || cleaned.endsWith("?")) return false
        if (Extractors.isUiChrome(cleaned)) return false
        val first = cleaned.first { it.isLetterOrDigit() }
        return !first.isLowerCase()
    }

    private fun lookup(cleaned: String): Pair<String, MediaKind>? {
        val key = TitleNormalizer.key(cleaned)
        if (key.isEmpty()) return null
        KnownTitles.index[key]?.let { return it }
        if (key.length < 8) return null
        // Tolerate a character or two of OCR damage in longer names.
        return KnownTitles.index.entries
            .firstOrNull { !TitleNormalizer.sequelMarkersDiffer(it.key, key) && TitleNormalizer.similarity(it.key, key) >= 0.9 }
            ?.value
    }

    /** Returns null when the text does not look like it is about titles to watch, read or play. */
    fun detect(text: String): WatchDetection? {
        // An answered question in a comment thread is the whole point of that screenshot.
        CommentAnswers.find(text)?.let { a -> return WatchDetection(a.kind, listOf(DetectedTitle(a.title, a.kind, a.confidence)), null, a.note) }
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val headingIndex = lines.indexOfFirst(::isHeading)
        val heading = lines.getOrNull(headingIndex)
        val headingKind = heading?.let { h -> kindWords.firstOrNull { it.second.containsMatchIn(h) }?.first }

        data class Line(val index: Int, val title: String, val listed: Boolean, val known: Pair<String, MediaKind>?)

        val candidates = lines.mapIndexedNotNull { i, line ->
            if (i == headingIndex) return@mapIndexedNotNull null
            val cleaned = TitleNormalizer.clean(line)
            if (!looksLikeTitle(cleaned)) null
            else Line(i, cleaned, Extractors.isListLine(line), lookup(cleaned))
        }
        val known = candidates.filter { it.known != null }
        val mentionsKind = kindWords.firstOrNull { it.second.containsMatchIn(text) }?.first

        // Without a heading, require two known names, or one plus wording about that medium.
        if (heading == null && known.size < 2 && !(known.size == 1 && mentionsKind != null)) return null

        val dominant = headingKind
            ?: known.groupingBy { it.known!!.second }.eachCount().maxByOrNull { it.value }?.key
            ?: MediaKind.MOVIE

        val afterHeading = candidates.filter { heading != null && it.index > headingIndex }
        val anyListed = afterHeading.any { it.listed }
        val knownIndexes = known.map { it.index }

        val titles = candidates.mapNotNull { c ->
            val k = c.known
            if (k != null) {
                return@mapNotNull DetectedTitle(k.first, k.second, Confidence.HIGH)
            }
            if (sentenceWords.containsMatchIn(c.title) && !c.listed) return@mapNotNull null
            when {
                heading != null && c.index > headingIndex && c.listed -> DetectedTitle(c.title, dominant, Confidence.MEDIUM)
                heading != null && c.index > headingIndex && !anyListed -> DetectedTitle(c.title, dominant, Confidence.LOW)
                // An unknown name sandwiched between known ones is probably part of the same list.
                knownIndexes.any { it < c.index } && knownIndexes.any { it > c.index } -> DetectedTitle(c.title, dominant, Confidence.LOW)
                else -> null
            }
        }.distinctBy { TitleNormalizer.key(it.title) }.take(50)

        return if (titles.isEmpty()) null else WatchDetection(dominant, titles, heading)
    }
}
