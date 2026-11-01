package com.blazify.video.ui.play

import com.blazify.video.ui.blocks.LatePictureSpinner
import kotlin.math.roundToInt
import com.blazify.video.ui.blocks.pointingHand
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import com.blazify.video.ui.theme.BlazixShapes
import androidx.compose.animation.AnimatedVisibility
import com.blazify.video.ui.theme.BlazixMotion
import com.blazify.video.ui.frame.rememberPreferences
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blazify.video.core.browse.Chapter
import com.blazify.video.core.browse.Segment
import com.blazify.video.core.video.Storyboard
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix

/**
 * The player's controls on a computer, placed as the service's site places them: nothing over the picture but a
 * soft shade at its foot, the bar across it, and under the bar one row: play, next, the sound with its slider,
 * the time and the chapter on the left; autoplay, captions, settings, the small player, theater mode and full
 * screen on the right. In
 * full screen the title shows along the top.
 */
@Composable
internal fun DesktopControls(
    state: PlayerState,
    actions: PlayerActions,
    fullscreen: Boolean,
    chapters: List<Chapter>,
    segments: List<Segment>,
    replays: List<Float>,
    onToggle: () -> Unit,
    onSeek: (Long) -> Unit,
    onLive: () -> Unit,
    storyboard: Storyboard?,
    extras: FullscreenExtras?,
    onMoreVideos: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // In full screen, with no page to scroll, the wheel over the video turns the sound, the level showing a moment.
    var levelShown by remember { mutableStateOf(0) }
    LaunchedEffect(levelShown) { if (levelShown > 0) { delay(LEVEL_SHOWN_MS); levelShown = 0 } }
    Box(
        modifier.fillMaxSize().then(
            if (fullscreen && actions.onVolume != null) Modifier.pointerInput(actions.volume) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type != PointerEventType.Scroll) continue
                        // A sideways scroll has no turn up or down, and leaves the level alone.
                        val turned = event.changes.firstOrNull()?.scrollDelta?.y?.takeIf { it != 0f } ?: continue
                        actions.onVolume.invoke((actions.volume - turned * WHEEL_STEP).coerceIn(0f, PlayerSheet.LOUDEST))
                        levelShown++
                        event.changes.forEach { it.consume() }
                    }
                }
            } else Modifier,
        ),
    ) {
        if (levelShown > 0) {
            Text(
                "Volume ${(actions.volume * 100).roundToInt()}%",
                style = Blazix.type.label.copy(color = WHITE),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 48.dp).clip(BlazixShapes.pill).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        if (fullscreen && extras != null) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent)))
                    .padding(start = 24.dp, top = 18.dp, end = 24.dp, bottom = 40.dp),
            ) {
                Text(extras.title, style = Blazix.type.title.copy(color = WHITE, fontSize = 20.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (state.loading) {
            LatePictureSpinner(Modifier.align(Alignment.Center))
        }
        PlayPauseBezel(state, Modifier.align(Alignment.Center))
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
                .padding(top = 56.dp),
        ) {
            // In full screen, the video's own buttons at the end of the bar, as the service's site has them there.
            if (fullscreen && extras != null) {
                Row(Modifier.align(Alignment.End).padding(end = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    BarButton(if (extras.liked) BlazixIcons.ThumbUpFilled else BlazixIcons.ThumbUp, if (extras.liked) "Liked" else "Like", extras.onLike, on = extras.liked)
                    BarButton(if (extras.disliked) BlazixIcons.ThumbDownFilled else BlazixIcons.ThumbDown, if (extras.disliked) "Disliked" else "Dislike", extras.onDislike, on = extras.disliked)
                    BarButton(BlazixIcons.Comment, if (extras.liveChat) "Live chat" else "Comments", extras.onComments, on = extras.commentsOpen)
                    BarButton(BlazixIcons.Share, "Share", extras.onShare)
                    BarButton(if (extras.saved) BlazixIcons.SaveFilled else BlazixIcons.Save, "Save", extras.onSave, on = extras.saved)
                    BarButton(BlazixIcons.Dots, "More", extras.onMenu)
                }
            }
            if (state.live && state.liveWindowMs == 0L) {
                Spacer(Modifier.height(8.dp))
            } else {
                SeekBar(state.forBar(), onSeek, Modifier.padding(horizontal = 12.dp), segments = segments, chapters = chapters, replays = replays, storyboard = storyboard)
            }
            Box(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().height(if (fullscreen) 56.dp else 48.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                actions.onPrevious?.let { BarButton(BlazixIcons.Previous, "Previous (shift+p)", it) }
                BarButton(if (state.playing) BlazixIcons.Pause else BlazixIcons.Play, if (state.playing) "Pause (k)" else "Play (k)", onToggle)
                actions.onNext?.let { BarButton(BlazixIcons.Next, "Next (shift+n)", it) }
                SoundControl(state, actions)
                TimeText(state, chapters, Modifier.weight(1f).padding(start = 8.dp), onLive)
                AutoplaySwitch()
                actions.onCaptions?.let { BarButton(BlazixIcons.Captions, if (actions.captionsOn) "Captions off (c)" else "Captions (c)", it, on = actions.captionsOn) }
                actions.onSettings?.let { BarButton(BlazixIcons.Settings, "Settings", it) }
                if (!fullscreen) actions.onMinimize?.let { BarButton(BlazixIcons.Minimize, "Small player (i)", it) }
                actions.onPopOut?.let { BarButton(BlazixIcons.PictureInPicture, "Picture in picture (p)", it) }
                if (!fullscreen) actions.onTheater?.let {
                    BarButton(if (actions.theaterOn) BlazixIcons.TheaterOff else BlazixIcons.Theater, if (actions.theaterOn) "Default view (t)" else "Theater mode (t)", it)
                }
                actions.onFullscreen?.let {
                    BarButton(if (fullscreen) BlazixIcons.ExitFullscreen else BlazixIcons.Fullscreen, if (fullscreen) "Leave full screen (f)" else "Full screen (f)", it)
                }
            }
            if (fullscreen && extras != null && extras.more.isNotEmpty()) {
                Box(Modifier.align(Alignment.Center)) { BarButton(BlazixIcons.Up, "More videos", onMoreVideos) }
            }
            }
        }
    }
}

/**
 * The sound: a click mutes and unmutes; the pointer over it opens a slider beside it, and the wheel over it turns
 * it up and down, as on the service's site. How loud is the player's own, so the keys and this agree.
 */
@Composable
private fun SoundControl(state: PlayerState, actions: PlayerActions) {
    val playback = services.playback
    val hover = remember { MutableInteractionSource() }
    val open by hover.collectIsHoveredAsState()
    var own by remember { mutableFloatStateOf(1f) }
    val level = if (actions.onVolume != null) actions.volume else own
    fun set(value: Float) {
        val onVolume = actions.onVolume
        if (onVolume != null) {
            onVolume(value)
        } else {
            own = value
            if (state.muted && value > 0f) playback.setMuted(false)
            playback.setFade(value)
        }
    }
    Row(
        Modifier.hoverable(hover).pointerInput(level) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.type != PointerEventType.Scroll) continue
                    val turned = event.changes.firstOrNull()?.scrollDelta?.y?.takeIf { it != 0f } ?: continue
                    set((level - turned * WHEEL_STEP).coerceIn(0f, PlayerSheet.LOUDEST))
                    event.changes.forEach { it.consume() }
                }
            }
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarButton(if (state.muted || level == 0f) BlazixIcons.VolumeOff else BlazixIcons.Volume, if (state.muted) "Unmute (m)" else "Mute (m)", { playback.setMuted(!state.muted) })
        AnimatedVisibility(open, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Up to half again as loud as the video, for a quiet one; the share shows beside it.
                Slider(
                    value = if (state.muted) 0f else level,
                    onValueChange = ::set,
                    valueRange = 0f..(if (actions.onVolume != null) PlayerSheet.LOUDEST else 1f),
                    modifier = Modifier.width(96.dp).padding(end = 4.dp).pointingHand(),
                    colors = SliderDefaults.colors(thumbColor = WHITE, activeTrackColor = if (level > 1f) Blazix.colors.accent else WHITE, inactiveTrackColor = WHITE.copy(alpha = 0.3f)),
                )
                Text("${((if (state.muted) 0f else level) * 100).roundToInt()}%", style = Blazix.type.caption.copy(color = WHITE), modifier = Modifier.padding(end = 6.dp))
            }
        }
    }
}

