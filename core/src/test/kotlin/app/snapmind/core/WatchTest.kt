package app.snapmind.core

import org.junit.Assert.*
import org.junit.Test

class WatchTest {
    @Test fun bareAnimeListFromTheBrief() {
        val d = WatchDetector.detect("Attack on Titan\nDeath Note\nDemon Slayer")!!
        assertEquals(MediaKind.ANIME, d.kind)
        assertEquals(listOf("Attack on Titan", "Death Note", "Demon Slayer"), d.titles.map { it.title })
        assertTrue(d.titles.all { it.confidence == Confidence.HIGH })
    }

    @Test fun numberedListUnderHeadingPicksUpUnknownTitles() {
        val d = WatchDetector.detect("10:42\nTop 5 movies to watch\n1. The Quiet Harbour (2021)\n2) Inception 8.8/10\n3. Paper Lanterns\nLike\nReply")!!
        assertEquals(listOf("The Quiet Harbour", "Inception", "Paper Lanterns"), d.titles.map { it.title })
        assertEquals(Confidence.MEDIUM, d.titles[0].confidence)
        assertEquals(Confidence.HIGH, d.titles[1].confidence)
    }

    @Test fun ocrDamageStillMatchesKnownTitle() =
        assertEquals("Attack on Titan", WatchDetector.detect("Anime to watch\n• Attack on Titarn\n• Death Note")!!.titles[0].title)

    @Test fun ordinaryTextIsIgnored() {
        assertNull(WatchDetector.detect("Meeting moved to Friday\nPlease bring the report\nThanks"))
        assertNull(WatchDetector.detect("Payment successful\nPaid to Ravi\n₹450"))
    }

    @Test fun singleCommonWordIsNotATitle() = assertNull(WatchDetector.detect("Dark\nSettings\nDisplay"))

    @Test fun bookList() {
        val d = WatchDetector.detect("Books to read\n- Sapiens\n- Deep Work")!!
        assertEquals(MediaKind.BOOK, d.kind)
        assertEquals(2, d.titles.size)
    }

    @Test fun keysIgnoreCaseYearSeasonAndAliases() {
        val k = TitleNormalizer.key("Attack on Titan")
        assertEquals(k, TitleNormalizer.key("ATTACK ON TITAN (2013)"))
        assertEquals(k, TitleNormalizer.key("Attack on Titan Season 2"))
        assertEquals(k, TitleNormalizer.key("Shingeki no Kyojin"))
    }

    private fun existing(vararg t: Pair<String, MediaKind>) = t.mapIndexed { i, p -> ExistingTitle(i + 1L, TitleNormalizer.key(p.first), p.second) }

    @Test fun fiveSightingsOfOneAnimeMatchOneEntry() {
        val have = existing("Death Note" to MediaKind.ANIME)
        listOf("Death Note", "DEATH NOTE", "1. Death Note", "Death  Note (2006)", "DeathNote").forEach {
            assertEquals(it, TitleMatch.Same(1), TitleMatcher.match(it, MediaKind.ANIME, have))
        }
    }

    @Test fun closeSpellingAsksInsteadOfMerging() =
        assertTrue(TitleMatcher.match("Death Nole", MediaKind.ANIME, existing("Death Note" to MediaKind.ANIME)) is TitleMatch.Uncertain)

    @Test fun sequelsStaySeparate() {
        assertEquals(TitleMatch.New, TitleMatcher.match("Toy Story 3", MediaKind.MOVIE, existing("Toy Story 2" to MediaKind.MOVIE)))
        assertEquals(TitleMatch.New, TitleMatcher.match("Rocky II", MediaKind.MOVIE, existing("Rocky" to MediaKind.MOVIE)))
    }

    @Test fun sameNameBookAndMovieStaySeparate() =
        assertEquals(TitleMatch.New, TitleMatcher.match("Dune", MediaKind.BOOK, existing("Dune" to MediaKind.MOVIE)))
}
