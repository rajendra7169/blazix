package com.blazify.video.ui.blocks

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.Image
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.blazify.video.core.browse.Item
import com.blazify.video.core.library.SavedPlaylist
import com.blazify.video.core.look.CardTints
import com.blazify.video.core.look.Palettes
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix

/** A picture's pixels, a few hundred of them, read from it once it has loaded; null when it can't be read. */
internal expect fun pixelsOf(image: Image): IntArray?

/** As [pixelsOf], from one part of a picture, its edges given as shares of its width and height, from 0 to 1. */
internal expect fun pixelsIn(image: Image, left: Float, top: Float, right: Float, bottom: Float): IntArray?

internal const val SAMPLE_WIDTH = 32
internal const val SAMPLE_HEIGHT = 18

/** The colour each picture's card takes, by address, once worked out; null for a picture with none worth using. */
private val seeds = mutableStateMapOf<String, Int?>()

/** The colours of a playlist card for the picture at [url], from a small copy of it; a quiet grey until then. */
@Composable
fun rememberCardTints(url: String?): CardTints {
    val dark = Blazix.colors.isDark
    val seed = rememberPictureSeed(url)
    return remember(seed, dark) { Palettes.cardTints(seed, dark) }
}

/**
 * The colour the picture at [url] gives, worked out from a small copy of it: what a playlist card is
 * tinted with, and what the app takes its colours from while it plays. Null until then, and for a
 * picture with no colour worth using.
 */
@Composable
fun rememberPictureSeed(url: String?): Int? {
    val context = LocalPlatformContext.current
    LaunchedEffect(url) {
        if (url == null || url in seeds) return@LaunchedEffect
        val answer = SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url).size(SAMPLE_WIDTH * 2, SAMPLE_HEIGHT * 2).build())
        val pixels = (answer as? SuccessResult)?.image?.let { runCatching { pixelsOf(it) }.getOrNull() } ?: return@LaunchedEffect
        seeds[url] = Palettes.seedFrom(pixels)
    }
    return url?.let { seeds[it] }
}

/**
 * A playlist or mix in a feed, as the service's app shows it: set in from the edges, with two layers
 * stacked above its picture, each narrower than the one in front, and its picture, count and words
 * on a card tinted with the picture's own colour.
 */
@Composable
fun PlaylistCard(playlist: Item.Playlist, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val url = playlist.thumbnails.firstOrNull()?.url
    val tints = rememberCardTints(url)
    val press = rememberPress()
    val dark = Blazix.colors.isDark
    val ink = if (dark) Color.White else Blazix.colors.text
    var menu by remember { mutableStateOf(false) }
    Column(
        modifier
            .fillMaxWidth()
            .pressScale(press, 0.98f)
            .clickable(interactionSource = press, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.fillMaxWidth(BACK_WIDTH).height(LAYER).clip(LAYER_SHAPE).background(Color(tints.back)))
        Spacer(Modifier.height(LAYER_GAP))
        Spacer(Modifier.fillMaxWidth(FRONT_WIDTH).height(LAYER).clip(LAYER_SHAPE).background(Color(tints.front)))
        Spacer(Modifier.height(LAYER_GAP))
        Column(Modifier.fillMaxWidth().clip(CARD_SHAPE).background(Color(tints.card))) {
            Thumbnail(url, Modifier.fillMaxWidth().aspectRatio(16f / 9f), shape = CARD_SHAPE) {
                ListBadge(playlist, Modifier.align(Alignment.BottomEnd).padding(10.dp))
            }
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, top = 12.dp, bottom = 16.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(playlist.title, style = Blazix.type.title.copy(color = ink, fontSize = Blazix.type.body.fontSize * 1.08f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        playlist.channelName ?: if (playlist.isMix) "Mix" else "Playlist",
                        style = Blazix.type.caption.copy(color = ink.copy(alpha = 0.7f)),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(BlazixIcons.Dots, "More for this playlist", { menu = true }, tint = ink)
            }
        }
    }
    if (menu) PlaylistMenu(playlist, onClose = { menu = false })
}

/** Whether [this] is one of the service's mixes, made for a video or a person, rather than someone's playlist. */
val Item.Playlist.isMix: Boolean get() = id.startsWith("RD")

/** "Mix" with its sound-waves mark for a mix; otherwise how many videos, with a list mark. */
@Composable
private fun ListBadge(playlist: Item.Playlist, modifier: Modifier = Modifier) {
    val words = if (playlist.isMix) "Mix" else playlist.sizeText ?: return
    Row(
        modifier.clip(RoundedCornerShape(6.dp)).background(Blazix.colors.scrim).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(if (playlist.isMix) BlazixIcons.Mix else BlazixIcons.Queue, null, tint = Blazix.colors.onScrim, modifier = Modifier.size(15.dp))
        Text(words, color = Blazix.colors.onScrim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = Blazix.type.sansFamily)
    }
}

/** More for a playlist in a feed: keeping it in the library, and sharing it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaylistMenu(playlist: Item.Playlist, onClose: () -> Unit) {
    val services = services
    val kept = rememberLibrary().isSaved(playlist.id)
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Text(playlist.title, style = Blazix.type.title, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            MenuRow(if (kept) BlazixIcons.SaveFilled else BlazixIcons.Save, if (kept) "Remove from your library" else "Save to your library") {
                services.library.togglePlaylist(SavedPlaylist.from(playlist))
                onClose()
            }
            MenuRow(BlazixIcons.Share, "Share") {
                services.share("https://youtube.com/playlist?list=${playlist.id}")
                onClose()
            }
        }
    }
}

private val CARD_SHAPE = RoundedCornerShape(16.dp)
private val LAYER_SHAPE = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
private val LAYER = 6.dp
private val LAYER_GAP = 2.dp
private const val BACK_WIDTH = 0.87f
private const val FRONT_WIDTH = 0.945f