/** How long the sound's level shows after the wheel turns it in full screen. */
private const val LEVEL_SHOWN_MS = 900L

/**
 * Play or pause, shown a moment in the middle of the picture as it happens, growing as it fades, as on the service's
 * site: for a click on the video, the button or a key alike. Only for the person's own play and pause, not a video
 * starting by itself or catching up after a jump.
 */
@Composable
private fun PlayPauseBezel(state: PlayerState, modifier: Modifier) {
    var shown by remember { mutableStateOf<Pair<Boolean, Int>?>(null) }
    val before = remember { mutableStateOf<PlayerState?>(null) }
    LaunchedEffect(state.id, state.playing, state.loading) {
        val was = before.value
        before.value = state
        if (was != null && was.id == state.id && !was.loading && !state.loading && was.playing != state.playing) {
            shown = state.playing to ((shown?.second ?: 0) + 1)
        }
    }
    val (playing, count) = shown ?: return
    val gone = remember(count) { Animatable(0f) }
    LaunchedEffect(count) { gone.animateTo(1f, tween(BEZEL_MS, easing = LinearOutSlowInEasing)) }
    if (gone.value >= 1f) return
    Box(
        modifier
            .size(BEZEL_SIZE)
            .graphicsLayer {
                val grow = 1f + gone.value * BEZEL_GROWTH
                scaleX = grow
                scaleY = grow
                alpha = 1f - gone.value
            }
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.5f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (playing) BlazixIcons.Play else BlazixIcons.Pause, null, tint = WHITE, modifier = Modifier.size(BEZEL_SIZE / 2))
    }
}

