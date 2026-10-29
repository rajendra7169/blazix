package com.blazify.video.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blazify.video.core.library.LibraryState
import com.blazify.video.core.library.changeInPercent
import com.blazify.video.core.library.dateText
import com.blazify.video.core.library.dayTitle
import com.blazify.video.core.library.weekTitle
import com.blazify.video.core.library.weekdayLetter
import com.blazify.video.core.library.weekdayName
import com.blazify.video.ui.frame.hourText
import com.blazify.video.ui.frame.localDay
import com.blazify.video.ui.frame.localHour
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.watchedText
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixMotion
import com.blazify.video.ui.theme.BlazixShapes
import kotlin.math.abs

/**
 * Time watched, as charts: one day by the hour, or seven days by the day, each
 * stepped back with the arrows as far as the library keeps (a week of hours,
 * five weeks of days). Over the chart, the total and how it compares; under
 * it, the day's average, the short videos in it, and the busiest hour or day.
 */
@Composable
internal fun TimeWatched(modifier: Modifier = Modifier) {
    val library = rememberLibrary()
    val today = localDay()
    var byWeek by remember { mutableStateOf(false) }
    // How many days, or weeks, back from today the chart shows.
    var back by remember { mutableStateOf(0) }
    val day = today - if (byWeek) back * 7L else back.toLong()
    val furthest = if (byWeek) WEEKS_BACK else HOUR_DAYS_BACK

    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(
            Modifier.fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.surface).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            DayOrWeek(byWeek) { week ->
                byWeek = week
                back = 0
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Step(BlazixIcons.Back, enabled = back < furthest) { back++ }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (byWeek) weekTitle(day, today) else dayTitle(day, today), style = Blazix.type.title)
                    Text(
                        if (byWeek) "${dateText(day - 6)} – ${dateText(day)}" else "${weekdayName(day)} ${dateText(day)}",
                        style = Blazix.type.caption,
                    )
                }
                Step(BlazixIcons.Forward, enabled = back > 0) { back-- }
            }
            if (byWeek) WeekChart(library, day, today) else DayChart(library, day, today)
        }
        Tiles(library, day, byWeek)
    }
}

/** One day, by the hour. */
@Composable
private fun DayChart(library: LibraryState, day: Long, today: Long) {
    val hours = library.watchedByHour(day)
    val total = library.watchedOn(day)
    val average = library.dailyAverage(today)
    Total(total) {
        val difference = total - average
        when {
            average == 0L -> null
            abs(difference) < 60 -> Comparison(null, "About your daily average")
            else -> Comparison(difference > 0, "${watchedText(abs(difference))} ${if (difference > 0) "over" else "under"} your daily average")
        }
    }
    BarChart(
        values = hours,
        label = { hour -> if (hour % 6 == 0) hourText(hour) else null },
        name = { hour -> hourText(hour) },
        now = if (day == today) localHour() else null,
        average = null,
    )
    // Days from before hours were counted have a total but no hours to chart.
    if (total >= 60 && hours.sum() < 60) {
        Text("Hour by hour is counted from this version of the app on.", style = Blazix.type.caption)
    }
}

/** Seven days, by the day. */
@Composable
private fun WeekChart(library: LibraryState, lastDay: Long, today: Long) {
    val days = library.watchedDays(lastDay)
    val total = days.sum()
    val before = library.watchedDays(lastDay - 7).sum()
    Total(total) {
        changeInPercent(total, before)?.let { change ->
            if (abs(change) < 1) Comparison(null, "The same as the week before")
            else Comparison(change > 0, "$change% ${if (change > 0) "more" else "less"} than the week before".replace("-", ""))
        }
    }
    BarChart(
        values = days,
        label = { i -> weekdayLetter(lastDay - 6 + i) },
        name = { i -> weekdayName(lastDay - 6 + i) },
        now = if (lastDay == today) days.lastIndex else null,
        average = library.dailyAverage(lastDay),
    )
}

/** Up (true), down (false) or level (null), and the words for it. */
private class Comparison(val up: Boolean?, val words: String)

/** The total, large, and under it a small pill saying how it compares. */
@Composable
private fun Total(seconds: Long, comparison: () -> Comparison?) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            if (seconds < 60) "0 min" else watchedText(seconds),
            style = Blazix.type.display.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold),
        )
        comparison()?.let { said ->
            val tint = when (said.up) {
                true -> Blazix.colors.accent
                false -> Blazix.colors.good
                null -> Blazix.colors.muted
            }
            Row(
                Modifier.clip(BlazixShapes.pill).background(tint.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                said.up?.let { up -> Icon(if (up) BlazixIcons.Up else BlazixIcons.Down, null, Modifier.size(14.dp), tint = tint) }
                Text(said.words, style = Blazix.type.caption.copy(color = tint, fontWeight = FontWeight.SemiBold))
            }
        }
    }
}

