package com.blazify.video.ui.play

import com.blazify.video.ui.blocks.weakComputer
import androidx.compose.material3.Icon
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.frame.LocalWide
import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.pointingHand
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.rememberPreferences
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.theme.Blazix
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.offset
import com.blazify.video.ui.blocks.durationText
import com.blazify.video.ui.blocks.playedLine
import androidx.compose.runtime.derivedStateOf

/** The video previewing in a feed right now, by id, for its card to show it playing. */
val LocalPreview = compositionLocalOf<String?> { null }

/**
 * Which video in [list] to preview: when the list stops scrolling, the large
 * card nearest the middle plays silently in its picture. Opening it carries
 * on from that moment, with sound. Nothing previews while the player is open,
 * while scrolling, when previews are off, or on mobile data unless allowed;
 * and a preview stops as the feed goes, for another tab or page, or the app
 * goes out of sight, rather than playing on unseen to its end.
 */
@Composable
fun rememberPreview(list: LazyListState, navigator: Navigator): String? {
    val services = services
    val prefs = rememberPreferences()
    var preview by remember { mutableStateOf<String?>(null) }
    // Not on a computer, which previews the card the pointer rests on instead: there the rows of the grid passed for
    // large cards, and a video started unseen each time a scroll stopped, then was stopped as the next one began.
    val inFront by services.showing.collectAsState()
    val allowed = prefs.previews && (prefs.previewsOnMobile || !services.meteredNetwork()) && navigator.player.video == null && !LocalWide.current && inFront
    LaunchedEffect(list, allowed) {
        if (!allowed) {
            preview = null
            return@LaunchedEffect
        }
        snapshotFlow { list.isScrollInProgress }.collectLatest { scrolling ->
            if (scrolling) {
                preview = null
                return@collectLatest
            }
            delay(PREVIEW_AFTER_MS)
            val layout = list.layoutInfo
            val middle = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
            preview = layout.visibleItemsInfo
                .filter { (it.key as? String)?.let(::previewId) != null }
                .filter { it.offset >= layout.viewportStartOffset - it.size / 3 && it.offset + it.size <= layout.viewportEndOffset + it.size / 3 }
                .minByOrNull { abs(it.offset + it.size / 2 - middle) }
                ?.let { previewId(it.key as String) }
        }
    }
    var started by remember { mutableStateOf<String?>(null) }
    val playback = services.playback.onThisDevice
    // A preview that ended without being opened lets go of the player, its sound turned on or not.
    fun letGo() {
        if (navigator.player.video == null && started != null && playback.state.value.id == started) playback.stop()
        started = null
    }
    // The feed gone, for another tab or a channel, its preview goes with it.
    DisposableEffect(Unit) { onDispose { letGo() } }
    // The app out of sight, the preview stops at once: the screen isn't drawn again until it comes back.
    LaunchedEffect(Unit) {
        services.showing.collect { showing ->
            if (!showing) {
                letGo()
                preview = null
            }
        }
    }
    LaunchedEffect(preview) {
        val id = preview
        if (id == null) {
            letGo()
            return@LaunchedEffect
        }
        started = id
        // Silent from its first moment, muted before it loads, and never shown outside the app as playing.
        playback.preview(id)
    }
    return preview
}

/** On a computer, the video whose card the pointer rests on, previewing in its picture, as on the service's site. */
val hoverPreview = mutableStateOf<String?>(null)

/**
 * Plays the card the pointer rests on on a computer, with no sound to begin with, in its own picture. It goes on
 * playing after the pointer leaves, until the pointer rests on another card, the card goes off the screen or the
 * page changes; never while a video is open or with previews turned off. Opening the card carries on from there,
 * with sound, as a phone's preview does. Placed once, in a computer's window.
 */
