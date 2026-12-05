package app.snapmind.core

enum class LinkType { WEB, DEEP_LINK, EMAIL, PHONE }

data class DetectedLink(
    val type: LinkType,
    /** Normalised value, suitable for de-duplication and for opening. */
    val value: String,
    /** Text exactly as it appeared. */
    val raw: String,
    /** Host for web links, mail domain for e-mail, null otherwise. */
    val domain: String?,
)

object LinkExtractor {
    private val schemeUrl = Regex("""\b([a-zA-Z][a-zA-Z0-9+.\-]{1,30})://[^\s<>"'`|]+""")
    private val email = Regex("""\b[A-Za-z0-9._%+\-]+@[A-Za-z0-9\-]+(?:\.[A-Za-z0-9\-]+)*\.[A-Za-z]{2,24}\b""")
    private val bareDomain = Regex(
        """(?<![@\w./\-])((?:www\.)?(?:[a-zA-Z0-9](?:[a-zA-Z0-9\-]{0,61}[a-zA-Z0-9])?\.)+""" +
            """(?:com|org|net|io|in|co|dev|app|ai|edu|gov|info|me|tv|xyz|uk|de|jp|ly|gg))(?![\w\-@])(?:/[^\s<>"'`|]*)?""",
    )
    private val phone = Regex("""(?<![\w.])(\+?\d[\d \-()]{7,17}\d)(?![\w.])""")
    private val blockedSchemes = setOf("javascript", "data", "file", "content", "intent", "vbscript")

    fun extract(text: String): List<DetectedLink> {
        val found = LinkedHashMap<String, DetectedLink>()
        val taken = mutableListOf<IntRange>()
        fun overlaps(r: IntRange) = taken.any { it.first <= r.last && r.first <= it.last }
        fun add(link: DetectedLink, range: IntRange) {
            taken += range
            found.putIfAbsent(dedupeKey(link), link)
        }

        for (m in schemeUrl.findAll(text)) {
            val raw = trimTrailing(m.value)
            val scheme = m.groupValues[1].lowercase()
            taken += m.range
            if (scheme in blockedSchemes) continue
            if (scheme == "http" || scheme == "https") {
                val url = normalizeWeb(raw) ?: continue
                found.putIfAbsent(dedupeKey(url), url)
            } else {
                val link = DetectedLink(LinkType.DEEP_LINK, raw, raw, null)
                found.putIfAbsent(dedupeKey(link), link)
            }
        }
        for (m in email.findAll(text)) {
            if (overlaps(m.range)) continue
            val v = m.value.lowercase()
            add(DetectedLink(LinkType.EMAIL, v, m.value, v.substringAfter('@')), m.range)
        }
        for (m in bareDomain.findAll(text)) {
            if (overlaps(m.range)) continue
            val raw = trimTrailing(m.value)
            val link = normalizeWeb("https://$raw") ?: continue
            add(link.copy(raw = raw), m.range)
        }
        for (m in phone.findAll(text)) {
            if (overlaps(m.range)) continue
            val raw = m.value.trim()
            val digits = raw.filter(Char::isDigit)
            if (digits.length !in 10..15) continue
            // 13+ digits without a leading "+" is more likely a card or order number.
            if (!raw.startsWith("+") && digits.length > 12) continue
            if (raw.count { it == ' ' } > 3) continue
            val v = (if (raw.startsWith("+")) "+" else "") + digits
            add(DetectedLink(LinkType.PHONE, v, raw, null), m.range)
        }
        return found.values.toList()
    }

    /** Validates and normalises a web URL; returns null when it is not a plausible one. */
    fun normalizeWeb(input: String): DetectedLink? {
        val s = input.trim()
        val sep = s.indexOf("://")
        if (sep < 0) return null
        val scheme = s.substring(0, sep).lowercase()
        if (scheme != "http" && scheme != "https") return null
        val rest = s.substring(sep + 3)
        val end = rest.indexOfAny(charArrayOf('/', '?', '#')).let { if (it < 0) rest.length else it }
        val authority = rest.substring(0, end)
        val tail = rest.substring(end)
        if (authority.isEmpty() || s.any { it.isWhitespace() }) return null
        val userInfo = if ('@' in authority) authority.substringBeforeLast('@') + "@" else ""
        val hostPort = authority.substringAfterLast('@')
        val host = hostPort.substringBefore(':').lowercase().trimEnd('.')
        val port = if (':' in hostPort) ":" + hostPort.substringAfter(':') else ""
        if (host.isEmpty() || '.' !in host && host != "localhost") return null
        if (host.startsWith(".") || ".." in host) return null
        if (host.any { !(it.isLetterOrDigit() || it == '-' || it == '.' || it == '_') }) return null
        if (port.isNotEmpty() && port.drop(1).toIntOrNull()?.let { it in 1..65535 } != true) return null
        val url = "$scheme://$userInfo$host$port$tail"
        return DetectedLink(LinkType.WEB, url, input, host)
    }

    fun dedupeKey(link: DetectedLink): String = when (link.type) {
        LinkType.WEB -> "web:" + link.value.substringAfter("://").removePrefix("www.").trimEnd('/')
        else -> link.type.name + ":" + link.value
    }

    private fun trimTrailing(s: String): String {
        var r = s.trimEnd('.', ',', ';', ':', '!', '?', '"', '\'', '…')
        while (r.isNotEmpty() && (r.last() == ')' && r.count { it == '(' } < r.count { it == ')' } || r.last() == ']' || r.last() == '}')) {
            r = r.dropLast(1).trimEnd('.', ',', ';', ':')
        }
        return r
    }
}

/** Heuristic warnings shown before a link is opened. An empty list does not mean a link is safe. */
object UrlSafety {
    private val shorteners = setOf("bit.ly", "tinyurl.com", "t.co", "goo.gl", "is.gd", "ow.ly", "cutt.ly", "rb.gy", "shorturl.at")

    fun warnings(link: DetectedLink): List<String> {
        if (link.type == LinkType.DEEP_LINK) return listOf("Opens another app")
        if (link.type != LinkType.WEB) return emptyList()
        val host = link.domain ?: return listOf("No recognisable domain")
        val out = mutableListOf<String>()
        if (link.value.startsWith("http://")) out += "Not encrypted (http)"
        if (link.value.substringAfter("://").substringBefore('/').contains('@')) out += "Contains '@' before the real domain"
        if (host.split('.').any { it.startsWith("xn--") } || host.any { it.code > 127 }) out += "Uses international characters that can imitate other sites"
        if (Regex("""\d{1,3}(\.\d{1,3}){3}""").matches(host)) out += "Uses a raw IP address"
        if (host.removePrefix("www.") in shorteners) out += "Shortened link hides its destination"
        if (host.count { it == '.' } >= 4) out += "Unusually many subdomains"
        return out
    }
}
