package com.blazify.video.core.browse

import com.blazify.video.core.net.bool
import com.blazify.video.core.net.obj
import com.blazify.video.core.net.str
import com.blazify.video.core.net.text
import com.blazify.video.core.service.WebApi
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.put

/** A premiere or a live broadcast still to come, and when it starts. */
data class Upcoming(
    val videoId: String,
    val title: String,
    val channelName: String?,
    val channelId: String?,
    /** When it starts, in seconds since 1970. */
    val startsAtSeconds: Long,
    /** A made video shown for the first time, rather than a live broadcast. */
    val premiere: Boolean,
    val picture: String?,
)

/**
 * Finds when a premiere or a live broadcast still to come starts. The doors that play videos only
 * say that it hasn't started; the service's web player says when it will, without any token.
 */
class UpcomingVideos(private val api: WebApi) {

    /** When the video [id] starts, or null when it isn't still to come or the service didn't say. */
    suspend fun of(id: String): Upcoming? =
        api.call("player", anonymous = true) { put("videoId", id) }?.let { readUpcoming(id, it) }
}

internal fun readUpcoming(id: String, answer: JsonElement): Upcoming? {
    val details = answer.obj("videoDetails")
    val playability = answer.obj("playabilityStatus")
    val slate = playability.obj("liveStreamability", "liveStreamabilityRenderer", "offlineSlate", "liveStreamOfflineSlateRenderer")
    if (details.bool("isUpcoming") != true && slate == null) return null
    val start = slate.str("scheduledStartTime")?.toLongOrNull()
        ?: answer.str("microformat", "playerMicroformatRenderer", "liveBroadcastDetails", "startTimestamp")?.let(::parseTimestamp)
        ?: return null
    // The slate says "Premieres in 2 hours" or "Live in 2 hours"; the reason under it words it the same way.
    val said = slate.obj("mainText").text() ?: playability.str("reason").orEmpty()
    return Upcoming(
        videoId = id,
        title = details.str("title").orEmpty(),
        channelName = details.str("author"),
        channelId = details.str("channelId"),
        startsAtSeconds = start,
        premiere = said.contains("Premiere", ignoreCase = true),
        picture = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
    )
}

/**
 * A moment written as the service writes it, such as `2026-10-20T13:30:00+00:00` or
 * `2026-10-20T13:30:00Z`, in seconds since 1970; null when it isn't one.
 */
fun parseTimestamp(text: String): Long? {
    val match = TIMESTAMP.matchEntire(text.trim()) ?: return null
    val (year, month, day, hour, minute, second) = match.destructured
    val zone = match.groupValues[8]
    val offsetSeconds = when {
        zone.isEmpty() || zone == "Z" -> 0L
        else -> {
            val sign = if (zone[0] == '-') -1 else 1
            val (h, m) = zone.drop(1).split(':').map { it.toLong() }
            sign * (h * 3600 + m * 60)
        }
    }
    val days = daysFromCivil(year.toLong(), month.toInt(), day.toInt())
    return days * 86_400 + hour.toLong() * 3600 + minute.toLong() * 60 + second.toLong() - offsetSeconds
}

private val TIMESTAMP = Regex("""(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2}):(\d{2})(\.\d+)?(Z|[+-]\d{2}:\d{2})?""")

/**
 * When something starts, as the person reads it in their own time, [offsetMinutes] from UTC: "today,
 * 18:30", "tomorrow, 9:00 AM", "Tue 21 Oct, 18:30", with the year too when it isn't this year's.
 * [twelveHour] follows the phone's own clock.
 */
fun startText(startsAtSeconds: Long, nowSeconds: Long, offsetMinutes: Int, twelveHour: Boolean): String {
    val shift = offsetMinutes * 60L
    val local = startsAtSeconds + shift
    val day = floorDiv(local, 86_400)
    val today = floorDiv(nowSeconds + shift, 86_400)
    val secondOfDay = local - day * 86_400
    val hour = (secondOfDay / 3600).toInt()
    val minute = ((secondOfDay % 3600) / 60).toInt()
    val time = if (twelveHour) {
        "${if (hour % 12 == 0) 12 else hour % 12}:${minute.toString().padStart(2, '0')} ${if (hour < 12) "AM" else "PM"}"
    } else {
        "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"
    }
    val date = when (day - today) {
        0L -> "today"
        1L -> "tomorrow"
        else -> {
            val (year, month, date) = civilFromDays(day)
            val (thisYear) = civilFromDays(today)
            val weekday = WEEKDAYS[floorMod(day + 3, 7).toInt()]
            "$weekday $date ${MONTHS[month - 1]}" + if (year != thisYear) " $year" else ""
        }
    }
    return "$date, $time"
}

/**
 * How long until something starts, [secondsLeft] from now, for a countdown: "in 3 days", "in 1 day",
 * "in 5:04:09" within the day, "in 4:09" within the hour, and "now" once it is time.
 */
fun countdownText(secondsLeft: Long): String = when {
    secondsLeft <= 0 -> "now"
    secondsLeft >= 2 * 86_400 -> "in ${secondsLeft / 86_400} days"
    secondsLeft >= 86_400 -> "in 1 day"
    else -> {
        val hours = secondsLeft / 3600
        val minutes = (secondsLeft % 3600) / 60
        val seconds = secondsLeft % 60
        val mmss = "${minutes.toString().padStart(if (hours > 0) 2 else 1, '0')}:${seconds.toString().padStart(2, '0')}"
        if (hours > 0) "in $hours:$mmss" else "in $mmss"
    }
}

/** "Premieres today, 18:30" or "Live Tue 21 Oct, 18:30": what a video still to come says about its start. */
fun Upcoming.startLine(nowSeconds: Long, offsetMinutes: Int, twelveHour: Boolean): String =
    "${if (premiere) "Premieres" else "Live"} ${startText(startsAtSeconds, nowSeconds, offsetMinutes, twelveHour)}"

private val WEEKDAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

private fun floorDiv(a: Long, b: Long): Long {
    val quotient = a / b
    return if (a % b != 0L && (a < 0) != (b < 0)) quotient - 1 else quotient
}

private fun floorMod(a: Long, b: Long): Long = a - floorDiv(a, b) * b

/** Days since 1970-01-01 for a date in the calendar used today. */
private fun daysFromCivil(year: Long, month: Int, day: Int): Long {
    val y = if (month <= 2) year - 1 else year
    val era = floorDiv(y, 400)
    val yearOfEra = y - era * 400
    val shifted = (month + 9) % 12
    val dayOfYear = (153 * shifted + 2) / 5 + day - 1
    val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
    return era * 146_097 + dayOfEra - 719_468
}

/** The year, month and day of [days] since 1970-01-01. */
private fun civilFromDays(days: Long): Triple<Long, Int, Int> {
    val z = days + 719_468
    val era = floorDiv(z, 146_097)
    val dayOfEra = z - era * 146_097
    val yearOfEra = (dayOfEra - dayOfEra / 1460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
    val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
    val shifted = (5 * dayOfYear + 2) / 153
    val day = (dayOfYear - (153 * shifted + 2) / 5 + 1).toInt()
    val month = (if (shifted < 10) shifted + 3 else shifted - 9).toInt()
    val year = yearOfEra + era * 400 + if (month <= 2) 1 else 0
    return Triple(year, month, day)
}
