package app.snapmind.core

/** Where a piece of data came from. Shown next to generated content so users can review it. */
enum class DataSource(val label: String) {
    USER("You"), OCR("OCR"), AI("On-device AI"), IMPORTED("Imported");

    companion object { fun from(name: String?) = entries.firstOrNull { it.name == name } ?: USER }
}

enum class ReviewReason { LOW_CONFIDENCE, AMBIGUOUS, POSSIBLE_DUPLICATE }

data class ClassificationResult(
    val category: Category,
    /** 0.0–1.0. */
    val confidence: Double,
    val runnerUp: Category?,
    val review: ReviewReason?,
    /** True when a stored user correction decided the category. */
    val fromCorrection: Boolean = false,
)

/** What the user said about a particular screenshot or title; future processing must respect it. */
data class Correction(val key: String, val category: Category)

object ConfidenceModel {
    /** Maps the integer rule score to a 0..1 confidence; two close scores lower it. */
    fun score(best: Int, second: Int): Double {
        if (best <= 0) return 0.0
        val base = (best / (best + 3.0)).coerceIn(0.0, 0.95)
        val margin = (best - second).toDouble() / best
        return (base * (0.5 + 0.5 * margin)).coerceIn(0.0, 0.95)
    }

    fun classify(
        text: String, fileName: String = "", watch: WatchDetection? = null,
        corrections: Map<String, Category> = emptyMap(), correctionKey: String? = null,
        threshold: Double = 0.5,
    ): ClassificationResult {
        correctionKey?.let { k -> corrections[k]?.let { return ClassificationResult(it, 1.0, null, null, true) } }
        val ranked = Categorizer.rank(text, fileName, watch)
        val best = ranked.firstOrNull()
        if (best == null || best.score < Categorizer.THRESHOLD) {
            return ClassificationResult(Category.OTHER, 0.0, null, null)
        }
        val second = ranked.getOrNull(1)
        val conf = score(best.score, second?.score ?: 0)
        val close = second != null && second.score >= Categorizer.THRESHOLD && best.score - second.score <= 1
        val review = when {
            close -> ReviewReason.AMBIGUOUS
            conf < threshold -> ReviewReason.LOW_CONFIDENCE
            else -> null
        }
        return ClassificationResult(best.category, conf, second?.category?.takeIf { close }, review)
    }

    /** Whether a detected title should wait in the review queue instead of being added straight away. */
    fun titleNeedsReview(c: Confidence, threshold: Double = 0.5): Boolean = when (c) {
        Confidence.HIGH -> false
        Confidence.MEDIUM -> threshold > 0.7
        Confidence.LOW -> true
    }
}

/**
 * Decides whether a screenshot deserves an automatic note. Only screenshots that are clearly *about* one
 * thing (a shopping list, a code snippet, a trip plan, study material) qualify. Chats, payments, social media,
 * times and general text never do: the text stays searchable in the gallery instead.
 */
object AutoNotePolicy {
    /** These never become automatic notes: private chats, money, social feeds and games. The text stays searchable instead. */
    private val blocked = setOf(Category.CHATS, Category.PAYMENTS, Category.SOCIAL, Category.GAMES, Category.VOCABULARY,
        Category.ANIME, Category.MOVIES, Category.TV)
    const val MIN_CONFIDENCE = 0.3 // for a detected category; plain text with no category at all (OTHER) has confidence 0 by design

    fun allows(category: Category, confidence: Double): Boolean = category !in blocked && (category == Category.OTHER || confidence >= MIN_CONFIDENCE)

    /** Watch categories are handled by the watchlist; their screenshots are tucked into the Watch album. */
    fun isWatch(category: Category) = category == Category.ANIME || category == Category.MOVIES || category == Category.TV
}
