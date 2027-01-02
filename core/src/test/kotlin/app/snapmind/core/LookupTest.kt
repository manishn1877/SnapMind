package app.snapmind.core

import org.junit.Assert.*
import org.junit.Test

class LookupTest {
    private fun line(t: String, y: Float) = OcrLine(t, 0.05f, y, 0.5f, y + 0.02f)

    @Test fun mergedStatusBarAndSpeedAreDropped() {
        val text = ScreenTextCleaner.cleanText(listOf(line("7:19 13.0KB/s", 0.01f), line("1:03 Vo LTE 5G 82%", 0.02f), line("13 kbps", 0.5f), line("Quiet harbour at dawn", 0.3f)))
        assertEquals("Quiet harbour at dawn", text)
    }

    @Test fun socialButtonsAreNotContent() {
        assertEquals(listOf("A story about the sea"), Noise.content(listOf("Reply", "1,204 likes", "2w", "Follow", "Add a comment…", "Wi-Fi", "Summary:", "A story about the sea")))
    }

    @Test fun onlyPlausibleNamesAreSearched() {
        val c = Lookup.candidates("Top movies to watch\n1. Paper Lanterns (2019)\nReply\n24 likes\nthis one changed my whole week honestly.")
        assertTrue(c.any { it.name == "Paper Lanterns" && it.sure })
        assertFalse(c.any { it.name == "Reply" })
        assertTrue(Lookup.candidates("one\ntwo words here\nThree\nFour Five\nSix Seven").isEmpty())
    }

    @Test fun aShopPageIsNotAFilmListAndPlanSpeedsStay() {
        assertTrue(Lookup.candidates("Apple Watch Series 9\nMidnight\nStarlight\nAdd to bag\nFree delivery").none { it.sure })
        assertEquals("100 Mbps", ScreenTextCleaner.cleanText(listOf(line("100 Mbps", 0.5f))))
    }

    @Test fun exactNameAndDescriptionDecideTheKind() {
        val pages = listOf(Lookup.Page("Paper Lanterns (soundtrack)", "2019 soundtrack album"), Lookup.Page("Paper Lanterns (film)", "2019 film by someone"))
        assertEquals(MediaKind.MOVIE, Lookup.match("Paper Lanterns", pages)!!.kind)
        assertNull(Lookup.match("Paper", pages))
        assertEquals(MediaKind.ANIME, Lookup.kindOf("Japanese anime television series"))
        assertEquals(MediaKind.TV, Lookup.kindOf("American drama television series"))
        assertNull(Lookup.kindOf("American film director"))
        assertEquals(2, Summary.sentences(Lookup.noteFor(Lookup.match("Paper Lanterns", pages)!!)).size)
    }

    @Test fun oneWordScreenshot() {
        assertEquals("serendipity", Lookup.soleWord("Word of the day\nSerendipity\nShare"))
        assertNull(Lookup.soleWord("we went home\nthen slept"))
    }
}
