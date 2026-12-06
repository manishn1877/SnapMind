package app.snapmind.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** Section headings for date-grouped screenshots: Today, Yesterday, a weekday, then month and year. */
object DateLabels {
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
