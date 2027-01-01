package app.snapmind.core

/** Keeps automatic notes short. */
object Summary {
    private val boundary = Regex("""(?<=[.!?。！？])\s+(?=[\p{Lu}\p{Lo}0-9"“])""")

    fun sentences(text: String): List<String> = text.trim().split(boundary).map { it.trim() }.filter { it.isNotEmpty() }

    /** The first two sentences of [lines]; wrapped lines are joined first, and very long ones are cut at a word. */
    fun brief(lines: List<String>): String {
        val joined = lines.joinToString(" ") { it.trim() }.replace(Regex("\\s+"), " ")
        return sentences(joined).take(2).joinToString(" ") { cut(it) }
    }

    fun cut(sentence: String, max: Int = 200): String =
        if (sentence.length <= max) sentence else sentence.take(max).substringBeforeLast(' ').trimEnd(',', ';', ':') + "…"
}
