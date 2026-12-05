package app.snapmind.core

import org.junit.Assert.*
import org.junit.Test

class SearchTest {
    private val day = 86_400_000L
    private fun p(s: String) = SearchQueryParser.parse(s, 100 * day + 5, 100 * day)

    @Test fun unwatchedAnime() {
        val q = p("Find the anime I haven't watched.")
        assertEquals(MediaKind.ANIME, q.mediaKind)
        assertEquals(WatchStatus.UNWATCHED, q.status)
        assertTrue(q.terms.isEmpty())
    }

    @Test fun completedMovies() {
        val q = p("Find all movies marked completed.")
        assertEquals(MediaKind.MOVIE, q.mediaKind)
        assertEquals(WatchStatus.WATCHED, q.status)
    }

    @Test fun payments() = assertEquals(Category.PAYMENTS, p("Show screenshots containing payment information.").category)

    @Test fun websiteLastWeek() {
        val q = p("Find the website I saved last week.")
        assertEquals(Category.WEBSITES, q.category)
        assertEquals(93 * day, q.fromMillis)
    }

    @Test fun programmingAboutJava() {
        val q = p("Show programming screenshots about Java.")
        assertEquals(Category.PROGRAMMING, q.category)
        assertEquals(listOf("java"), q.terms)
        assertEquals("java*", q.ftsExpression())
    }

    @Test fun operatorsCannotBeInjected() {
        val e = p("foo\" OR bar* -baz (x)").ftsExpression()!!
        assertTrue(e.split(' ').all { Regex("[\\p{L}\\p{N}]+\\*").matches(it) })
    }

    @Test fun blankQuery() = assertNull(p("   ").ftsExpression())
}
