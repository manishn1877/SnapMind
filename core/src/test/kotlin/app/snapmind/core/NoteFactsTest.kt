package app.snapmind.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteFactsTest {
    @Test fun paymentKeepsVisibleFields() {
        val lines = listOf("Payment successful", "Paid to Ravi Stores", "₹450", "UTR: 123456789")
        assertEquals(listOf("Paid to Ravi Stores"), NoteFacts.fields(lines, "paid to"))
        assertEquals(listOf("UTR: 123456789"), NoteFacts.fields(lines, "utr"))
        val note = NoteGenerator.generate(lines.joinToString("\n"), Category.PAYMENTS)!!
        assertTrue(note.body.contains("Ravi Stores"))
        assertTrue(note.body.contains("123456789"))
        assertTrue(note.body.contains("₹450"))
    }

    @Test fun recipeSectionsStopAtNextHeading() {
        val lines = listOf("Pasta", "Ingredients:", "Tomatoes", "Salt", "Method", "Boil water")
        assertEquals(listOf("Tomatoes", "Salt"), NoteFacts.section(lines, "ingredients", "method"))
        assertEquals(listOf("Boil water"), NoteFacts.section(lines, "method", "steps"))
    }

    @Test fun absentFieldsAreNotInvented() {
        assertTrue(NoteFacts.fields(listOf("Hello"), "recipient").isEmpty())
        assertEquals(listOf("Useful detail"), NoteFacts.details(listOf("Title", "Useful detail", "Useful detail"), "Title", 8))
    }
}
