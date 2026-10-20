package com.blazify.video

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import com.blazify.video.core.library.SavedVideo
import com.blazify.video.core.library.secondsLeft
import com.blazify.video.core.look.Palette
import com.blazify.video.core.net.Diagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Continue watching on the home screen: the video last left unfinished, its picture with how far it
 * got, its title, channel and time left, opening it in the app where it was left. With nothing left
 * unfinished, the four quick actions show in its place.
 */
class ContinueWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = HomeWidgets.update(this, context)
}

/** Quick actions on the home screen: Search, Shorts, Offline and Subscriptions, each opening its place in the app. */
class QuickWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = HomeWidgets.update(this, context)
}

/**
 * Draws the home screen widgets in the app's own dark ground and accent, and keeps them up to date:
 * when the app is left, when the player closes, and when the video to continue changes.
 */
object HomeWidgets {

    /**
     * Draws every widget of the app again, with the library as it is now, then calls [onDone]. Quiet when
     * there are none.
     */
    fun refresh(context: Context, onDone: () -> Unit = {}) {
        val app = context.applicationContext
        val manager = AppWidgetManager.getInstance(app)
        val continuing = manager?.getAppWidgetIds(ComponentName(app, ContinueWidget::class.java)) ?: IntArray(0)
        val quick = manager?.getAppWidgetIds(ComponentName(app, QuickWidget::class.java)) ?: IntArray(0)
        if (manager == null || (continuing.isEmpty() && quick.isEmpty())) return onDone()
        MainScope().launch {
            try {
                val palette = palette(app)
                if (quick.isNotEmpty()) manager.updateAppWidget(quick, quickViews(app, palette))
                if (continuing.isNotEmpty()) {
                    val video = app.app.library.current.unfinished.firstOrNull { it.title.isNotBlank() }
                    val picture = video?.let { withContext(Dispatchers.IO) { picture(it, palette) } }
                    manager.updateAppWidget(continuing, continueViews(app, palette, video, picture))
                }
            } finally {
                onDone()
            }
        }
    }

    /**
     * A widget asked to be drawn by the system, as when it is first placed: all of them are drawn again,
     * the system waiting while the picture is fetched.
     */
    internal fun update(receiver: AppWidgetProvider, context: Context) {
        val pending = receiver.goAsync()
        refresh(context) { pending.finish() }
    }

    /** The app's colours as on its dark ground, from the accent chosen in Look and feel. */
    private fun palette(context: Context): Palette = context.app.appearance.current.palette(systemIsDark = true)

