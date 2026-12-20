package app.snapmind.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** Section headings for date-grouped screenshots: Today, Yesterday, a weekday, then month and year. */
object DateLabels {
    /** Start of the local calendar day or year, including daylight-saving transitions. */
    fun startOfPeriod(nowMillis: Long, year: Boolean, zone: ZoneId = ZoneId.systemDefault()): Long {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val start = if (year) today.withDayOfYear(1) else today
        return start.atStartOfDay(zone).toInstant().toEpochMilli()
    }

    fun of(millis: Long, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val day = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val ago = today.toEpochDay() - day.toEpochDay()
        return when {
            ago < 0 -> "Today"
            ago == 0L -> "Today"
            ago == 1L -> "Yesterday"
            ago < 7 -> day.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
            day.year == today.year -> day.month.getDisplayName(TextStyle.FULL, locale)
            else -> day.month.getDisplayName(TextStyle.FULL, locale) + " " + day.year
        }
    }
}