@Composable
fun HoverPreviews(navigator: Navigator) {
    val services = services
    val prefs = rememberPreferences()
    val allowed = prefs.previews && navigator.player.video == null && !weakComputer
    val id = hoverPreview.value
    LaunchedEffect(allowed) { if (!allowed) hoverPreview.value = null }
    var started by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(id) {
        val playback = services.playback.onThisDevice
        if (id == null || !allowed) {
            // A preview put away without being opened lets go of the player, its sound turned on or not.
            if (navigator.player.video == null && started != null && playback.state.value.id == started) playback.stop()
            started = null
            return@LaunchedEffect
        }
        started = id
        // Silent from its first moment, muted before it loads, and never shown outside the app as playing.
        playback.preview(id)
    }
}

/** How long the pointer rests on a card before its preview starts, as on the service's site. */
const val HOVER_PREVIEW_MS = 1_000L

/** The id in a feed row's key, when the row is a single video drawn as a large card. */
private fun previewId(key: String): String? = key.substringAfterLast("v:", "").takeIf { it.length == 11 && !key.contains("two:") && !key.contains("shorts:") }

/** The preview playing over a card's picture: the video, a sound button and how far along it is. */
@Composable
fun BoxScope.PreviewLayer(id: String) {
    val playback = services.playback.onThisDevice
    // The state is read whole only for the moment it changes how the preview looks; how far it has got is read while
    // drawing its line, so as it plays nothing here is composed or laid out again, four times a second.
    val now = playback.state.collectAsState()
    val showing by remember(now, id) { derivedStateOf { now.value.id == id && (now.value.playing || now.value.positionMs > 0) } }
    if (!showing) return
    val muted by remember(now) { derivedStateOf { now.value.muted } }
    val length by remember(now) { derivedStateOf { now.value.durationMs } }
    playback.Picture(Modifier.fillMaxSize(), fill = true)
    if (LocalWide.current) {
        // On a computer, the site's round speaker button in the corner.
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .size(34.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable { playback.setMuted(!muted) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (muted) BlazixIcons.VolumeOff else BlazixIcons.Volume, if (muted) "Sound on" else "Sound off", tint = Color.White, modifier = Modifier.size(20.dp))
        }
    } else {
        Text(
            if (muted) "Sound off" else "Sound on",
            style = Blazix.type.label.copy(color = Color.White),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable { playback.setMuted(!muted) }
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
    if (length > 0) {
        // The line along the foot can be dragged or tapped to move through the preview, as in the service's
        // app; its touch strip is taller than the line, and a sideways drag on it neither opens the video
        // nor scrolls the feed.
        var dragged by remember(id) { mutableStateOf<Float?>(null) }
        dragged?.let { at ->
            Text(
                "${durationText((at * length).toLong() / 1000)} / ${durationText(length / 1000)}",
                style = Blazix.type.label.copy(color = Color.White),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(SCRUB_TOUCH)
                .pointingHand()
                .pointerInput(length) { detectTapGestures { at -> playback.seekTo((at.x / size.width * length).toLong().coerceIn(0, length)) } }
                .pointerInput(length) {
                    detectHorizontalDragGestures(
                        onDragStart = { at -> dragged = (at.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = {
                            dragged?.let { playback.seekTo((it * length).toLong()) }
                            dragged = null
                        },
                        onDragCancel = { dragged = null },
                    ) { change, _ ->
                        change.consume()
                        dragged = (change.position.x / size.width).coerceIn(0f, 1f)
                    }
                },
            contentAlignment = Alignment.BottomStart,
        ) {
            val accent = Blazix.colors.accent
            Box(
                Modifier.fillMaxWidth().height(if (dragged != null) 5.dp else 3.dp).playedLine(Color.White.copy(alpha = 0.25f), accent) {
                    dragged ?: (now.value.positionMs.toFloat() / length)
                },
            )
            dragged?.let { shown ->
                Box(Modifier.fillMaxWidth(shown).padding(bottom = 0.dp), contentAlignment = Alignment.BottomEnd) {
                    Box(Modifier.offset(x = 6.dp, y = 4.dp).size(12.dp).clip(CircleShape).background(Blazix.colors.accent))
                }
            }
        }
    }
}

private const val PREVIEW_AFTER_MS = 900L

/** How tall the strip that takes a drag along the preview's line is. */
private val SCRUB_TOUCH = 28.dp
