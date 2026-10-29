package com.blazify.video.core.settings

import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** How much video came over mobile data in one calendar month, such as "2026-10". */
@Serializable
data class MonthUsage(val month: String = "", val bytes: Long = 0)

/**
 * Counts what videos fetch over mobile data, month by month, for the data budget in
 * Settings. The count starts again with each new month. Only the current month is kept.
 */
class DataUsageStore(settings: Settings, private val month: () -> String) {

    /** A store in the platform's own settings storage, with [month] naming the month it is now, such as "2026-10". */
    constructor(month: () -> String) : this(appSettings(), month)

    private val kept = Kept(settings, KEY, MonthUsage.serializer()) { MonthUsage() }

    val usage: StateFlow<MonthUsage> = kept.flow

    /** Bytes used over mobile data this month. */
    val thisMonth: Long get() = kept.value.let { if (it.month == month()) it.bytes else 0 }

    /** Adds [bytes] fetched over mobile data now. */
    fun add(bytes: Long) {
        if (bytes <= 0) return
        val now = month()
        kept.change { usage -> if (usage.month == now) usage.copy(bytes = usage.bytes + bytes) else MonthUsage(now, bytes) }
    }

    private companion object {
        const val KEY = "data-usage"
    }
}

/**
 * The tallest picture to fetch over mobile data with [usedBytes] of a monthly [budgetMb] used:
 * no limit below three quarters, then 480p, then 360p past nine tenths, and the smallest
 * picture once the budget is spent. Null when there is no budget or room is left.
 */
fun budgetHeight(usedBytes: Long, budgetMb: Int): Int? {
    if (budgetMb <= 0) return null
    val used = usedBytes.toDouble() / (budgetMb * MB)
    return when {
        used >= 1.0 -> 144
        used >= 0.9 -> 360
        used >= 0.75 -> 480
        else -> null
    }
}

private const val MB = 1024.0 * 1024.0
