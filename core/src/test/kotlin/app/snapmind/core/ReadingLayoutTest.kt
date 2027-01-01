package app.snapmind.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingLayoutTest {
    private fun l(t: String, x: Float, y: Float, w: Float = 0.4f, h: Float = 0.02f) = OcrLine(t, x, y, x + w, y + h)

    @Test fun twoColumnsAreReadOneAfterTheOther() {
        val lines = (0..2).flatMap { i ->
            listOf(l("left column line number $i", 0.05f, 0.3f + i * 0.03f), l("right column line number $i", 0.55f, 0.301f + i * 0.03f))
        }
        val heading = l("A headline across the whole page", 0.05f, 0.2f, 0.9f)
        assertEquals(
            listOf(heading.text) + (0..2).map { "left column line number $it" } + (0..2).map { "right column line number $it" },
            ReadingLayout.order(lines + heading).map { it.text },
        )
    }

    @Test fun tableRowsStayTogetherEvenWhenTheRightCellSitsSlightlyHigher() {
        val lines = listOf(
            l("Tea", 0.05f, 0.300f, 0.1f), l("20", 0.7f, 0.298f, 0.1f),
            l("Coffee", 0.05f, 0.340f, 0.15f), l("35", 0.7f, 0.338f, 0.1f),
            l("Juice", 0.05f, 0.380f, 0.12f), l("50", 0.7f, 0.378f, 0.1f),
        )
        assertEquals(listOf("Tea", "20", "Coffee", "35", "Juice", "50"), ReadingLayout.order(lines).map { it.text })
        assertEquals(TextBlock(BlockType.TABLE_ROW, "Tea  |  20"), ReadingLayout.blocks(lines).first())
    }

    @Test fun wrappedLinesBecomeOneParagraphAndHyphensAreJoined() {
        val blocks = ReadingLayout.blocks(
            listOf(
                l("Reading", 0.05f, 0.10f, 0.4f, 0.04f),
                l("Screenshots often wrap a long sen-", 0.05f, 0.20f, 0.9f),
                l("tence over several lines.", 0.05f, 0.225f, 0.6f),
                l("A new paragraph starts after a gap.", 0.05f, 0.30f, 0.9f),
                l("- first point", 0.05f, 0.36f, 0.3f),
            ),
        )
        assertEquals(
            listOf(
                TextBlock(BlockType.HEADING, "Reading"),
                TextBlock(BlockType.PARAGRAPH, "Screenshots often wrap a long sentence over several lines."),
                TextBlock(BlockType.PARAGRAPH, "A new paragraph starts after a gap."),
                TextBlock(BlockType.LIST_ITEM, "- first point"),
            ),
            blocks,
        )
    }

    @Test fun codeKeepsItsLinesIndentationAndBraces() {
        val lines = listOf(
            l("class A {", 0.05f, 0.20f, 0.18f), l("void f() {", 0.13f, 0.225f, 0.20f),
            l("}", 0.13f, 0.25f, 0.02f), l("}", 0.05f, 0.275f, 0.02f),
        )
        assertEquals(listOf("class A {", "void f() {", "}", "}"), ScreenTextCleaner.clean(lines).map { it.text })
        assertEquals(listOf(TextBlock(BlockType.CODE, "class A {\n    void f() {\n    }\n}")), ReadingLayout.blocks(lines))
    }

    @Test fun repeatedShortValuesAreNotDropped() {
        val lines = listOf(l("Yes", 0.1f, 0.3f, 0.1f), l("Yes", 0.1f, 0.4f, 0.1f), l("₹450", 0.1f, 0.5f, 0.1f), l("₹450", 0.1f, 0.6f, 0.1f))
        assertEquals(4, ScreenTextCleaner.clean(lines).size)
    }

    @Test fun indicAndJapaneseQueriesAndTitlesKeepTheirMarks() {
        assertEquals(listOf("किताब"), SearchQueryParser.parse("किताब", 0).terms)
        assertEquals(listOf("ಪುಸ್ತಕ"), SearchQueryParser.parse("ಪುಸ್ತಕ", 0).terms)
        assertNotEquals(TitleNormalizer.key("が"), TitleNormalizer.key("か"))
        assertNotEquals(TitleNormalizer.key("दिल"), TitleNormalizer.key("दल"))
        assertEquals(TitleNormalizer.key("Amelie"), TitleNormalizer.key("Amélie"))
        assertTrue(TextScripts.needsSubstringSearch("機械学習"))
    }

    @Test fun progressWordsAreSearchTermsWhenNoMediaIsMentioned() {
        val q = SearchQueryParser.parse("payment completed", 0)
        assertEquals(null, q.status)
        assertEquals(listOf("completed"), q.terms)
        assertEquals(WatchStatus.PLANNED, SearchQueryParser.parse("anime I haven't watched", 0).status)
    }
}
