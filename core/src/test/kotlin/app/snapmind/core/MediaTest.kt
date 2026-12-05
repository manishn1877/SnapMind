package app.snapmind.core

import org.junit.Assert.*
import org.junit.Test

class MediaTest {
    @Test fun screenshotDetection() {
        assertTrue(ScreenshotHeuristics.isScreenshot("Screenshot_20261205-101010.png", "DCIM/"))
        assertTrue(ScreenshotHeuristics.isScreenshot("abc.png", "Pictures/Screenshots/"))
        assertTrue(ScreenshotHeuristics.isScreenshot("Screen Shot 1.png", ""))
        assertFalse(ScreenshotHeuristics.isScreenshot("IMG_20261205.jpg", "DCIM/Camera/"))
        assertFalse(ScreenshotHeuristics.isScreenshot("snapshot_of_cat.jpg", "Pictures/"))
        assertFalse(ScreenshotHeuristics.isScreenshot("Screenshot_edit.png", "Pictures/SnapMind/"))
    }

    @Test fun pathTraversalIsRemoved() {
        assertEquals("passwd", ScreenshotHeuristics.safeFileName("../../etc/passwd"))
        assertEquals("image", ScreenshotHeuristics.safeFileName(".."))
        assertFalse(ScreenshotHeuristics.safeFileName("a\u0000<b>.png").any { it == '<' || it.code == 0 })
    }

    @Test fun hashGroupsNearDuplicates() {
        assertEquals(listOf(listOf(1L, 2L)), PerceptualHash.groups(listOf(1L to 0xFF00L, 2L to 0xFF01L, 3L to -1L, 4L to 0L, 5L to 0L)))
        val ramp = IntArray(72) { 72 - it }
        assertEquals(-1L, PerceptualHash.dHash(ramp))
    }

    @Test fun autoCropFindsContent() {
        val b = CropMath.contentBounds(100, 80) { x, y -> if (x in 10 until 90 && y in 20 until 60) 0xFF0000 else 0xFFFFFF }
        assertEquals(Bounds(10, 20, 90, 60), b)
    }

    @Test fun uniformImageIsNotCropped() = assertEquals(Bounds(0, 0, 50, 50), CropMath.contentBounds(50, 50) { _, _ -> 0 })

    @Test fun stitchFindsOverlap() {
        val upper = LongArray(200) { it.toLong() }
        val lower = LongArray(200) { (it + 140).toLong() }
        assertEquals(60, StitchMath.overlap(upper, lower))
        assertEquals(0, StitchMath.overlap(upper, LongArray(200) { 9999L + it }))
        assertEquals(0, StitchMath.overlap(LongArray(100), LongArray(100)))
    }

    @Test fun sensitiveData() {
        assertTrue(SensitiveKind.CARD in SensitiveData.find("4111 1111 1111 1111"))
        assertFalse(SensitiveKind.CARD in SensitiveData.find("4111 1111 1111 1112"))
        assertTrue(SensitiveKind.SECRET in SensitiveData.find("Your OTP is 482913"))
        assertTrue(SensitiveKind.UPI in SensitiveData.find("ravi@okaxis"))
        assertTrue(SensitiveData.find("hello there").isEmpty())
    }

    @Test fun largeCollectionGrouping() {
        val r = java.util.Random(1)
        val items = (1L..3000L).map { it to r.nextLong() }
        assertTrue(PerceptualHash.groups(items).size < 5)
    }
}
