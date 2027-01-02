package app.snapmind.core

enum class NoteKind(val label: String) {
    GENERAL("General note"), SHOPPING("Shopping"), EDUCATION("Education"),
    PROGRAMMING("Programming"), TRAVEL("Travel"), CONVERSATION("Conversation"), PAYMENT("Payment"),
    QUICK("Quick note"), CHECKLIST("Checklist"), VOCABULARY("Vocabulary"), STUDY("Study"), LINK("Link"), IDEAS("Idea"), CUSTOM("Custom");

    companion object {
        fun from(name: String?): NoteKind = entries.firstOrNull { it.name == name } ?: GENERAL
    }
}

data class NoteDraft(val kind: NoteKind, val title: String, val body: String, val items: List<String> = emptyList())

data class Analysis(
    val category: Category,
    val tags: List<String>,
    val links: List<DetectedLink>,
    val watch: WatchDetection?,
    val note: NoteDraft?,
)

object ScreenshotAnalyzer {
    fun analyze(text: String, fileName: String = ""): Analysis {
        val watch = WatchDetector.detect(text)
        val category = Categorizer.classify(text, fileName, watch).category
        val links = LinkExtractor.extract(text)
        // A watch list becomes watch entries, not a second free-form note.
        val note = if (watch != null && (watch.titles.size >= 2 || watch.heading != null || watch.note != null)) null else NoteGenerator.generate(text, category, links)
        return Analysis(category, Categorizer.tags(text, category), links, watch, note)
    }
}

object NoteGenerator {
    fun generate(text: String, category: Category, links: List<DetectedLink> = LinkExtractor.extract(text)): NoteDraft? {
        val lines = Noise.content(Extractors.meaningfulLines(text))
        if (lines.isEmpty()) return null
        val heading = Extractors.heading(text)?.takeUnless(Noise::isFiller) ?: lines.first().take(80)
        val webLinks = links.filter { it.type == LinkType.WEB }.map { it.value }
        val prices = Extractors.prices(text)
        val dates = Extractors.dates(text)
        val points = lines.filter(Extractors::isListLine).map(Extractors::stripBullet).filter { it.isNotEmpty() }
        // Automatic notes are a headline plus a short gist, never a dump of everything that was recognised.
        val gist = NoteFacts.details(lines, heading, 4)

        fun body(vararg sections: Pair<String, List<String>>) = sections
            .filter { it.second.isNotEmpty() }
            .joinToString("\n\n") { (name, values) -> "$name:\n" + values.joinToString("\n") }

        return when (category) {
            Category.SHOPPING -> NoteDraft(
                NoteKind.SHOPPING, heading,
                body("Product (check this)" to listOf(heading), "Prices seen" to prices.take(5), "Store" to webLinks.mapNotNull { LinkExtractor.normalizeWeb(it)?.domain }.distinct(), "Links" to webLinks,
                    "Details" to NoteFacts.fields(lines, "size", "colour", "color", "seller", "delivery", "model")),
                items = listOf("Buy: $heading"),
            )
            Category.PROGRAMMING -> {
                val code = text.lines().filter(::looksLikeCode)
                NoteDraft(NoteKind.PROGRAMMING, heading, body("Language (guess)" to listOfNotNull(language(text)), "Code" to code.take(80), "Links" to webLinks, "Summary" to if (code.isEmpty()) gist else emptyList()))
            }
            Category.EDUCATION -> NoteDraft(NoteKind.EDUCATION, heading, if (points.size >= 2) points.take(8).joinToString("\n") else Summary.brief(gist))
            Category.TRAVEL -> {
                val refs = Regex("""\b(?:PNR|Booking (?:ID|Ref(?:erence)?)|Confirmation(?: (?:No|Code))?)\b\s*[:#\-]?\s*([A-Z0-9]{5,14})\b""", RegexOption.IGNORE_CASE).findAll(text).map { it.value }.toList()
                NoteDraft(NoteKind.TRAVEL, heading, body("Booking" to refs, "Dates" to dates, "Links" to webLinks, "Recognised text" to lines))
            }
            Category.CHATS -> NoteDraft(NoteKind.CONVERSATION, "Conversation: $heading", body("Dates" to dates, "Links" to webLinks, "Conversation" to lines))
            Category.PAYMENTS -> NoteDraft(NoteKind.PAYMENT, heading, body(
                "Status" to NoteFacts.matching(lines, "payment successful", "paid", "debited", "credited", "pending", "failed"),
                "Recipient" to NoteFacts.fields(lines, "paid to", "payee", "merchant", "recipient"),
                "Amounts" to prices, "Dates" to dates,
                "Reference" to NoteFacts.fields(lines, "transaction id", "utr", "reference", "payment id"),
            ).ifEmpty { body("Details" to gist) })
            Category.FOOD -> NoteDraft(NoteKind.GENERAL, heading, body(
                "Ingredients" to NoteFacts.section(lines, "ingredients", "method", "instructions", "directions", "steps"),
                "Method" to NoteFacts.section(lines, "method", "instructions", "directions", "steps"),
                "Details" to gist,
            ), items = points.take(30))
            Category.WEBSITES -> NoteDraft(NoteKind.LINK, heading, listOf(Summary.brief(gist), webLinks.joinToString("\n")).filter { it.isNotBlank() }.joinToString("\n\n"))
            Category.DOCUMENTS -> NoteDraft(NoteKind.GENERAL, heading, body(
                "Dates" to dates, "Details" to gist, "Links" to webLinks,
            ), items = points.take(30))
            else -> {
                // Too little text is noise, not a note.
                if (lines.sumOf { it.length } < 20) null
                else NoteDraft(NoteKind.GENERAL, heading, listOf(Summary.brief(gist), webLinks.joinToString("\n")).filter { it.isNotBlank() }.joinToString("\n\n"), items = points.take(30))
            }
        }
    }

