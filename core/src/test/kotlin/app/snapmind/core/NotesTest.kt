package app.snapmind.core

import org.junit.Assert.*
import org.junit.Test

class NotesTest {
    @Test fun shoppingNote() {
        val a = ScreenshotAnalyzer.analyze("Wireless Mouse M185\n₹699 ₹995\nAdd to cart\nBuy now\nhttps://shop.example.com/m185")
        assertEquals(Category.SHOPPING, a.category)
        assertEquals(NoteKind.SHOPPING, a.note!!.kind)
        assertTrue("₹699" in a.note!!.body)
        assertTrue("shop.example.com" in a.note!!.body)
    }

    @Test fun programmingNoteKeepsCode() {
        val a = ScreenshotAnalyzer.analyze("Hello world\npublic static void main(String[] args) {\n  System.out.println(\"hi\");\n}\nimport java.util.List;")
        assertEquals(Category.PROGRAMMING, a.category)
        assertTrue("Java" in a.note!!.body)
        assertTrue("java" in a.tags)
    }

    @Test fun travelAndPayment() {
        assertEquals(Category.TRAVEL, ScreenshotAnalyzer.analyze("Boarding Pass\nPNR: X7K2QD\nDeparture 14 Dec 2026\nFlight AI 502").category)
        assertEquals(Category.PAYMENTS, ScreenshotAnalyzer.analyze("Payment successful\nPaid to Ravi Stores\n₹450\nUPI transaction ID 4821").category)
    }

    @Test fun unknownTextStaysGeneral() {
        val a = ScreenshotAnalyzer.analyze("The blue folder is on the second shelf near the window")
        assertEquals(Category.OTHER, a.category)
        assertEquals(NoteKind.GENERAL, a.note!!.kind)
    }

    @Test fun emptyOrNoiseMakesNoNote() {
        assertNull(ScreenshotAnalyzer.analyze("").note)
        assertNull(ScreenshotAnalyzer.analyze("10:42\n87%\nLike").note)
    }

    @Test fun watchListDoesNotAlsoMakeAGeneralNote() {
        val a = ScreenshotAnalyzer.analyze("Attack on Titan\nDeath Note\nDemon Slayer")
        assertNull(a.note)
        assertEquals(Category.ANIME, a.category)
    }

    @Test fun userEditsSurviveRegeneration() {
        val edited = NoteContent("old", null).edit("mine").regenerate("new")
        assertEquals("mine", edited.visible)
        assertEquals("new", edited.generated)
        assertTrue(edited.hasNewerGeneratedText)
        assertEquals("new", edited.revert().visible)
    }

    @Test fun mergingAddsOnlyNewLines() {
        assertEquals("a\nb\nc", NoteContent.mergeGenerated("a\nb", "B\nc\n\nc"))
        assertEquals("a", NoteContent.mergeGenerated("a", "a"))
    }

    @Test fun pricesAndDates() {
        assertEquals(listOf("₹1,299.50", "$20"), Extractors.prices("₹1,299.50 or $20"))
        assertEquals(listOf("2026-12-05", "5 Dec 2026"), Extractors.dates("on 2026-12-05 or 5 Dec 2026"))
    }
}
