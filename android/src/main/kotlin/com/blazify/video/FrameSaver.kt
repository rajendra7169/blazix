package com.blazify.video

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import com.blazify.video.core.net.Diagnostics
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Keeps the frame the video shows now as a picture in the phone's photos, in a Blazix album. The picture
 * is copied from the video's own surface, so the controls and anything over it are left out.
 */
object FrameSaver {

    /** Saves the frame, then says whether it was kept; [title] names the picture. */
    fun save(activity: Activity, title: String?, done: (Boolean) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            activity.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            // Before Android 10 the photos need leave to be written to; asked once, and saved on the next try.
            activity.requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), ASKED_FOR_PHOTOS)
            return done(false)
        }
        val surface = biggestVideoSurface(activity.window.decorView) ?: return done(false).also { Diagnostics.warn("player", "no video picture to save a frame from") }
        when (surface) {
            is TextureView -> done(surface.bitmap?.let { keep(activity, it, title) } == true)
            is SurfaceView -> {
                if (surface.width <= 0 || surface.height <= 0 || !surface.holder.surface.isValid) return done(false)
                val bitmap = Bitmap.createBitmap(surface.width, surface.height, Bitmap.Config.ARGB_8888)
                PixelCopy.request(surface, bitmap, { result ->
                    done(result == PixelCopy.SUCCESS && keep(activity, bitmap, title))
                }, Handler(Looper.getMainLooper()))
            }
            else -> done(false)
        }
    }

    /** The largest video surface on screen: the player's, rather than a preview or a short beside it. */
    private fun biggestVideoSurface(view: View): View? {
        val found = mutableListOf<View>()
        fun walk(each: View) {
            if (!each.isShown) return
            if (each is SurfaceView || each is TextureView) found += each
            if (each is ViewGroup) for (i in 0 until each.childCount) walk(each.getChildAt(i))
        }
        walk(view)
        return found.maxByOrNull { it.width * it.height }
    }

    private fun keep(activity: Activity, bitmap: Bitmap, title: String?): Boolean = runCatching {
        val words = title?.replace(Regex("[^\\p{L}\\p{N} _-]"), "")?.trim()?.take(40)?.takeIf { it.isNotEmpty() } ?: "Frame"
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss"))
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$words $stamp.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Blazix")
        }
        val resolver = activity.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } ?: return false
        Diagnostics.info("player", "a frame was saved to the photos, ${bitmap.width}×${bitmap.height}")
        true
    }.getOrElse {
        Diagnostics.warn("player", "a frame couldn't be saved: ${it::class.simpleName}")
        false
    }

    private const val ASKED_FOR_PHOTOS = 41
}
