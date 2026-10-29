package com.blazify.video.ui.play

import androidx.compose.animation.AnimatedVisibility
import com.blazify.video.ui.theme.BlazixMotion
import com.blazify.video.ui.frame.rememberPreferences
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.CircularProgressIndicator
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
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize()) {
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
            CircularProgressIndicator(Modifier.align(Alignment.Center).size(48.dp), color = WHITE, strokeWidth = 3.dp)
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
                .padding(top = 56.dp),
        ) {
            if (state.live && state.liveWindowMs == 0L) {
                Spacer(Modifier.height(8.dp))
            } else {
                SeekBar(state.forBar(), onSeek, Modifier.padding(horizontal = 12.dp), segments = segments, chapters = chapters, replays = replays, storyboard = storyboard)
            }
            Row(
                Modifier.fillMaxWidth().height(if (fullscreen) 56.dp else 48.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                BarButton(if (state.playing) BlazixIcons.Pause else BlazixIcons.Play, if (state.playing) "Pause (k)" else "Play (k)", onToggle)
                actions.onNext?.let { BarButton(BlazixIcons.Next, "Next", it) }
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
                    val turned = event.changes.firstOrNull()?.scrollDelta?.y ?: continue
                    set((level - turned * WHEEL_STEP).coerceIn(0f, 1f))
                    event.changes.forEach { it.consume() }
                }
            }
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarButton(if (state.muted || level == 0f) BlazixIcons.VolumeOff else BlazixIcons.Volume, if (state.muted) "Unmute (m)" else "Mute (m)", { playback.setMuted(!state.muted) })
        AnimatedVisibility(open, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
            Slider(
                value = if (state.muted) 0f else level,
                onValueChange = ::set,
                modifier = Modifier.width(72.dp).padding(end = 6.dp),
                colors = SliderDefaults.colors(thumbColor = WHITE, activeTrackColor = WHITE, inactiveTrackColor = WHITE.copy(alpha = 0.3f)),
            )
        }
    }
}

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
