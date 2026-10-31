package com.blazify.video.desktop

import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.request.CachePolicy
import coil3.request.Options
import coil3.size.Dimension
import coil3.size.Precision
import coil3.size.Scale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import okio.use
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.CubicResampler
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode

/**
 * Reads pictures for the image loader on a computer. Its own reader fits a picture to its place by taking the nearest
 * pixel and skipping the rest, so thumbnails came out jagged, some more than others by how far each was shrunk, and the
 * smoothing asked for when they are drawn came too late to help. Here a picture is halved smoothly until it is close to
 * its size, as a browser does, then fitted exactly with a sharp filter.
 */
internal class SmoothPictures(private val source: ImageSource, private val options: Options) : Decoder {

    override suspend fun decode(): DecodeResult {
        // Fetched ahead into the store, with no one to look at it, so there is nothing to spend the processor on.
        if (options.memoryCachePolicy == CachePolicy.DISABLED && (options.size.width as? Dimension.Pixels)?.px?.let { it <= ONLY_STORED_WIDTH } == true) {
            return DecodeResult(Bitmap().apply { allocN32Pixels(1, 1, false); setImmutable() }.asImage(), isSampled = true)
        }
        val bytes = source.source().use { it.readByteArray() }
        Image.makeFromEncoded(bytes).use { image ->
            val share = shareOf(image.width, image.height)
            val width = (image.width * share).roundToInt().coerceAtLeast(1)
            val height = (image.height * share).roundToInt().coerceAtLeast(1)
            val bitmap = fitted(image, width, height).apply { setImmutable() }
            return DecodeResult(bitmap.asImage(), isSampled = share < 1.0)
        }
    }

    /** How large to read a picture of this size, for the size and fit asked for. */
    private fun shareOf(width: Int, height: Int): Double {
        val across = (options.size.width as? Dimension.Pixels)?.let { it.px.toDouble() / width }
        val down = (options.size.height as? Dimension.Pixels)?.let { it.px.toDouble() / height }
        val share = when {
            across == null -> down ?: 1.0
            down == null -> across
            options.scale == Scale.FILL -> max(across, down)
            else -> min(across, down)
        }
        return if (options.precision == Precision.INEXACT) min(share, 1.0) else share
    }

    private fun fitted(image: Image, width: Int, height: Int): Bitmap {
        var current = image
        var halves = 0
        try {
            while (current.width >= width * 2 && current.height >= height * 2) {
                val half = drawn(current, current.width / 2, current.height / 2, SamplingMode.LINEAR)
                if (halves > 0) current.close()
                current = Image.makeFromBitmap(half)
                halves++
            }
            return drawn(current, width, height, SHARP)
        } finally {
            if (halves > 0) current.close()
        }
    }

    private fun drawn(image: Image, width: Int, height: Int, sampling: SamplingMode): Bitmap {
        val bitmap = Bitmap().apply { allocN32Pixels(width, height, false) }
        Canvas(bitmap).use { canvas ->
            canvas.drawImageRect(
                image,
                Rect.makeWH(image.width.toFloat(), image.height.toFloat()),
                Rect.makeWH(width.toFloat(), height.toFloat()),
                sampling,
                null,
                true,
            )
        }
        return bitmap
    }

    class Factory : Decoder.Factory {
        override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder =
            SmoothPictures(result.source, options)
    }

    private companion object {
        val SHARP = CubicResampler(1f / 3f, 1f / 3f)
        const val ONLY_STORED_WIDTH = 32
    }
}
