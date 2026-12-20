package app.snapmind.core

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class DateRangeTest {
    private val zone = ZoneId.of("America/New_York")

    @Test fun dayStartsAtLocalMidnightAcrossDaylightSaving() {
        val now = Instant.parse("2025-03-09T18:00:00Z").toEpochMilli()
        val expected = Instant.parse("2025-03-09T05:00:00Z").toEpochMilli()
        assertEquals(expected, DateLabels.startOfPeriod(now, false, zone))
    }

    @Test fun yearStartsAtLocalJanuaryFirst() {
        val now = Instant.parse("2025-07-15T18:00:00Z").toEpochMilli()
        val expected = Instant.parse("2025-01-01T05:00:00Z").toEpochMilli()
        assertEquals(expected, DateLabels.startOfPeriod(now, true, zone))
    }
}
