package com.blazify.video.core.library

/*
 * Names for the days and weeks of the time-watched charts, worked out from a
 * day's number counted from the first of January 1970, so every platform
 * labels them the same way without a calendar library.
 */

private val WEEKDAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

/** The weekday of [day], from 0 for Monday to 6 for Sunday. The first of January 1970 was a Thursday. */
fun weekdayOf(day: Long): Int = ((day + 3) % 7 + 7).toInt() % 7

/** The weekday of [day] in short, such as "Mon". */
fun weekdayName(day: Long): String = WEEKDAYS[weekdayOf(day)]

/** The weekday of [day] as one letter, such as "M", for under a chart's bars. */
fun weekdayLetter(day: Long): String = weekdayName(day).take(1)

/** The year, month (1 to 12) and day of the month of [day]. */
fun dateOf(day: Long): Triple<Int, Int, Int> {
    // The days-to-civil reckoning: years that start in March, so the leap day comes last.
    val z = day + 719_468
    val era = (if (z >= 0) z else z - 146_096) / 146_097
    val dayOfEra = z - era * 146_097
    val yearOfEra = (dayOfEra - dayOfEra / 1460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
    val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
    val shifted = (5 * dayOfYear + 2) / 153
    val dayOfMonth = (dayOfYear - (153 * shifted + 2) / 5 + 1).toInt()
    val month = (if (shifted < 10) shifted + 3 else shifted - 9).toInt()
    val year = (yearOfEra + era * 400 + if (month <= 2) 1 else 0).toInt()
    return Triple(year, month, dayOfMonth)
}

/** [day] as its date, such as "13 Oct". */
fun dateText(day: Long): String = dateOf(day).let { (_, month, date) -> "$date ${MONTHS[month - 1]}" }

/** [day] as the chart for one day names it: "Today", "Yesterday", or such as "Mon 13 Oct". */
fun dayTitle(day: Long, today: Long): String = when (day) {
    today -> "Today"
    today - 1 -> "Yesterday"
    else -> "${weekdayName(day)} ${dateText(day)}"
}

/** The seven days ending with [lastDay], as the chart for a week names them: "Last 7 days", or such as "7 – 13 Oct". */
fun weekTitle(lastDay: Long, today: Long): String {
    if (lastDay == today) return "Last 7 days"
    val (_, firstMonth, firstDate) = dateOf(lastDay - 6)
    val (_, lastMonth, _) = dateOf(lastDay)
    return if (firstMonth == lastMonth) "$firstDate – ${dateText(lastDay)}" else "${dateText(lastDay - 6)} – ${dateText(lastDay)}"
}

/** How much [now] is up or down on [before], in whole percent; null when there was nothing before to compare with. */
fun changeInPercent(now: Long, before: Long): Int? = if (before <= 0) null else (((now - before) * 100.0) / before).let { kotlin.math.round(it).toInt() }