    private fun quickViews(context: Context, palette: Palette): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_quick).also { views ->
            views.setInt(R.id.ground, "setColorFilter", palette.ground)
            actions(context, views, palette)
        }

    private fun continueViews(context: Context, palette: Palette, video: SavedVideo?, picture: Bitmap?): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_continue).also { views ->
            views.setInt(R.id.ground, "setColorFilter", palette.ground)
            if (video == null) {
                views.setViewVisibility(R.id.continue_box, View.GONE)
                views.setViewVisibility(R.id.empty_box, View.VISIBLE)
                views.setTextColor(R.id.empty_label, palette.muted)
                actions(context, views, palette)
                return@also
            }
            views.setViewVisibility(R.id.continue_box, View.VISIBLE)
            views.setViewVisibility(R.id.empty_box, View.GONE)
            if (picture != null) views.setImageViewBitmap(R.id.continue_picture, picture)
            views.setTextViewText(R.id.continue_title, video.title)
            views.setTextColor(R.id.continue_title, palette.text)
            views.setTextColor(R.id.continue_label, palette.accent)
            views.setTextViewText(R.id.continue_channel, video.channelName.orEmpty())
            views.setViewVisibility(R.id.continue_channel, if (video.channelName.isNullOrBlank()) View.GONE else View.VISIBLE)
            views.setTextColor(R.id.continue_channel, palette.muted)
            val left = video.secondsLeft()?.let(::leftText)
            views.setTextViewText(R.id.continue_left, left.orEmpty())
            views.setViewVisibility(R.id.continue_left, if (left == null) View.GONE else View.VISIBLE)
            views.setTextColor(R.id.continue_left, palette.muted)
            views.setContentDescription(R.id.continue_box, "Continue watching ${video.title}")
            views.setOnClickPendingIntent(R.id.continue_box, opening(context, "blazix://watch?v=${video.id}&t=${video.positionSeconds}", CONTINUE_REQUEST))
        }

    /** The four quick actions, in the accent on rounds of the raised colour, each opening its place. */
    private fun actions(context: Context, views: RemoteViews, palette: Palette) {
        PLACES.forEachIndexed { index, place ->
            views.setInt(place.round, "setColorFilter", palette.raised)
            views.setInt(place.icon, "setColorFilter", palette.accent)
            views.setTextColor(place.label, palette.text)
            views.setOnClickPendingIntent(place.button, opening(context, place.link, index + 1))
        }
    }

    /** Opens [link], one of the app's own blazix:// places, in the app. */
    private fun opening(context: Context, link: String, request: Int): PendingIntent {
        val open = Intent(Intent.ACTION_VIEW, Uri.parse(link)).setClass(context, MainActivity::class.java)
        return PendingIntent.getActivity(context, request, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** "12 min left", "1 h 5 min left", or "Under a minute left". */
    private fun leftText(seconds: Long): String {
        val minutes = (seconds + 59) / 60
        return when {
            seconds < 60 -> "Under a minute left"
            minutes < 60 -> "$minutes min left"
            else -> "${minutes / 60} h ${minutes % 60} min left"
        }
    }

    // The last picture drawn, by what it shows, so the widget drawn again for the same video doesn't fetch it again.
    private var drawn: Pair<String, Bitmap>? = null

    /**
     * The video's picture with its corners rounded and how far it got along its foot, in the accent: drawn
     * here, as a home screen widget can't round or tint a picture itself. Null when it couldn't be fetched.
     */
    private fun picture(video: SavedVideo, palette: Palette): Bitmap? {
        val shows = "${video.id}|${((video.progress ?: 0.0) * PROGRESS_STEPS).toInt()}|${palette.accent}"
        drawn?.let { (key, bitmap) -> if (key == shows) return bitmap }
        val source = fetch("https://i.ytimg.com/vi/${video.id}/mqdefault.jpg") ?: video.picture?.let(::fetch) ?: return null
        val bitmap = Bitmap.createBitmap(PICTURE_WIDTH, PICTURE_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val whole = RectF(0f, 0f, PICTURE_WIDTH.toFloat(), PICTURE_HEIGHT.toFloat())
        canvas.clipPath(Path().apply { addRoundRect(whole, CORNER, CORNER, Path.Direction.CW) })
        // Filled edge to edge, cut to the frame's shape where the picture's own is another.
        val scale = maxOf(PICTURE_WIDTH / source.width.toFloat(), PICTURE_HEIGHT / source.height.toFloat())
        val width = (PICTURE_WIDTH / scale).toInt()
        val height = (PICTURE_HEIGHT / scale).toInt()
        val left = (source.width - width) / 2
        val top = (source.height - height) / 2
        canvas.drawBitmap(source, Rect(left, top, left + width, top + height), whole, Paint(Paint.FILTER_BITMAP_FLAG))
        val bar = PICTURE_HEIGHT - BAR_HEIGHT
        canvas.drawRect(0f, bar, PICTURE_WIDTH.toFloat(), PICTURE_HEIGHT.toFloat(), Paint().apply { color = TRACK })
        val fill = (video.progress ?: 0.0).toFloat().coerceIn(0f, 1f) * PICTURE_WIDTH
        canvas.drawRect(0f, bar, fill, PICTURE_HEIGHT.toFloat(), Paint().apply { color = palette.accent })
        source.recycle()
        drawn = shows to bitmap
        return bitmap
    }

    private fun fetch(address: String): Bitmap? = runCatching {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = FETCH_MS
        connection.readTimeout = FETCH_MS
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) null else connection.inputStream.use(BitmapFactory::decodeStream)
        } finally {
            connection.disconnect()
        }
    }.onFailure { Diagnostics.info("widget", "a picture for the home screen widget didn't come: ${it::class.simpleName}") }.getOrNull()

    /** One of the four places: its button, round, icon and words in the layout, and the link it opens. */
    private class Place(val button: Int, val round: Int, val icon: Int, val label: Int, val link: String)

    private val PLACES = listOf(
        Place(R.id.action_search, R.id.search_round, R.id.search_icon, R.id.search_label, "blazix://search"),
        Place(R.id.action_shorts, R.id.shorts_round, R.id.shorts_icon, R.id.shorts_label, "blazix://shorts"),
        Place(R.id.action_offline, R.id.offline_round, R.id.offline_icon, R.id.offline_label, "blazix://offline"),
        Place(R.id.action_subscriptions, R.id.subscriptions_round, R.id.subscriptions_icon, R.id.subscriptions_label, "blazix://subscriptions"),
    )

    private const val CONTINUE_REQUEST = 0
    private const val PICTURE_WIDTH = 480
    private const val PICTURE_HEIGHT = 270
    private const val CORNER = 28f
    private const val BAR_HEIGHT = 9f
    private const val TRACK = 0x59FFFFFF
    private const val FETCH_MS = 8_000
    // How finely how far it got is told apart, so a picture is drawn again only once it shows.
    private const val PROGRESS_STEPS = 200
}
