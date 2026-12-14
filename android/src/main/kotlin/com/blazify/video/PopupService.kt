package com.blazify.video

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.blazify.video.core.look.PopupStyle
import com.blazify.video.ui.play.PopupPlayer
import com.blazify.video.ui.theme.BlazixTheme
import kotlin.math.abs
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
    private var view: FrameLayout? = null

    /** The shape chosen in Look & feel, as the popup opens; a circle is as tall as it is wide. */
    private val shape by lazy { app.appearance.current.popup }
    private val round get() = shape == PopupStyle.Circle

    private fun heightFor(width: Int) = if (round) width else width * 9 / 16

    /** The picture was turned off as the screen went off, to be turned on again as it comes back on. */
    private var pictureOffForScreen = false

    /**
     * With the screen off nobody sees the popup, so only the sound is fetched until the screen comes back on;
     * a picture already turned off for another reason is left so.
     */
    private val screenWatch = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val playback = app.playback
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> if (!playback.soundOnlyNow) {
                    playback.soundOnly(true)
                    pictureOffForScreen = true
                }
                Intent.ACTION_SCREEN_ON -> if (pictureOffForScreen) {
                    playback.soundOnly(false)
                    pictureOffForScreen = false
                }
            }
        }
    }

    override fun onCreate() {
        savedState.performAttach()
        savedState.performRestore(null)
        super.onCreate()
        startInForeground()
        windows = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val screen = resources.displayMetrics
        val width = (screen.widthPixels * if (round) CIRCLE_START_WIDTH else START_WIDTH).roundToInt()
        params = WindowManager.LayoutParams(
            width,
            heightFor(width),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = screen.widthPixels - width - margin()
            y = screen.heightPixels / 2
        }
        val playback = app.playback
        val compose = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@PopupService)
            setViewTreeSavedStateRegistryOwner(this@PopupService)
            setContent {
                val look by app.appearance.appearance.collectAsState()
                BlazixTheme(appearance = look) {
                    PopupPlayer(
                        playback,
                        shape = shape,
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
        // The window's root view is the one Compose looks up its lifecycle on.
        val frame = DragFrame(this).apply {
            setViewTreeLifecycleOwner(this@PopupService)
            setViewTreeSavedStateRegistryOwner(this@PopupService)
        }
        frame.addView(compose)
        view = frame
        windows.addView(frame, params)
        val screenChanges = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(this, screenWatch, screenChanges, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun place(x: Int, y: Int) {
        val screen = resources.displayMetrics
        params.x = x.coerceIn(0, (screen.widthPixels - params.width).coerceAtLeast(0))
        params.y = y.coerceIn(0, (screen.heightPixels - params.height).coerceAtLeast(0))
        view?.let { windows.updateViewLayout(it, params) }
    }

    private fun resize(scale: Float) {
        val screen = resources.displayMetrics
        val smallest = screen.widthPixels * if (round) CIRCLE_SMALLEST else SMALLEST
        val width = (params.width * scale).roundToInt().coerceIn(smallest.roundToInt(), screen.widthPixels)
        params.width = width
        params.height = heightFor(width)
        place(params.x, params.y)
    }

    /**
     * Moves the window with the finger and resizes it with two, from the
     * screen's own touch positions, while taps go through to the controls.
     */
    private inner class DragFrame(context: Context) : FrameLayout(context) {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false
        private val pinch = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                resize(detector.scaleFactor)
                return true
            }
        })

        override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                }
                MotionEvent.ACTION_POINTER_DOWN -> dragging = true
                MotionEvent.ACTION_MOVE ->
                    if (abs(event.rawX - downX) > slop || abs(event.rawY - downY) > slop) dragging = true
            }
            return dragging
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            pinch.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE ->
                    if (event.pointerCount == 1 && !pinch.isInProgress) {
                        place(startX + (event.rawX - downX).roundToInt(), startY + (event.rawY - downY).roundToInt())
                    }
                MotionEvent.ACTION_POINTER_UP -> {
                    // After a pinch, the finger left down carries on moving from where the window is now.
                    val stay = if (event.actionIndex == 0) 1 else 0
                    downX = if (Build.VERSION.SDK_INT >= 29) event.getRawX(stay) else event.rawX
                    downY = if (Build.VERSION.SDK_INT >= 29) event.getRawY(stay) else event.rawY
                    startX = params.x
                    startY = params.y
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
            }
            return true
        }
    }

    private fun margin() = (16 * resources.displayMetrics.density).roundToInt()

    private fun startInForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Popup player", NotificationManager.IMPORTANCE_LOW))
        val openApp = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, CHANNEL)
            .setContentTitle("Popup player")
            .setContentText("Tap to go back to Blazix")
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(openApp)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIFICATION, notification, type)
    }

    override fun onDestroy() {
        open = false
        runCatching { unregisterReceiver(screenWatch) }
        view?.let { windows.removeView(it) }
        view = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "popup"
        private const val NOTIFICATION = 7
        private const val START_WIDTH = 0.6f
        private const val SMALLEST = 0.35f
        // A circle shows less of the screen behind it at the same width, so it starts and can go smaller.
        private const val CIRCLE_START_WIDTH = 0.4f
        private const val CIRCLE_SMALLEST = 0.25f

        /** True when the person has allowed Blazix to show over other apps. */
        fun allowed(context: Context): Boolean = Settings.canDrawOverlays(context)

        /** Whether the popup player is open, or asked to open, showing the picture outside the app. */
        @Volatile
        var open = false
            private set

        fun show(context: Context) {
            open = true
            context.startForegroundService(Intent(context, PopupService::class.java))
        }

        fun hide(context: Context): Boolean {
            open = false
            return context.stopService(Intent(context, PopupService::class.java))
        }
    }
}
