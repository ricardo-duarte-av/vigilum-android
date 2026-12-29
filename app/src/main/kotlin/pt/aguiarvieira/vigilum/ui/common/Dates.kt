package pt.aguiarvieira.vigilum.ui.common

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.runtime.staticCompositionLocalOf
import pt.aguiarvieira.vigilum.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The current time for "5 min. ago" labels; fixed in screenshots. */
val LocalNow = staticCompositionLocalOf<() -> Long> { System::currentTimeMillis }

/** The day an article belongs to, in the device's time zone. */
fun dayOf(ms: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

/** "Today", "Yesterday", a weekday this week, or a date. */
fun dayLabel(context: Context, day: LocalDate, today: LocalDate = LocalDate.now()): String = when {
    day == today -> context.getString(R.string.today)
    day == today.minusDays(1) -> context.getString(R.string.yesterday)
    else -> {
        val ms = day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val flags = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or
            (if (day.year == today.year) DateUtils.FORMAT_NO_YEAR else DateUtils.FORMAT_SHOW_YEAR)
        DateUtils.formatDateTime(context, ms, flags)
    }
}

/** The time of day, in the user's 12/24 h format. */
fun timeLabel(context: Context, ms: Long): String = DateFormat.getTimeFormat(context).format(ms)

/** A time formatter to reuse across a list's rows. */
fun timeFormatter(context: Context): (Long) -> String {
    val format = DateFormat.getTimeFormat(context)
    return { ms -> format.format(ms) }
}
