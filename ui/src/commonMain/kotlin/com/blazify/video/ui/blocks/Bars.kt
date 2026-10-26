package com.blazify.video.ui.blocks

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blazify.video.core.library.SavedVideo
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixMotion
import com.blazify.video.ui.theme.BlazixShapes

/** The top of a screen opened from another: a way back, its title, and room for actions. */
@Composable
fun ScreenHeader(title: String, onBack: () -> Unit, modifier: Modifier = Modifier, actions: @Composable () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        IconButton(BlazixIcons.Back, "Back", onBack)
        Text(title, style = Blazix.type.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        actions()
    }
}

/** An icon that is a button, with room around it for a thumb. */
@Composable
fun IconButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = Blazix.colors.text) {
    val press = rememberPress()
    Box(
        modifier
            .size(44.dp)
            .pressScale(press, 0.9f)
            .clip(CircleShape)
            .clickable(interactionSource = press, indication = null, onClick = onClick)
            .semantics { role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(24.dp))
    }
}

/** A pill with an icon and a word, such as Like or Save. It warms to the accent when on. */
@Composable
fun ActionPill(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, on: Boolean = false, enabled: Boolean = true) {
    val colors = Blazix.colors
    val fill by animateColorAsState(if (on) colors.accent.copy(alpha = 0.16f) else colors.surface, tween(BlazixMotion.QUICK_MS * 2))
    val ink by animateColorAsState(
        when {
            !enabled -> colors.faint
            on -> colors.accent
            else -> colors.text
        },
        tween(BlazixMotion.QUICK_MS * 2),
    )
    val press = rememberPress()
    Row(
        modifier
            .height(40.dp)
            .pressScale(press)
            .clip(BlazixShapes.pill)
            .background(fill)
            .clickable(interactionSource = press, indication = null, enabled = enabled, onClick = onClick)
            .semantics { role = Role.Button }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, tint = ink, modifier = Modifier.size(18.dp))
        // One line always: on a narrow phone the row of pills scrolls instead of a word standing on end.
        Text(label, style = Blazix.type.label.copy(color = ink), maxLines = 1, softWrap = false)
    }
}

/** Videos the person started and didn't finish, sideways, with how far they got. */
@Composable
fun ContinueRail(videos: List<SavedVideo>, onOpen: (SavedVideo) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ShelfHeader("Pick up where you left off", "Continue watching")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(end = 20.dp)) {
            items(videos, key = { it.id }) { video ->
                val press = rememberPress()
                Column(
                    Modifier
                        .width(220.dp)
                        .pressScale(press, 0.97f)
                        .clickable(interactionSource = press, indication = null) { onOpen(video) },
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Thumbnail(
                        video.pictureOrFallback,
                        Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                        shape = BlazixShapes.small,
                        corner = video.lengthSeconds?.let(::durationText),
                        progress = video.progress?.toFloat(),
                    )
                    Text(video.title, style = Blazix.type.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** A row in a list of settings or places: an icon, what it is, and an arrow. */
@Composable
fun PlaceRow(icon: ImageVector, title: String, detail: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val press = rememberPress()
    Row(
        modifier
            .fillMaxWidth()
            .pressScale(press, 0.98f)
            .clickable(interactionSource = press, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(Blazix.colors.raised), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Blazix.colors.accent, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize))
            detail?.let { Text(it, style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Icon(BlazixIcons.Forward, null, tint = Blazix.colors.faint, modifier = Modifier.size(18.dp))
    }
}

/** The picture to show for a saved video. */
val SavedVideo.pictureOrFallback: String get() = picture ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"
