package com.blazify.video.ui.play

import com.blazify.video.ui.theme.BlazixShapes
import com.blazify.video.ui.blocks.pointingHand
import androidx.compose.ui.draw.clip
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blazify.video.ui.blocks.Chip
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import kotlin.math.roundToInt

/** The slowest and fastest a video plays, and the smallest step between speeds. */
const val MIN_SPEED = 0.25f
const val MAX_SPEED = 10f
const val SPEED_STEP = 0.05f

/** Faster than this the sound can't keep up, so the video plays on without it. */
const val MAX_SOUND_SPEED = 8f

/** The speeds most used, a tap away. */
val SPEED_CHIPS = listOf(1f, 1.25f, 1.5f, 2f, 3f, 4f, 6f, 8f, 10f)

/** [speed] on the nearest step, between the slowest and fastest. */
fun roundSpeed(speed: Float): Float = ((speed / SPEED_STEP).roundToInt() * SPEED_STEP).coerceIn(MIN_SPEED, MAX_SPEED).let { (it * 100).roundToInt() / 100f }

/** 1 as "1.00×", 1.5 as "1.50×", 10 as "10.0×": the large readout. */
fun speedReadout(speed: Float): String {
    val hundredths = (speed * 100).roundToInt()
    return if (hundredths >= 1000) "${hundredths / 100}.${(hundredths % 100) / 10}×" else "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')}×"
}

/** 1 as "1×", 1.5 as "1.5×", 1.25 as "1.25×": as short as the speed allows. */
fun speedShort(speed: Float): String {
    val hundredths = (speed * 100).roundToInt()
    val whole = hundredths / 100
    val part = hundredths % 100
    return when {
        part == 0 -> "$whole×"
        part % 10 == 0 -> "$whole.${part / 10}×"
        else -> "$whole.${part.toString().padStart(2, '0')}×"
    }
}

/**
 * Speed as the service's app sets it: the speed large in the middle with a step slower and faster
 * either side, a slider from a quarter to ten times, and the speeds most used as chips. The slider
 * gives its first part to the speeds up to 2×, where a small difference matters, and the rest to
 * the fast ones. Above 8× the video plays without sound, which can't go that fast.
 */
@Composable
fun SpeedControl(speed: Float, onSpeed: (Float) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            IconButton(BlazixIcons.Minus, "Slower", onClick = { if (speed > MIN_SPEED) onSpeed(roundSpeed(speed - SPEED_STEP)) })
            Text(
                speedReadout(speed),
                style = Blazix.type.heading.copy(fontSize = 34.sp),
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(min = 132.dp),
            )
            IconButton(BlazixIcons.Plus, "Faster", onClick = { if (speed < MAX_SPEED) onSpeed(roundSpeed(speed + SPEED_STEP)) })
        }
        Slider(
            value = sliderAt(speed),
            onValueChange = { onSpeed(roundSpeed(speedAt(it))) },
            modifier = Modifier.fillMaxWidth().pointingHand(),
            colors = SliderDefaults.colors(thumbColor = Blazix.colors.accent, activeTrackColor = Blazix.colors.accent, inactiveTrackColor = Blazix.colors.raised),
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SPEED_CHIPS.forEach { chip -> Chip(speedShort(chip), roundSpeed(speed) == chip, { onSpeed(chip) }) }
        }
        if (speed > MAX_SOUND_SPEED) Text("Faster than 8×, the video plays without sound.", style = Blazix.type.caption)
    }
}

/**
 * The sound's pitch, moved up or down by semitones, a twelfth of an octave each, from six down to
 * six up; at nothing it is natural. Kept for every video until moved back.
 */
@Composable
fun PitchControl(semitones: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Pitch", style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize), modifier = Modifier.weight(1f))
            Text(pitchText(semitones), style = Blazix.type.label.copy(color = Blazix.colors.accent))
            if (semitones != 0) {
                Text(
                    "Natural",
                    style = Blazix.type.label.copy(color = Blazix.colors.muted),
                    modifier = Modifier.padding(start = 12.dp).clip(BlazixShapes.pill).clickable { onChange(0) }.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        Slider(
            value = semitones.toFloat(),
            onValueChange = { onChange(kotlin.math.round(it).toInt()) },
            valueRange = -MAX_SEMITONES.toFloat()..MAX_SEMITONES.toFloat(),
            steps = MAX_SEMITONES * 2 - 1,
            modifier = Modifier.fillMaxWidth().pointingHand(),
            colors = SliderDefaults.colors(thumbColor = Blazix.colors.accent, activeTrackColor = Blazix.colors.accent, inactiveTrackColor = Blazix.colors.raised),
        )
    }
}

/** A pitch as the person reads it: "Natural", or such as "2 higher" and "3 lower". */
fun pitchText(semitones: Int): String = when {
    semitones == 0 -> "Natural"
    semitones > 0 -> "$semitones higher"
    else -> "${-semitones} lower"
}

/** How many semitones the pitch can move each way. */
const val MAX_SEMITONES = 6

/** Where on the slider [speed] sits: its first 60% runs to 2×, the rest to 10×. */
private fun sliderAt(speed: Float): Float =
    if (speed <= SLOW_END) (speed - MIN_SPEED) / (SLOW_END - MIN_SPEED) * SLOW_SHARE
    else SLOW_SHARE + (speed - SLOW_END) / (MAX_SPEED - SLOW_END) * (1 - SLOW_SHARE)

/** The speed at [position] on the slider, from 0 to 1. */
private fun speedAt(position: Float): Float =
    if (position <= SLOW_SHARE) MIN_SPEED + position / SLOW_SHARE * (SLOW_END - MIN_SPEED)
    else SLOW_END + (position - SLOW_SHARE) / (1 - SLOW_SHARE) * (MAX_SPEED - SLOW_END)

private const val SLOW_END = 2f
private const val SLOW_SHARE = 0.6f
