package app.snapmind.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenTextTest {
    private fun l(t: String, x: Float, y: Float, w: Float = 0.2f) = OcrLine(t, x, y - 0.01f, x + w, y + 0.01f)

    @Test fun statusBarTextIsRemovedButContentKept() {
        val lines = listOf(
            l("9:41", 0.05f, 0.02f, 0.1f), l("5G", 0.7f, 0.02f, 0.05f), l("87%", 0.9f, 0.02f, 0.06f), l("12.5 KB/s", 0.4f, 0.02f, 0.15f),
            l("Squid Game", 0.1f, 0.2f, 0.5f), l("Season 2 releases this week", 0.1f, 0.25f, 0.7f),
        )
        assertEquals(listOf("Squid Game", "Season 2 releases this week"), ScreenTextCleaner.clean(lines).map { it.text })
    }

    @Test fun clockInsideContentIsKept() {
        val lines = listOf(l("Meeting at 10:30", 0.1f, 0.4f, 0.5f), l("10:30", 0.1f, 0.45f, 0.1f))
        assertTrue(ScreenTextCleaner.clean(lines).any { it.text == "10:30" })
    }

    @Test fun wideTitleNearTopIsNotStatusBar() {
        val title = l("Breaking Bad Season 5 Guide", 0.05f, 0.05f, 0.8f)
        assertFalse(ScreenTextCleaner.isStatusBarText(title))
    }

    @Test fun navigationBarsAndTabBarsAreRemoved() {
        val lines = listOf(
            l("Pasta recipe", 0.1f, 0.3f, 0.5f),
            l("Home", 0.05f, 0.93f, 0.12f), l("Search", 0.3f, 0.93f, 0.12f), l("Profile", 0.6f, 0.93f, 0.12f),
            l("Back", 0.1f, 0.97f, 0.1f),
        )
        assertEquals(listOf("Pasta recipe"), ScreenTextCleaner.clean(lines).map { it.text })
    }

    @Test fun duplicatesMergedKeepingClearestButChecklistRepeatsKept() {
        val lines = listOf(
            l("Death Note", 0.1f, 0.2f), l("DEATH NOTE", 0.1f, 0.3f), l("Death Note is a thriller anime", 0.1f, 0.4f, 0.8f),
            l("- milk", 0.1f, 0.5f), l("- milk", 0.1f, 0.55f),
        )
        val out = ScreenTextCleaner.clean(lines).map { it.text }
        assertEquals(1, out.count { it.equals("Death Note", true) })
        assertEquals(2, out.count { it == "- milk" })
    }

    @Test fun differentTitlesSharingWordsAreNotMerged() {
        val out = ScreenTextCleaner.clean(listOf(l("Attack on Titan", 0.1f, 0.2f), l("Attack on Titan Junior High", 0.1f, 0.3f, 0.7f)))
        assertEquals(2, out.size)
    }
}