/**
 * Bars for [values] in seconds, growing in as they change. The bar for [now]
 * (this hour, or today) is full colour, the rest softer; a tapped bar shows its
 * [name] and time above it. With an [average], a dashed line marks it across the bars.
 */
@Composable
private fun BarChart(values: List<Long>, label: (Int) -> String?, name: (Int) -> String, now: Int?, average: Long?) {
    val colors = Blazix.colors
    val measurer = rememberTextMeasurer()
    val axisStyle = Blazix.type.caption.copy(fontSize = 10.sp, color = colors.muted)
    val bubbleStyle = Blazix.type.caption.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = colors.onAccent)
    val top = niceTop(maxOf(values.maxOrNull() ?: 0, average ?: 0))
    val grow = remember(values) { Animatable(0f) }
    LaunchedEffect(values) { grow.animateTo(1f, tween(BlazixMotion.ENTER_MS, easing = BlazixMotion.easeOut)) }
    // The bar tapped, else this hour or today, else the busiest one; none when nothing was watched.
    var tapped by remember(values) { mutableStateOf<Int?>(null) }
    val busiest = values.indices.maxByOrNull { values[it] }?.takeIf { values[it] > 0 }
    val picked = tapped ?: now?.takeIf { values[it] > 0 } ?: busiest

    Canvas(
        Modifier.fillMaxWidth().height(190.dp).pointerInput(values.size) {
            detectTapGestures { at ->
                val slot = (size.width - AXIS_WIDTH.toPx()) / values.size
                tapped = (at.x / slot).toInt().coerceIn(0, values.lastIndex)
            }
        },
    ) {
        val axis = AXIS_WIDTH.toPx()
        val bubbleRoom = 30.dp.toPx()
        val labelRoom = 20.dp.toPx()
        val chartTop = bubbleRoom
        val chartBottom = size.height - labelRoom
        val chartHeight = chartBottom - chartTop
        val slot = (size.width - axis) / values.size
        val barWidth = (slot * if (values.size > 12) 0.62f else 0.5f).coerceAtMost(28.dp.toPx())
        val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))

        val averageY = average?.takeIf { it > 0 }?.let { mean -> chartBottom - chartHeight * mean / top.toFloat() * grow.value }
        // Lines at nothing, half the top and the top, with their times on the right, unless the average's label is there.
        for (step in 0..2) {
            val y = chartBottom - chartHeight * step / 2f
            drawLine(colors.line, Offset(0f, y), Offset(size.width - axis, y), strokeWidth = 1.dp.toPx(), pathEffect = if (step == 0) null else dash)
            if (step > 0) {
                val text = measurer.measure(axisText(top * step / 2), axisStyle)
                if (averageY == null || abs(averageY - y) > text.size.height) {
                    drawText(text, topLeft = Offset(size.width - text.size.width, y - text.size.height / 2f))
                }
            }
        }

        values.forEachIndexed { i, seconds ->
            val center = slot * i + slot / 2f
            val height = (chartHeight * seconds / top.toFloat() * grow.value).coerceAtLeast(if (seconds > 0) 3.dp.toPx() else 0f)
            val lit = i == now || i == picked
            if (seconds == 0L) {
                // An empty slot keeps a short mark, so the chart reads as a row of days or hours.
                drawRoundRect(colors.line, Offset(center - barWidth / 2f, chartBottom - 3.dp.toPx()), Size(barWidth, 3.dp.toPx()), CornerRadius(1.5f.dp.toPx()))
            } else {
                val radius = CornerRadius((barWidth / 2f).coerceAtMost(minOf(6.dp.toPx(), height)))
                // Rounded on top; the foot of the bar sits square on the line.
                val bar = Path().apply {
                    addRoundRect(
                        RoundRect(
                            Rect(center - barWidth / 2f, chartBottom - height, center + barWidth / 2f, chartBottom),
                            topLeft = radius, topRight = radius, bottomRight = CornerRadius.Zero, bottomLeft = CornerRadius.Zero,
                        ),
                    )
                }
                drawPath(bar, if (lit) colors.accent else colors.accent.copy(alpha = 0.38f))
            }
            label(i)?.let { words ->
                val text = measurer.measure(words, axisStyle.copy(color = if (i == now) colors.text else colors.muted))
                drawText(text, topLeft = Offset(center - text.size.width / 2f, size.height - text.size.height))
            }
        }

        averageY?.let { y ->
            drawLine(colors.text.copy(alpha = 0.55f), Offset(0f, y), Offset(size.width - axis, y), strokeWidth = 1.5f.dp.toPx(), pathEffect = dash)
            val text = measurer.measure("avg", axisStyle.copy(color = colors.text.copy(alpha = 0.7f)))
            drawText(text, topLeft = Offset(size.width - text.size.width, y - text.size.height / 2f))
        }

        picked?.let { i ->
            val seconds = values[i]
            val center = slot * i + slot / 2f
            val barTop = chartBottom - chartHeight * seconds / top.toFloat() * grow.value
            val text = measurer.measure("${name(i)} · ${watchedShort(seconds)}", bubbleStyle)
            val padX = 8.dp.toPx()
            val padY = 4.dp.toPx()
            val width = text.size.width + padX * 2
            val height = text.size.height + padY * 2
            val left = (center - width / 2f).coerceIn(0f, size.width - axis - width)
            val bubbleTop = (barTop - height - 6.dp.toPx()).coerceAtLeast(0f)
            drawRoundRect(colors.accent, Offset(left, bubbleTop), Size(width, height), CornerRadius(height / 2f))
            drawText(text, topLeft = Offset(left + padX, bubbleTop + padY))
        }
    }
}

