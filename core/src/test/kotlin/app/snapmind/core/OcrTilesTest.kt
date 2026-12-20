package app.snapmind.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrTilesTest {
    @Test fun preservesNormalScreenshotWidth() {
        assertEquals(1, OcrTiles.sampleFor(1080))
        assertEquals(2, OcrTiles.sampleFor(3000))
        assertEquals(4, OcrTiles.sampleFor(5000))
    }

    @Test fun stripsCoverTheImageWithoutGapsOrDuplicateKeepRanges() {
        val tiles = OcrTiles.plan(17001, 1)
        assertEquals(0, tiles.first().keepFrom)
        assertEquals(17001, tiles.last().keepUntil)
        tiles.zipWithNext().forEach { (a, b) ->
            assertTrue(a.bottom > b.top)
            assertEquals(a.keepUntil, b.keepFrom)
        }
        assertTrue(tiles.all { it.keepFrom >= it.top && it.keepUntil <= it.bottom })
    }

    @Test fun shortImageNeedsOneStrip() {
        assertEquals(listOf(OcrTile(0, 900, 0, 900)), OcrTiles.plan(900, 1))
    }
}