private val BEZEL_SIZE = 64.dp
private const val BEZEL_MS = 550
private const val BEZEL_GROWTH = 0.5f

/** How much one notch of the wheel over the sound turns it up or down. */
private const val WHEEL_STEP = 0.05f

/** Autoplay, as the service's site has it in the bar: a small switch whose knob shows play or pause. */
@Composable
private fun AutoplaySwitch() {
    val services = services
    val on = rememberPreferences().autoplay
    val shift by animateDpAsState(if (on) 16.dp else 0.dp, tween(200, easing = BlazixMotion.easeOut))
    val track by animateColorAsState(if (on) Blazix.colors.accent else WHITE.copy(alpha = 0.3f), tween(200))
    Box(
        Modifier.size(width = 52.dp, height = 44.dp).clip(CircleShape).clickable { services.preferences.update { it.copy(autoplay = !it.autoplay) } },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.width(36.dp).height(20.dp), contentAlignment = Alignment.CenterStart) {
            Box(Modifier.fillMaxWidth().height(14.dp).clip(CircleShape).background(track))
            Box(Modifier.offset(x = shift).size(20.dp).clip(CircleShape).background(WHITE), contentAlignment = Alignment.Center) {
                Icon(if (on) BlazixIcons.Play else BlazixIcons.Pause, if (on) "Autoplay is on" else "Autoplay is off", tint = Color.Black, modifier = Modifier.size(12.dp))
            }
        }
    }
}

@Composable
private fun BarButton(icon: ImageVector, label: String, onClick: () -> Unit, on: Boolean = false) {
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = if (on) Blazix.colors.accent else WHITE, modifier = Modifier.size(24.dp))
    }
}