/** Three small tiles under the chart. */
@Composable
private fun Tiles(library: LibraryState, day: Long, byWeek: Boolean) {
    val days = if (byWeek) (day - 6..day).toList() else listOf(day)
    val shorts = days.sumOf { library.shortsOn(it) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Tile(BlazixIcons.Chart, watchedShort(library.dailyAverage(day)), "Daily average", Modifier.weight(1f))
        Tile(BlazixIcons.Shorts, watchedShort(shorts), "Short videos", Modifier.weight(1f))
        if (byWeek) {
            val busiest = days.maxByOrNull { library.watchedOn(it) }?.takeIf { library.watchedOn(it) > 0 }
            Tile(BlazixIcons.Calendar, busiest?.let { weekdayName(it) } ?: "—", "Busiest day", Modifier.weight(1f))
        } else {
            val hours = library.watchedByHour(day)
            val busiest = hours.indices.maxByOrNull { hours[it] }?.takeIf { hours[it] > 0 }
            Tile(BlazixIcons.Later, busiest?.let { hourText(it) } ?: "—", "Busiest hour", Modifier.weight(1f))
        }
    }
}

@Composable
private fun Tile(icon: ImageVector, value: String, words: String, modifier: Modifier) {
    Column(
        modifier.clip(BlazixShapes.card).background(Blazix.colors.surface).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(Blazix.colors.accent.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(16.dp), tint = Blazix.colors.accent)
        }
        Text(value, style = Blazix.type.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(words, style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Day or Week, as two halves of a pill, the chosen one filled. */
@Composable
private fun DayOrWeek(byWeek: Boolean, onPick: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(BlazixShapes.pill).background(Blazix.colors.raised).padding(4.dp)) {
        listOf(false to "Day", true to "Week").forEach { (week, words) ->
            val chosen = week == byWeek
            val fill by animateColorAsState(if (chosen) Blazix.colors.accent else Color.Transparent, tween(BlazixMotion.QUICK_MS))
            Box(
                Modifier.weight(1f).clip(BlazixShapes.pill).background(fill).clickable { onPick(week) }.padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(words, style = Blazix.type.label.copy(color = if (chosen) Blazix.colors.onAccent else Blazix.colors.muted, fontWeight = FontWeight.SemiBold))
            }
        }
    }
}

/** An arrow stepping the chart back or forward; faded where there is nothing more. */
@Composable
private fun Step(icon: ImageVector, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(Blazix.colors.raised).alpha(if (enabled) 1f else 0.35f)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, if (icon == BlazixIcons.Back) "Earlier" else "Later", Modifier.size(18.dp), tint = Blazix.colors.text)
    }
}

/** A time for a tile, short: "42 min", "1 h 5 min", or "0 min". */
private fun watchedShort(seconds: Long): String = if (seconds < 60) "0 min" else watchedText(seconds)

/** A time on the chart's side, as short as it gets: "30m", "1h", "1h30". */
private fun axisText(seconds: Long): String {
    val minutes = seconds / 60
    return when {
        minutes < 60 -> "${minutes}m"
        minutes % 60 == 0L -> "${minutes / 60}h"
        else -> "${minutes / 60}h${(minutes % 60).toString().padStart(2, '0')}"
    }
}

/** The top of the chart: the next round time at or above [seconds], so the side reads in tidy steps. */
private fun niceTop(seconds: Long): Long {
    val minutes = TOPS.firstOrNull { it * 60 >= seconds } ?: ((seconds / 3600) + 1) * 60
    return minutes * 60
}

/** Round tops for the chart, in minutes. */
private val TOPS = listOf(2L, 10, 20, 30, 60, 90, 120, 180, 240, 360, 480, 600, 720, 960, 1200, 1440)

/** Room on the chart's right for its times. */
private val AXIS_WIDTH = 34.dp

/** How far back each chart steps: a week of hours, and four weeks of days before this one. */
private const val HOUR_DAYS_BACK = 7
private const val WEEKS_BACK = 4
