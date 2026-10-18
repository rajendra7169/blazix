package com.blazify.video.ui.play

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blazify.video.core.browse.Item
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.pressScale
import com.blazify.video.ui.blocks.rememberPress
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes

/**
 * The video kept playing while the person looks around: a small card floating
 * above the tabs, with the picture, the title, play and pause, and a way to
 * close it. Tapping it opens the video's page again. This is the floating
 * style; the other mini-player styles in Look & Feel are drawn from the same
 * parts.
 */
@Composable
fun MiniPlayer(video: Item.Video, state: PlayerState, playback: Playback, onOpen: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Blazix.colors
    val press = rememberPress()
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .pressScale(press, 0.98f)
            .clip(BlazixShapes.card)
            .background(colors.raised)
            .clickable(interactionSource = press, indication = null, onClick = onOpen),
    ) {
        Row(Modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.fillMaxHeight().aspectRatio(16f / 9f).background(Color.Black)) {
                playback.Picture(Modifier.fillMaxSize(), fill = true)
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(state.title ?: video.title, style = Blazix.type.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                (state.channelName ?: video.channelName)?.let { Text(it, style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            IconButton(if (state.playing) BlazixIcons.Pause else BlazixIcons.Play, if (state.playing) "Pause" else "Play", playback::toggle)
            IconButton(BlazixIcons.Close, "Close", onClose, tint = colors.muted)
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(colors.line)) {
            val done = if (state.durationMs > 0) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
            Box(Modifier.fillMaxWidth(done).fillMaxHeight().background(colors.accent))
        }
    }
}