    private fun looksLikeCode(line: String): Boolean {
        val t = line.trim()
        return t.isNotEmpty() && (t.endsWith(";") || t.endsWith("{") || t == "}" || t.startsWith("//") || t.startsWith("#include") ||
            Regex("""^(?:def|fun|class|import|const|let|var|val|public|private|return|if \(|for \()\b""").containsMatchIn(t) || "=>" in t)
    }

    fun language(text: String): String? = listOf(
        "Java" to """public static void|System\.out\.|import java\.""",
        "Kotlin" to """\bfun \w+\(|\bval \w+\s*=|import kotlin""",
        "Python" to """\bdef \w+\(.*\):|^\s*import \w+$|print\(f?["']|Traceback""",
        "JavaScript" to """console\.log|\bconst \w+\s*=.*=>|require\(['"]""",
        "C/C++" to """#include\s*<|std::""",
        "SQL" to """\bSELECT\b.+\bFROM\b""",
        "HTML" to """</?(?:div|html|body|span)\b""",
    ).firstOrNull { Regex(it.second, RegexOption.MULTILINE).containsMatchIn(text) }?.first
}

/**
 * Generated and user-written text are stored apart. Re-analysis may only ever replace the generated
 * part, and the user's text, once present, is always what is shown.
 */
data class NoteContent(val generated: String, val userText: String?) {
    val visible: String get() = userText ?: generated
    val isEdited: Boolean get() = userText != null
    val hasNewerGeneratedText: Boolean get() = userText != null && userText != generated

    fun regenerate(newGenerated: String): NoteContent = copy(generated = newGenerated)
    fun edit(text: String): NoteContent = copy(userText = text)
    fun revert(): NoteContent = copy(userText = null)

    companion object {
        /** Appends only lines that are not already present, preserving order. */
        fun mergeGenerated(old: String, addition: String): String {
            val seen = old.lines().map { it.trim().lowercase() }.toHashSet()
            val fresh = addition.lines().filter { it.isNotBlank() && seen.add(it.trim().lowercase()) }
            return if (fresh.isEmpty()) old else (old.trimEnd() + "\n" + fresh.joinToString("\n")).trim()
        }
    }
}
