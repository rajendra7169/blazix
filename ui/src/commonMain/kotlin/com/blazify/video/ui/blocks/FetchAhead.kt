package com.blazify.video.ui.blocks

import com.blazify.video.ui.theme.Blazix
import com.blazify.video.core.look.CardLayout
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.blazify.video.core.browse.Item

/** Pictures already fetched ahead, so each is asked for once. */
private val fetched = HashSet<String>()

/**
 * Fetches the pictures of [items] into the phone's picture store as soon as they are known, so a
 * card scrolled to shows its picture at once instead of only then starting to load it. Each is read
 * at a tiny size here, as only its bytes are wanted; the card reads it at its own size from the store.
 */
@Composable
fun FetchPicturesAhead(items: List<Item>) {
    val context = LocalPlatformContext.current
    // Large cards ask for the larger picture where the listed one would be stretched, so that is the one to have ready.
    val across = if (Blazix.appearance.cards == CardLayout.Large) LocalWindowInfo.current.containerSize.width else 0
    LaunchedEffect(items) {
        val loader = SingletonImageLoader.get(context)
        items.mapNotNull { item ->
            when (item) {
                is Item.Video -> item.pictureAcross(across, item.picture)
                is Item.Playlist -> item.thumbnails.firstOrNull()?.url
                is Item.Channel -> null
            }
        }.filter { it !in fetched }.take(AHEAD).onEach { fetched.add(it) }.forEach { url ->
            loader.enqueue(ImageRequest.Builder(context).data(url).size(SMALL_WIDTH, SMALL_HEIGHT).memoryCachePolicy(CachePolicy.DISABLED).build())
        }
    }
}

/** How many pictures a newly loaded page fetches ahead at most. */
private const val AHEAD = 24
private const val SMALL_WIDTH = 32
private const val SMALL_HEIGHT = 18
