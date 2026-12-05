package app.snapmind.core

import org.junit.Assert.*
import org.junit.Test

class LinksTest {
    private fun web(t: String) = LinkExtractor.extract(t).filter { it.type == LinkType.WEB }.map { it.value }

    @Test fun findsHttpAndTrimsPunctuation() =
        assertEquals(listOf("https://example.com/a?b=1"), web("See https://Example.com/a?b=1."))

    @Test fun bareDomainGetsHttps() = assertEquals(listOf("https://www.github.com/x/y"), web("visit www.github.com/x/y today"))

    @Test fun duplicatesCollapse() = assertEquals(1, web("https://example.com/ and www.example.com and example.com").size)

    @Test fun emailIsNotAlsoADomain() {
        val l = LinkExtractor.extract("mail me: A.User@Example.com")
        assertEquals(1, l.size)
        assertEquals(LinkType.EMAIL, l[0].type)
        assertEquals("a.user@example.com", l[0].value)
    }

    @Test fun phoneNumbers() {
        val l = LinkExtractor.extract("Call +91 98765 43210 now")
        assertEquals("+919876543210", l.single { it.type == LinkType.PHONE }.value)
    }

    @Test fun datesAndCardNumbersAreNotPhones() {
        assertTrue(LinkExtractor.extract("Date 12/05/2026 card 4111111111111111").none { it.type == LinkType.PHONE })
    }

    @Test fun dangerousSchemesAreDropped() {
        assertTrue(LinkExtractor.extract("javascript://alert(1) file:///etc/passwd intent://x#Intent;end").isEmpty())
    }

    @Test fun deepLinksAreKept() =
        assertEquals(LinkType.DEEP_LINK, LinkExtractor.extract("spotify://track/123").single().type)

    @Test fun fileNamesAreNotLinks() = assertTrue(web("open Main.kt and notes.txt").isEmpty())

    @Test fun invalidUrlsRejected() {
        assertNull(LinkExtractor.normalizeWeb("https://"))
        assertNull(LinkExtractor.normalizeWeb("https://bad..host.com"))
        assertNull(LinkExtractor.normalizeWeb("ftp://example.com"))
        assertNull(LinkExtractor.normalizeWeb("https://example.com:99999"))
    }

    @Test fun suspiciousLinksAreFlagged() {
        fun w(u: String) = UrlSafety.warnings(LinkExtractor.normalizeWeb(u)!!)
        assertTrue(w("https://google.com@evil.example/x").any { "@" in it })
        assertTrue(w("http://192.168.1.1/").size >= 2)
        assertTrue(w("https://xn--pple-43d.com").isNotEmpty())
        assertTrue(w("https://bit.ly/abc").isNotEmpty())
        assertTrue(w("https://example.com").isEmpty())
    }
}
