package com.blazify.video

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.blazify.video.ui.play.PopupPlayer
import com.blazify.video.ui.theme.BlazixTheme
import kotlin.math.roundToInt

/**
 * The popup player: the video in a small window over other apps, with
 * controls, which the person can drag anywhere and pinch to resize. It opens
 * when they leave the app while a video plays, if they chose it in Settings
 * and allowed Blazix to show over other apps.
 */
class PopupService : LifecycleService(), SavedStateRegistryOwner {

    private val savedState = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    private lateinit var windows: WindowManager
    private lateinit var params: WindowManager.LayoutParams
    private var view: ComposeView? = null

    override fun onCreate() {
        savedState.performAttach()
        savedState.performRestore(null)
        super.onCreate()
        startInForeground()
        windows = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val screen = resources.displayMetrics
        val width = (screen.widthPixels * START_WIDTH).roundToInt()
        params = WindowManager.LayoutParams(
            width,
            width * 9 / 16,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = screen.widthPixels - width - margin()
            y = screen.heightPixels / 2
        }
        val playback = app.playback
        view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@PopupService)
            setViewTreeSavedStateRegistryOwner(this@PopupService)
            setContent {
                val look by app.appearance.appearance.collectAsState()
                BlazixTheme(appearance = look) {
                    PopupPlayer(
                        playback,
                        onMove = ::move,
                        onResize = ::resize,
                        onClose = {
                            playback.pause()
                            stopSelf()
                        },
                        onOpenApp = {
                            startActivity(Intent(this@PopupService, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            stopSelf()
                        },
                    )
                }
            }
        }
        windows.addView(view, params)
    }

    private fun move(dx: Float, dy: Float) {
        params.x += dx.roundToInt()
        params.y += dy.roundToInt()
        view?.let { windows.updateViewLayout(it, params) }
    }

    private fun resize(scale: Float) {
        val screen = resources.displayMetrics
        val width = (params.width * scale).roundToInt().coerceIn((screen.widthPixels * 0.35f).roundToInt(), screen.widthPixels)
        params.width = width
        params.height = width * 9 / 16
        view?.let { windows.updateViewLayout(it, params) }
    }

    private fun margin() = (16 * resources.displayMetrics.density).roundToInt()

    private fun startInForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Popup player", NotificationManager.IMPORTANCE_LOW))
        val openApp = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, CHANNEL)
            .setContentTitle("Popup player")
            .setContentText("Tap to go back to Blazix")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(openApp)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIFICATION, notification, type)
    }

    override fun onDestroy() {
        view?.let { windows.removeView(it) }
        view = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "popup"
        private const val NOTIFICATION = 7
        private const val START_WIDTH = 0.6f

        /** True when the person has allowed Blazix to show over other apps. */
        fun allowed(context: Context): Boolean = Settings.canDrawOverlays(context)

        fun show(context: Context) = context.startForegroundService(Intent(context, PopupService::class.java))

        fun hide(context: Context) = context.stopService(Intent(context, PopupService::class.java))
    }
}
