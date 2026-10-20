package com.blazify.video.core.library

/**
 * Backing up by itself, every day or every week, with the same file "Back up everything" makes: when the
 * next one is due, what each is called, which older ones go so the newest few stay, and how the setting's
 * row words it. Days are local days' numbers counted from the first of January 1970.
 */
object AutoBackups {
    /** How many backups made this way are kept; older ones are let go. */
    const val KEPT = 5

    /** Whether a backup is due on [today], the last made on [lastDay] or -1 for none, backing up every [everyDays] days; never while that is 0. */
    fun isDue(lastDay: Long, today: Long, everyDays: Int): Boolean =
        everyDays > 0 && (lastDay < 0 || today - lastDay >= everyDays || lastDay > today)

    /** The file a backup made on [day] is kept as, such as "blazix-backup-2026-10-20.json", so they sort by their dates. */
    fun fileName(day: Long): String {
        val (year, month, date) = dateOf(day)
        return "blazix-backup-$year-${month.toString().padStart(2, '0')}-${date.toString().padStart(2, '0')}.json"
    }

    /** Of the files named [names], the backups made this way beyond the newest [keep], to delete; any other file is left alone. */
    fun toLetGo(names: List<String>, keep: Int = KEPT): List<String> =
        names.filter { NAME.matches(it) }.distinct().sortedDescending().drop(keep)

    /** How often, as the row says it: "Off", "Every day" or "Every week". */
    fun periodText(everyDays: Int): String = when (everyDays) {
        0 -> "Off"
        1 -> "Every day"
        7 -> "Every week"
        else -> "Every $everyDays days"
    }

    /** When the last backup was made, as the row says it: such as "Last backed up today" or "Last backed up 13 Oct". */
    fun lastText(lastDay: Long, today: Long): String = when (lastDay) {
        -1L -> "Not backed up yet"
        today -> "Last backed up today"
        today - 1 -> "Last backed up yesterday"
        else -> "Last backed up ${dateText(lastDay)}"
    }

    private val NAME = Regex("""blazix-backup-\d{4}-\d{2}-\d{2}\.json""")
}
