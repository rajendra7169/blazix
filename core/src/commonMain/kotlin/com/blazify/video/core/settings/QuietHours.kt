package com.blazify.video.core.settings

/**
 * Quiet hours for new video alerts: from one hour of the day up to another, across midnight when the
 * second comes first, as 22:00 to 07:00 does. Alerts found in them wait, and come together once they end.
 */
object QuietHours {
    /** The hours quiet hours take when first turned on: from ten at night until seven in the morning. */
    const val FROM = 22
    const val TO = 7

    /**
     * Whether [hour], 0 to 23, is inside quiet hours from [from] up to, and not including, [to]. Never
     * while [from] is -1, as when they are off, or when the two hours are the same.
     */
    fun isQuiet(hour: Int, from: Int, to: Int): Boolean {
        if (from !in 0..23 || to !in 0..23 || from == to) return false
        return if (from < to) hour in from until to else hour >= from || hour < to
    }

    /** What one notification says for the [count] videos that waited through quiet hours. */
    fun summary(count: Int): String = "$count new videos from channels you follow"

    /** Who the waiting videos are from, as the notification's second line: such as "First, Second and 3 more". */
    fun fromChannels(names: List<String>): String {
        val distinct = names.filter { it.isNotBlank() }.distinct()
        return when {
            distinct.isEmpty() -> "While quiet hours were on"
            distinct.size == 1 -> "From ${distinct[0]}"
            distinct.size == 2 -> "From ${distinct[0]} and ${distinct[1]}"
            else -> "From ${distinct[0]}, ${distinct[1]} and ${distinct.size - 2} more"
        }
    }
}
