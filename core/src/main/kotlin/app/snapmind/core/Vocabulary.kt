package app.snapmind.core

enum class LearnStatus(val label: String) {
    NOT_LEARNED("Not learned"), LEARNING("Learning"), LEARNED("Learned");

    companion object { fun from(name: String?) = entries.firstOrNull { it.name == name } ?: NOT_LEARNED }
}

data class VocabCandidate(
    val word: String,
    val meaning: String,
    val partOfSpeech: String = "",
    val example: String = "",
    val synonyms: List<String> = emptyList(),
    val antonyms: List<String> = emptyList(),
    val pronunciation: String = "",
    val confidence: Confidence,
)

/**
 * Finds genuine vocabulary items ("word - meaning" pairs and dictionary-style blocks).
 * Ordinary sentences, UI text, times, prices, URLs and code never qualify.
 */
object VocabDetector {
    private val pair = Regex("""^\s*(?:[-•*·▪]|\d{1,3}[.)])?\s*([A-Za-z][A-Za-z'-]{1,24}(?: [A-Za-z][A-Za-z'-]{1,24}){0,2})\s*(?:\((n|v|adj|adv|noun|verb|adjective|adverb)\.?\))?\s*(?:[-–—:=]|->|→)\s*(.{3,160})$""", RegexOption.IGNORE_CASE)
    private val cue = Regex("""\b(vocab(?:ulary)?|word of the day|meaning|definition|synonyms?|antonyms?|flash ?cards?|idioms?)\b""", RegexOption.IGNORE_CASE)
    private val pos = Regex("""\b(noun|verb|adjective|adverb|n\.|v\.|adj\.|adv\.)\s""", RegexOption.IGNORE_CASE)
    private val pron = Regex("""[/\[]([^/\]\s][^/\]]{1,30})[/\]]""")
    private val syn = Regex("""synonyms?\s*[:\-]\s*(.+)""", RegexOption.IGNORE_CASE)
    private val ant = Regex("""antonyms?\s*[:\-]\s*(.+)""", RegexOption.IGNORE_CASE)
    private val ex = Regex("""^\s*(?:e\.g\.|example(?: sentence)?|eg)\s*[:\-]?\s*(.+)""", RegexOption.IGNORE_CASE)
    private val labels = setOf("meaning", "definition", "example", "synonym", "synonyms", "antonym", "antonyms", "note", "notes",
        "total", "price", "date", "time", "name", "status", "subject", "from", "to", "title", "episode", "season", "step", "tip", "warning", "error", "http", "https")
    private val stop = setOf("the", "and", "you", "are", "this", "that", "with", "for", "have", "not", "but", "was", "all", "can", "your")

    private fun words(list: String) = list.split(',', ';').map { it.trim().trim('.') }.filter { it.isNotEmpty() && it.length <= 30 }.take(8)

    fun detect(text: String): List<VocabCandidate> {
        if (text.isBlank() || text.length > 20_000) return emptyList()
        val lines = text.lines()
        val hasCue = cue.containsMatchIn(text)
        val raw = mutableListOf<Pair<Int, VocabCandidate>>()
        lines.forEachIndexed { i, line ->
            val m = pair.matchEntire(line.trim()) ?: return@forEachIndexed
            val word = m.groupValues[1].trim()
            val meaning = m.groupValues[3].trim()
            val first = word.lowercase().substringBefore(' ')
            if (first in labels || word.lowercase() in stop || LinkExtractor.extract(line).isNotEmpty()) return@forEachIndexed
            if (meaning.count { it.isLetter() } < 3 || meaning.firstOrNull()?.isDigit() == true && meaning.count { it.isLetter() } < 6) return@forEachIndexed
            // A genuine entry is a short term; a long left side is a sentence fragment.
            if (word.split(' ').size > 3) return@forEachIndexed
            var partOfSpeech = m.groupValues[2].lowercase()
            if (partOfSpeech.isEmpty()) partOfSpeech = pos.find("$meaning ")?.groupValues?.get(1)?.lowercase()?.trimEnd('.') ?: ""
            raw += i to VocabCandidate(word, meaning, partOfSpeech, confidence = Confidence.LOW)
        }
        if (raw.isEmpty()) return emptyList()
        // One stray "x: y" line is not vocabulary unless the page says it is.
        if (raw.size < 2 && !hasCue) return emptyList()
        return raw.map { (idx, c) ->
            val following = lines.drop(idx + 1).take(4)
            val example = following.firstNotNullOfOrNull { ex.matchEntire(it.trim())?.groupValues?.get(1)?.trim() } ?: ""
            val syns = following.firstNotNullOfOrNull { syn.find(it)?.groupValues?.get(1) }?.let(::words) ?: emptyList()
            val ants = following.firstNotNullOfOrNull { ant.find(it)?.groupValues?.get(1) }?.let(::words) ?: emptyList()
            val pr = pron.find(lines[idx])?.groupValues?.get(1)?.trim() ?: ""
            val conf = when {
                raw.size >= 3 && hasCue -> Confidence.HIGH
                raw.size >= 2 || hasCue -> Confidence.MEDIUM
                else -> Confidence.LOW
            }
            c.copy(example = example, synonyms = syns, antonyms = ants, pronunciation = pr, confidence = conf)
        }.distinctBy { it.word.lowercase() }
    }
}
