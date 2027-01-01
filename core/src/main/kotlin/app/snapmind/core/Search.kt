package app.snapmind.core

data class SearchQuery(
    val terms: List<String>,
    val category: Category? = null,
    val mediaKind: MediaKind? = null,
    val status: WatchStatus? = null,
    val fromMillis: Long? = null,
    val toMillis: Long? = null,
    val favoritesOnly: Boolean = false,
) {
    val isWatchQuery: Boolean get() = mediaKind != null && status != null

    /** An FTS MATCH expression. Terms are reduced to letters and digits, so no operator can be injected. */
    fun ftsExpression(): String? = terms.takeIf { it.isNotEmpty() }?.joinToString(" ") { "$it*" }
}

/** Understands a few everyday phrasings; everything left over is a plain full-text term. */
object SearchQueryParser {
    private const val DAY = 24L * 60 * 60 * 1000

    private val stop = setOf(
        "find", "show", "me", "the", "a", "an", "all", "my", "i", "of", "with", "about", "containing", "contains", "that", "which",
        "screenshot", "screenshots", "marked", "saved", "have", "has", "information", "info", "for", "in", "on", "from", "to", "and", "list",
    )

    fun parse(input: String, nowMillis: Long, startOfTodayMillis: Long = nowMillis - nowMillis % DAY): SearchQuery {
        var s = " " + input.lowercase().replace('’', '\'') + " "
        fun consume(pattern: String): Boolean {
            val re = Regex(pattern)
            if (!re.containsMatchIn(s)) return false
            s = s.replace(re, " ")
            return true
        }

        // "watched", "reading" or "completed" only describe progress when the query is about something with progress;
        // otherwise they are ordinary words to search for ("payment completed").
        val aboutMedia = Regex("""\b(?:animes?|movies?|films?|web[ -]?series|shows?|series|documentar(?:y|ies)|books?|games?|watch\w*|unwatched|seen)\b""").containsMatchIn(s)
        val status = if (!aboutMedia) null else when {
            consume("""\b(?:haven't|havent|have not|not yet|not) (?:watched|read|played|seen)\b|\b(?:unwatched|unread|pending)\b""") -> WatchStatus.PLANNED
            consume("""\b(?:currently )?(?:watching|reading|playing)\b""") -> WatchStatus.WATCHING
            consume("""\bdropped\b""") -> WatchStatus.DROPPED
            consume("""\bon hold\b""") -> WatchStatus.ON_HOLD
            consume("""\b(?:watched|completed|finished)\b""") -> WatchStatus.COMPLETED
            else -> null
        }

        var from: Long? = null
        var to: Long? = null
        when {
            consume("""\btoday\b""") -> from = startOfTodayMillis
            consume("""\byesterday\b""") -> { from = startOfTodayMillis - DAY; to = startOfTodayMillis }
            consume("""\b(?:last|past|this) week\b""") -> from = startOfTodayMillis - 7 * DAY
            consume("""\b(?:last|past|this) month\b""") -> from = startOfTodayMillis - 30 * DAY
            consume("""\b(?:last|past|this) year\b""") -> from = startOfTodayMillis - 365 * DAY
        }

        val favorites = consume("""\b(?:favou?rites?|starred)\b""")

        var kind: MediaKind? = null
        var category: Category? = null
        val kinds = listOf(
            """\banimes?\b""" to MediaKind.ANIME, """\bmovies?\b|\bfilms?\b""" to MediaKind.MOVIE,
            """\bweb[ -]?series\b""" to MediaKind.WEB_SERIES, """\b(?:tv )?(?:shows|series)\b""" to MediaKind.TV,
            """\bdocumentar(?:y|ies)\b""" to MediaKind.DOCUMENTARY, """\bbooks?\b""" to MediaKind.BOOK, """\bgames?\b""" to MediaKind.GAME,
        )
        if (status != null) {
            kind = kinds.firstOrNull { consume(it.first) }?.second
        }
        if (kind == null) {
            val categories = listOf(
                """\bpayments?\b""" to Category.PAYMENTS, """\bprogramming\b|\bcode\b""" to Category.PROGRAMMING,
                """\bchats?\b|\bconversations?\b""" to Category.CHATS, """\bshopping\b|\bproducts?\b""" to Category.SHOPPING,
                """\bwebsites?\b""" to Category.WEBSITES, """\btravel\b""" to Category.TRAVEL, """\bfood\b|\brecipes?\b""" to Category.FOOD,
                """\beducation\b|\bstudy\b""" to Category.EDUCATION, """\bdocuments?\b""" to Category.DOCUMENTS,
                """\bsocial(?: media)?\b""" to Category.SOCIAL, """\banimes?\b""" to Category.ANIME,
                """\bmovies?\b""" to Category.MOVIES, """\bgames?\b""" to Category.GAMES,
            )
            category = categories.firstOrNull { consume(it.first) }?.second
        }

        val terms = s.split(Regex("""[^\p{L}\p{M}\p{N}]+""")).filter { it.isNotEmpty() && it !in stop }.distinct().take(12)
        return SearchQuery(terms, category, kind, status, from, to, favorites)
    }
}
