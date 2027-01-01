package app.snapmind.core

import java.text.Normalizer

enum class MediaKind(val label: String, val listName: String) {
    ANIME("Anime", "Anime Watchlist"), MOVIE("Movie", "Movies"), TV("TV show", "TV Shows"),
    WEB_SERIES("Web series", "Web Series"), DOCUMENTARY("Documentary", "Documentaries"),
    BOOK("Book", "Books"), GAME("Game", "Games");

    companion object {
        fun from(name: String?): MediaKind = entries.firstOrNull { it.name == name } ?: MOVIE
    }
}

/** Only the user ever moves an entry away from [PLANNED]. Legacy 0.1 names are still understood. */
enum class WatchStatus(val label: String) {
    PLANNED("Planned"), WATCHING("Watching"), COMPLETED("Completed"), ON_HOLD("On hold"), DROPPED("Dropped");

    companion object {
        fun from(name: String?): WatchStatus = when (name) {
            "UNWATCHED" -> PLANNED
            "WATCHED" -> COMPLETED
            else -> entries.firstOrNull { it.name == name } ?: PLANNED
        }
    }
}

object TitleNormalizer {
    private val year = Regex("""[(\[]\s*(?:19|20)\d{2}(?:\s*[-–]\s*(?:(?:19|20)\d{2})?)?\s*[)\]]""")
    private val season = Regex("""\b(?:season|s)\s*\d{1,2}\b|\bfinal season\b""", RegexOption.IGNORE_CASE)
    private val rating = Regex("""(?:[⭐★]+\s*)?\b\d(?:\.\d)?\s*/\s*10\b|[⭐★]+(?:\s*\d(?:\.\d)?)?""")

    /** Removes list decoration, ratings and release years but keeps the title readable. */
    fun clean(line: String): String = Extractors.stripBullet(line)
        .replace(rating, " ")
        .replace(year, " ")
        .replace(Regex("""\s+[-–—|:]\s*(?:watch|must watch|recommended)\b.*$""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s+"""), " ")
        .trim(' ', '-', '–', '—', '|', ':', ',', '.', '"', '\'', '“', '”')

    /** Comparison key: case, accents, punctuation, a leading article and season markers are ignored. */
    fun key(title: String): String {
        val base = Normalizer.normalize(clean(title), Normalizer.Form.NFD)
            // Only Latin accents are folded. Marks in other scripts change the word ("が" is not "か").
            .replace(Regex("""(?<=[a-zA-Z])[\u0300-\u036F]+"""), "")
            .lowercase()
            .replace("&", " and ")
            .replace(season, " ")
            .replace(Regex("""['’]"""), "")
            .replace(Regex("""[^\p{L}\p{M}\p{N}]+"""), " ")
            .let { Normalizer.normalize(it, Normalizer.Form.NFC) }
            .trim()
            .removePrefix("the ")
        return KnownTitles.aliases[base] ?: base
    }

    fun similarity(a: String, b: String): Double {
        if (a == b) return 1.0
        val max = maxOf(a.length, b.length)
        if (max == 0) return 1.0
        return 1.0 - levenshtein(a, b).toDouble() / max
    }

    private fun levenshtein(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            prev = cur.also { cur = prev }
        }
        return prev[b.length]
    }

    /** "Toy Story 2" and "Toy Story 3" (or "Rocky" and "Rocky II") are different works. */
    fun sequelMarkersDiffer(a: String, b: String): Boolean {
        fun markers(s: String) = s.split(' ').filter { w -> w.all(Char::isDigit) || w in setOf("ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x") }
        return markers(a) != markers(b)
    }
}

data class ExistingTitle(val id: Long, val key: String, val kind: MediaKind)

sealed interface TitleMatch {
    data class Same(val id: Long) : TitleMatch
    /** Close enough to be suspicious, not close enough to merge without asking. */
    data class Uncertain(val id: Long, val similarity: Double) : TitleMatch
    data object New : TitleMatch
}

object TitleMatcher {
    private const val ASK_ABOVE = 0.80

    fun match(title: String, kind: MediaKind, existing: List<ExistingTitle>): TitleMatch {
        val key = TitleNormalizer.key(title)
        val screen = setOf(MediaKind.MOVIE, MediaKind.TV, MediaKind.WEB_SERIES, MediaKind.DOCUMENTARY)
        fun compatible(k: MediaKind) = k == kind || (k in screen && kind in screen) ||
            // A title already filed as anime wins over a generic "movie" guess.
            (k == MediaKind.ANIME && kind in screen) || (kind == MediaKind.ANIME && k in screen)
        val pool = existing.filter { compatible(it.kind) }
        pool.filter { it.key == key }.let { same ->
            if (same.isNotEmpty()) return TitleMatch.Same((same.firstOrNull { it.kind == kind } ?: same.first()).id)
        }
        // Spacing differences are a very common OCR error.
        pool.firstOrNull { it.key.replace(" ", "") == key.replace(" ", "") }?.let { return TitleMatch.Same(it.id) }
        val best = pool.filterNot { TitleNormalizer.sequelMarkersDiffer(it.key, key) }
            .map { it to TitleNormalizer.similarity(it.key, key) }
            .maxByOrNull { it.second } ?: return TitleMatch.New
        return if (key.length >= 5 && best.second >= ASK_ABOVE) TitleMatch.Uncertain(best.first.id, best.second) else TitleMatch.New
    }
}
